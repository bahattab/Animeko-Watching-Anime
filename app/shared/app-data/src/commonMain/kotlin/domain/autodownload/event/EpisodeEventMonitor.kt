/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.event

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.him188.ani.app.data.models.episode.EpisodeCollectionInfo
import me.him188.ani.app.data.models.episode.displayName
import me.him188.ani.app.data.models.subject.SubjectRecurrence
import me.him188.ani.app.domain.autodownload.EpisodeAutomation
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.autodownload.EpisodeEventBus
import me.him188.ani.app.domain.episode.EpisodeCompletionContext.mapAirDate
import me.him188.ani.app.domain.media.cache.MediaCacheState
import me.him188.ani.app.domain.media.cache.engine.MediaCacheEngineKey
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.MediaCacheMetadata
import me.him188.ani.datasources.api.topic.UnifiedCollectionType
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * @param state `null` 表示引擎还没有给出状态
 */
data class MonitoredDownload(
    val id: String,
    val metadata: MediaCacheMetadata,
    val state: MediaCacheState?,
    val engineKey: MediaCacheEngineKey,
)

/**
 * 用户在看的条目.
 */
data class MonitoredSubject(
    val subjectId: Int,
    val name: String,
    val imageUrl: String?,
    val recurrence: SubjectRecurrence?,
    val episodes: List<EpisodeCollectionInfo>,
)

/**
 * 观察下载与在看条目的播出时间, 向 [EpisodeEventBus] 发布 [EpisodeEvent].
 *
 * 进度先写入 [store] 再发布, 因此应用在两者之间退出时事件丢失而不会重复.
 *
 * @param getSubjects 查询用户在看的条目, 可以抛出异常
 * @param getSubjectDisplay 条目的名称与封面, 只查询本地. 没有时使用下载记录中的名称
 * @param startupDelay 启动后等待其他 [EpisodeAutomation] 开始收集事件的时间
 */
