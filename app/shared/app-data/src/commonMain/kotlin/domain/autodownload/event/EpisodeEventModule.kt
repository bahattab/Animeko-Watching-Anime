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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import me.him188.ani.app.data.models.subject.listCoverUrl
import me.him188.ani.app.data.repository.subject.SubjectCollectionRepository
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.autodownload.EpisodeAutomation
import me.him188.ani.app.domain.media.cache.MediaCacheState
import me.him188.ani.app.domain.media.download.MediaDownload
import me.him188.ani.app.domain.media.download.MediaDownloadManager
import me.him188.ani.datasources.api.topic.UnifiedCollectionType
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

internal val episodeEventModule: Module = module {
    single {
        val subjects = get<SubjectCollectionRepository>()
        EpisodeEventMonitor(
            downloads = get<MediaDownloadManager>().monitoredDownloads(),
            store = get(),
            getSubjects = { subjects.getWatchingSubjects() },
            getSubjectDisplay = { subjectId ->
                subjects.getSubjectDisplayInfoOffline(subjectId).first()
                    ?.let { EpisodeEventMonitor.SubjectDisplay(it.displayName, it.imageThumb.ifBlank { null }) }
            },
            eventBus = get(),
        )
    } bind EpisodeAutomation::class
    single {
        EpisodeNotifier(
            settings = get<SettingsRepository>().episodeNotificationSettings.flow,
            eventBus = get(),
            presenter = getOrNull(),
        )
    } bind EpisodeAutomation::class
    factory {
        EpisodeBackgroundCheck(
            monitor = get(),
            autoDownloadService = getOrNull(),
            autoDownloadSettings = get<SettingsRepository>().autoDownloadSettings.flow,
            downloads = get<MediaDownloadManager>().monitoredDownloads(),
            meteredNetworkDetector = get(),
        )
    }
}

/**
 * 刷新最近操作过的在看条目, 刷新失败时使用本地记录: 播出时间早已确定, 离线时也能判断.
 */
private suspend fun SubjectCollectionRepository.getWatchingSubjects(): List<MonitoredSubject> {
    try {
        updateRecentlyUpdatedSubjectCollections(RECENT_SUBJECTS, UnifiedCollectionType.DOING)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger<EpisodeEventMonitor>().warn { "Failed to refresh watching subjects, using local records: $e" }
    }
    return mostRecentlyUpdatedSubjectCollectionsFlow(MAX_SUBJECTS, listOf(UnifiedCollectionType.DOING)).first()
        .map { info ->
            MonitoredSubject(
                subjectId = info.subjectId,
                name = info.subjectInfo.displayName,
                imageUrl = info.subjectInfo.listCoverUrl.ifBlank { null },
                recurrence = info.recurrence,
                episodes = info.episodes,
            )
        }
}

private const val RECENT_SUBJECTS = 30
private const val MAX_SUBJECTS = 64

/**
 * 只观察状态, 不触发 [MediaDownload.snapshot] 的速度统计.
 */
private fun MediaDownloadManager.monitoredDownloads(): Flow<List<MonitoredDownload>> =
    downloads.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptyList()) else combine(list.map { it.monitored() }) { it.toList() }
    }.distinctUntilChanged()

private fun MediaDownload.monitored(): Flow<MonitoredDownload> = cache.state
    .map<MediaCacheState, MediaCacheState?> { it }
    // 引擎未连接时一条记录可能长时间没有状态, 不能阻塞其他记录
    .onStart { emit(null) }
    .catch { emit(MediaCacheState.FAILED) }
    .distinctUntilChanged()
    .map { MonitoredDownload(id, metadata, it, engineKey) }