class EpisodeEventMonitor(
    private val downloads: Flow<List<MonitoredDownload>>,
    private val store: EpisodeMonitorStore,
    private val getSubjects: suspend () -> List<MonitoredSubject>,
    private val getSubjectDisplay: suspend (subjectId: Int) -> SubjectDisplay?,
    private val eventBus: EpisodeEventBus,
    private val getCurrentTime: () -> Instant = { Clock.System.now() },
    private val startupDelay: Duration = 5.seconds,
) : EpisodeAutomation {
    data class SubjectDisplay(val name: String, val imageUrl: String?)

    private val logger = logger<EpisodeEventMonitor>()
    private val ready = CompletableDeferred<Unit>()
    private val airedCheckLock = Mutex()
    private var lastAiredCheck: Instant? = null

    override suspend fun run(): Unit = coroutineScope {
        var isFirstRun = false
        store.dataStore.updateData { state ->
            isFirstRun = state.startedAt == 0L
            if (isFirstRun) state.copy(startedAt = getCurrentTime().toEpochMilliseconds()) else state
        }
        delay(startupDelay)
        ready.complete(Unit)

        launch {
            downloads.collect { onDownloads(it, isFirstRun) }
        }
        while (true) {
            try {
                checkAired()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "Failed to check aired episodes" }
            }
            delay(AIRED_CHECK_INTERVAL)
        }
    }

    private suspend fun onDownloads(downloads: List<MonitoredDownload>, isFirstRun: Boolean) {
        val now = getCurrentTime().toEpochMilliseconds()
        val newlyFinished = mutableListOf<MonitoredDownload>()
        store.dataStore.updateData { state ->
            newlyFinished.clear()
            val unfinished = state.unfinishedDownloads.toMutableSet()
            val finished = state.finishedDownloads.toMutableMap()
            for (download in downloads) {
                // 自动播放缓存不是用户要求的下载
                if (download.state == null || download.metadata.autoCached) continue
                val createdAt = download.metadata.creationTime
                val finishedAt = finished[download.id]
                if (download.state != MediaCacheState.COMPLETED) {
                    // 已完成的记录在重新校验文件时会短暂变为未完成; 只有删除后重新创建的记录才算新的下载
                    if (finishedAt == null || createdAt > finishedAt) {
                        finished.remove(download.id)
                        unfinished.add(download.id)
                    }
                } else if (unfinished.remove(download.id)) {
                    finished[download.id] = now
                    newlyFinished.add(download)
                } else if (finishedAt == null) {
                    finished[download.id] = now
                    // 文件已经存在时, 新的下载一开始就是完成状态
                    if (!isFirstRun && createdAt >= state.startedAt) newlyFinished.add(download)
                }
            }
            state.copy(unfinishedDownloads = unfinished, finishedDownloads = finished)
        }
        for (download in newlyFinished) {
            eventBus.publish(createDownloadedEvent(download) ?: continue)
        }
    }

    private suspend fun createDownloadedEvent(download: MonitoredDownload): EpisodeEvent.Downloaded? {
        val metadata = download.metadata
        val subjectId = metadata.subjectId.toIntOrNull() ?: return null
        val display = getSubjectDisplay(subjectId)
        return EpisodeEvent.Downloaded(
            subjectId = subjectId,
            subjectName = display?.name?.ifBlank { null }
                ?: metadata.subjectNameCN?.ifBlank { null }
                ?: metadata.subjectNames.firstOrNull().orEmpty(),
            imageUrl = display?.imageUrl,
            episodeId = metadata.episodeId.toIntOrNull() ?: return null,
            sort = metadata.episodeSort,
            episodeName = metadata.episodeName,
            downloadId = download.id,
        )
    }

    /**
     * 检查在看的条目有没有播出新的正片, 有则发布事件. 距上次成功检查不久时不做任何事.
     * 需要 [run] 正在运行.
     */
    suspend fun checkAired() {
        ready.await()
        airedCheckLock.withLock {
            val now = getCurrentTime()
            lastAiredCheck?.let { if (now - it < MIN_AIRED_CHECK_INTERVAL) return }
            val subjects = getSubjects()
            lastAiredCheck = now

            val events = mutableListOf<EpisodeEvent.Aired>()
            store.dataStore.updateData { state ->
                events.clear()
                val airedEpisodes = state.airedEpisodes.toMutableMap()
                for (subject in subjects) {
                    if (subject.episodes.isEmpty()) continue // 剧集列表还没有加载
                    val known = airedEpisodes[subject.subjectId]
                    val newlyAired = subject.episodes.filter { episode ->
                        episode.episodeInfo.type == EpisodeType.MainStory
                                && known?.contains(episode.episodeId) != true
                                && subject.airTime(episode)?.let { it <= now } == true
                    }
                    if (known != null && newlyAired.isEmpty()) continue
                    airedEpisodes[subject.subjectId] = known.orEmpty() + newlyAired.map { it.episodeId }
                    if (known == null) continue
                    newlyAired.filter { it.isWorthNotifying(subject, now) }.mapTo(events) { it.toAiredEvent(subject) }
                }
                state.copy(airedEpisodes = airedEpisodes)
            }
            events.forEach { eventBus.publish(it) }
        }
    }

    /**
     * 很久没有打开应用, 或服务器补录旧剧集时, 早已播出的剧集不再是新剧集.
     */
    private fun EpisodeCollectionInfo.isWorthNotifying(subject: MonitoredSubject, now: Instant): Boolean =
        collectionType != UnifiedCollectionType.DONE
                && collectionType != UnifiedCollectionType.DROPPED
                && subject.airTime(this)?.let { now - it <= MAX_EPISODE_AGE } == true

    private fun MonitoredSubject.airTime(episode: EpisodeCollectionInfo): Instant? =
        recurrence.mapAirDate(episode.episodeInfo.airDate)

    private fun EpisodeCollectionInfo.toAiredEvent(subject: MonitoredSubject) = EpisodeEvent.Aired(
        subjectId = subject.subjectId,
        subjectName = subject.name,
        imageUrl = subject.imageUrl,
        episodeId = episodeId,
        sort = episodeInfo.sort,
        episodeName = episodeInfo.displayName,
    )

    private companion object {
        val AIRED_CHECK_INTERVAL = 1.hours
        val MIN_AIRED_CHECK_INTERVAL = 10.minutes
        val MAX_EPISODE_AGE = 14.days
    }
}
