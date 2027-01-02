/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */


package me.him188.ani.app.domain.autodownload

import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.preference.AutoDownloadSettings
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.data.models.preference.MediaPreference
import me.him188.ani.app.data.models.subject.SubjectCollectionInfo
import me.him188.ani.app.data.repository.RepositoryException
import me.him188.ani.app.data.repository.user.Settings
import me.him188.ani.app.domain.foundation.LoadError
import me.him188.ani.app.domain.media.cache.DeleteCacheUseCase
import me.him188.ani.app.domain.media.cache.MediaCacheState
import me.him188.ani.app.domain.media.cache.storage.MediaCacheSave
import me.him188.ani.app.domain.media.download.AddDownloadUseCase
import me.him188.ani.app.domain.media.download.BatchDownloadPlanner
import me.him188.ani.app.domain.media.download.EpisodeDownloadPlan
import me.him188.ani.app.domain.media.download.ExistingDownload
import me.him188.ani.app.domain.media.download.MediaDownloadManager
import me.him188.ani.app.domain.media.download.mediaOrNull
import me.him188.ani.app.domain.media.fetch.MediaFetchSession
import me.him188.ani.app.domain.media.fetch.MediaSourceFetchState
import me.him188.ani.app.domain.media.fetch.create
import me.him188.ani.app.domain.media.selector.MediaSelectorFactory
import me.him188.ani.app.domain.media.selector.MediaSourceSelectionSnapshot
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.Media
import me.him188.ani.datasources.api.MediaCacheMetadata
import me.him188.ani.datasources.api.minus
import me.him188.ani.datasources.api.source.MediaFetchRequest
import me.him188.ani.datasources.api.source.MediaSourceKind
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import me.him188.ani.utils.platform.currentTimeMillis
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * 应用内的自动下载引擎. 所有检查依次进行, 一次检查只查询少量剧集, 没有资源的剧集留到下次.
 *
 * @param loadSubject 从服务器刷新并返回条目与全部剧集; 条目不存在时为 `null`
 * @param persistedDownloads 持久化的下载记录. 启动时下载尚未恢复、或引擎不可用时, 仍然包含全部记录
 * @param isPlaying 是否正在播放该条目的该集
 */
class DefaultAutoDownloadService(
    private val settings: Settings<AutoDownloadSettings>,
    private val defaultMediaPreference: Flow<MediaPreference>,
    private val loadSubject: suspend (subjectId: Int) -> SubjectCollectionInfo?,
    private val createFetchSession: suspend (MediaFetchRequest) -> MediaFetchSession,
    private val selectors: MediaSelectorFactory,
    private val downloadManager: MediaDownloadManager,
    private val addDownload: AddDownloadUseCase,
    private val deleteCache: DeleteCacheUseCase,
    private val persistedDownloads: Flow<List<MediaCacheSave>>,
    private val isMeteredNetwork: Flow<Boolean>,
    private val isPlaying: (subjectId: Int, episodeId: Int) -> Boolean,
    private val getTimeMillis: () -> Long = { currentTimeMillis() },
    private val checkContext: CoroutineContext = Dispatchers.Default,
) : AutoDownloadService, EpisodeAutomation {
    private data class CheckState(val status: AutoDownloadStatus, val lastCheckedAt: Long?)

    private val states = MutableStateFlow<Map<Int, CheckState>>(emptyMap())

    /**
     * 保证同一时间只检查一个条目, 并保护 [completedChecks] 和 [lastQueried].
     */
    private val checkLock = Mutex()
    private val sequence = atomic(0L)

    /**
     * 每个条目最近一次完成的检查开始时的 [sequence].
     */
    private val completedChecks = mutableMapOf<Int, Long>()

    /**
     * 剧集最近一次查询数据源的时间, 让每次检查优先查询等待最久的剧集.
     */
    private val lastQueried = mutableMapOf<Int, Long>()

    /**
     * 正在创建下载的条目和剧集. BT 引擎可能要等应用回到前台才能创建, 检查不等待太久, 也不重复添加.
     */
    private val pendingAdds = MutableStateFlow<Set<Pair<Int, Int>>>(emptySet())

    override val subscriptions: Flow<List<AutoDownloadSubscriptionState>> =
        combine(settings.flow, states) { settings, states ->
            settings.subscriptions.sortedByDescending { it.subscribedAt }.map { subscription ->
                val state = states[subscription.subjectId]
                AutoDownloadSubscriptionState(
                    subscription,
                    state?.status ?: AutoDownloadStatus.UpToDate,
                    state?.lastCheckedAt,
                )
            }
        }.distinctUntilChanged()

    override fun subscription(subjectId: Int): Flow<AutoDownloadSubscriptionState?> =
        subscriptions.map { list -> list.firstOrNull { it.subscription.subjectId == subjectId } }.distinctUntilChanged()

    override suspend fun subscribe(subscription: AutoDownloadSubscription) {
        settings.update {
            val existing = subscriptions.firstOrNull { it.subjectId == subscription.subjectId }
            val new = subscription.copy(
                subscribedAt = subscription.subscribedAt.takeIf { it != 0L } ?: getTimeMillis(),
                addedEpisodeIds = (existing?.addedEpisodeIds.orEmpty() + subscription.addedEpisodeIds).distinct(),
                revisionMediaIds = (existing?.revisionMediaIds.orEmpty() + subscription.revisionMediaIds).distinct(),
            )
            copy(subscriptions = subscriptions.filter { it.subjectId != subscription.subjectId } + new)
        }
        if (subscription.enabled) {
            val requestedAt = sequence.incrementAndGet()
            downloadManager.backgroundScope.launch { check(subscription.subjectId, requestedAt) }
        }
    }

    override suspend fun unsubscribe(subjectId: Int) {
        settings.update { copy(subscriptions = subscriptions.filter { it.subjectId != subjectId }) }
        states.update { it - subjectId }
    }

    override suspend fun checkNow(subjectId: Int?) {
        val requestedAt = sequence.incrementAndGet()
        if (subjectId != null) {
            check(subjectId, requestedAt)
            return
        }
        for (subscription in settings.flow.first().subscriptions) {
            check(subscription.subjectId, requestedAt)
        }
    }

    override suspend fun run() = coroutineScope {
        launch {
            combine(settings.flow.map { it.allowMeteredNetwork }, isMeteredNetwork) { allow, metered -> allow || !metered }
                .distinctUntilChanged()
                .collect { allowed ->
                    if (!allowed) return@collect
                    val requestedAt = sequence.incrementAndGet()
                    for ((subjectId, state) in states.value) {
                        if (state.status == AutoDownloadStatus.WaitingForUnmeteredNetwork) check(subjectId, requestedAt)
                    }
                }
        }

        delay(STARTUP_DELAY)
        var lastCheck: Long? = null
        settings.flow.map { it.checkIntervalHours.coerceAtLeast(1).hours }.distinctUntilChanged()
            .collectLatest { interval ->
                while (true) {
                    lastCheck?.let { delay((interval - (getTimeMillis() - it).milliseconds).coerceAtMost(interval)) }
                    checkNow()
                    lastCheck = getTimeMillis()
                }
            }
    }

    /**
     * 检查一个启用的订阅, 失败只反映在状态中.
     * @param requestedAt 请求检查时的 [sequence]. 等待期间已经有在请求之后开始的检查完成时, 不重复检查
     */
    private suspend fun check(subjectId: Int, requestedAt: Long) = withContext(checkContext) {
        checkLock.withLock {
            if ((completedChecks[subjectId] ?: 0) > requestedAt) return@withLock
            val settings = settings.flow.first()
            val subscription = settings.subscriptions.firstOrNull { it.subjectId == subjectId && it.enabled }
                ?: return@withLock

            val startedAt = sequence.incrementAndGet()
            val previous = states.value[subjectId]
            states.update { it + (subjectId to CheckState(AutoDownloadStatus.Checking, previous?.lastCheckedAt)) }
            var completed: CheckState? = null
            try {
                val status = try {
                    check(subscription, settings)
                } catch (e: Exception) {
                    // 被取消时才传播; 数据源内部泄漏的 CancellationException 按失败处理
                    currentCoroutineContext().ensureActive()
                    logger.warn(e) { "Failed to check auto download for subject $subjectId" }
                    AutoDownloadStatus.Failed(e.toLoadError())
                }
                val skipped = status == AutoDownloadStatus.WaitingForUnmeteredNetwork
                if (!skipped) completedChecks[subjectId] = startedAt
                completed = CheckState(status, if (skipped) previous?.lastCheckedAt else getTimeMillis())
            } finally {
                val state = completed ?: previous
                states.update { if (state == null || subjectId !in it) it - subjectId else it + (subjectId to state) }
            }
        }
    }

    private suspend fun check(subscription: AutoDownloadSubscription, settings: AutoDownloadSettings): AutoDownloadStatus {
        val subjectId = subscription.subjectId
        if (settings.replaceWithRevision) deleteReplacedDownloads(subscription)
        if (!settings.allowMeteredNetwork && isMeteredNetwork.first()) return AutoDownloadStatus.WaitingForUnmeteredNetwork
        val collection = loadSubject(subjectId) ?: return AutoDownloadStatus.Failed(LoadError.NoResults)
        return Check(subscription, settings, collection, existingDownloads(subjectId)).run()
    }

    /**
     * 该条目的全部下载记录.
     */
    private suspend fun existingDownloads(subjectId: Int): List<ExistingDownload> {
        val saved = persistedDownloads.first().map { it.origin to it.metadata }
        val loaded = downloadManager.findCaches { it.metadata.subjectId == subjectId.toString() }.map { it.origin to it.metadata }
        return (saved + loaded).filter { (_, metadata) -> metadata.subjectId == subjectId.toString() }
            .mapNotNull { (origin, metadata) -> metadata.episodeId.toIntOrNull()?.let { ExistingDownload(origin, it) } }
            .distinctBy { it.origin.mediaId to it.episodeId }
    }

    /**
     * 删除已经由自动添加的修正版取代的旧版. 修正版还没有下载完成, 或该集正在播放时, 留到下次检查.
     */
    private suspend fun deleteReplacedDownloads(subscription: AutoDownloadSubscription) {
        if (subscription.revisionMediaIds.isEmpty()) return
        val caches = downloadManager.findCaches { it.metadata.subjectId == subscription.subjectId.toString() }
        for (revision in caches) {
            if (revision.origin.mediaId !in subscription.revisionMediaIds) continue
            if (revision.state.first() != MediaCacheState.COMPLETED) continue
            val episodeId = revision.metadata.episodeId.toIntOrNull() ?: continue
            for (old in caches) {
                if (old.metadata.episodeId != revision.metadata.episodeId || !revision.origin.isRevisionOf(old.origin)) continue
                if (isPlaying(subscription.subjectId, episodeId)) continue
                try {
                    deleteCache(old)
                    logger.info { "Replaced ${old.origin.originalTitle} with ${revision.origin.originalTitle}" }
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    logger.warn(e) { "Failed to delete replaced download ${old.cacheId}" }
                }
            }
        }
    }

    private suspend fun updateSubscription(
        subjectId: Int,
        update: AutoDownloadSubscription.() -> AutoDownloadSubscription,
    ) = settings.update {
        copy(subscriptions = subscriptions.map { if (it.subjectId == subjectId) it.update() else it })
    }

    private suspend fun isEnabled(subjectId: Int): Boolean =
        settings.flow.first().subscriptions.any { it.subjectId == subjectId && it.enabled }

    /**
     * 对一个条目的一次检查.
     */
    private inner class Check(
        private val subscription: AutoDownloadSubscription,
        private val settings: AutoDownloadSettings,
        private val collection: SubjectCollectionInfo,
        private val existing: List<ExistingDownload>,
    ) {
        private val subject = collection.subjectInfo
        private val episodes = collection.episodes.map { it.episodeInfo }
        private val today = epochMillisToDate(getTimeMillis())

        private var addedCount = 0
        private var failure: Throwable? = null

        suspend fun run(): AutoDownloadStatus {
            val downloadedIds = existing.mapTo(HashSet()) { it.episodeId } +
                    pendingAdds.value.filter { it.first == subject.subjectId }.map { it.second }
            val waiting = subscription.wantedEpisodes(collection.episodes, downloadedIds, today).toMutableList()
            downloadWanted(waiting)
            if (settings.replaceWithRevision) downloadRevisions()

            failure?.let { return AutoDownloadStatus.Failed(it.toLoadError()) }
            return when {
                addedCount > 0 -> AutoDownloadStatus.Added(addedCount)
                waiting.isNotEmpty() -> AutoDownloadStatus.WaitingForRelease(waiting.size)
                else -> AutoDownloadStatus.UpToDate
            }
        }

        /**
         * 处理过的剧集从 [waiting] 中移除, 剩下的没有找到资源或留到下次查询.
         */
        private suspend fun downloadWanted(waiting: MutableList<EpisodeInfo>) {
            // 已有的合集覆盖的剧集不需要查询
            for ((episodeId, plan) in BatchDownloadPlanner.plan(waiting.toList(), emptyList(), existing)) {
                val episode = waiting.first { it.episodeId == episodeId }
                val media = plan.mediaOrNull ?: continue
                add(episode, media)
                waiting.remove(episode)
            }

            for (episode in waiting.toList().inQueryOrder(MAX_QUERIES)) {
                if (episode !in waiting) continue // 之前的查询已经一起下载
                if (!isEnabled(subject.subjectId)) return
                val candidates = query(episode)
                val chosen = candidates.choose() ?: continue
                val plans = BatchDownloadPlanner.plan(
                    waiting.toList(),
                    candidates.line(chosen, subject.allNames),
                    existing,
                    pinned = chosen,
                    pinnedEpisodeId = episode.episodeId,
                )
                for ((episodeId, plan) in plans) {
                    val media = (plan as? EpisodeDownloadPlan.Create)?.media ?: continue
                    val target = waiting.first { it.episodeId == episodeId }
                    if (target != episode && !candidates.isIncludedFor(media, target)) continue
                    add(target, media)
                    waiting.remove(target)
                }
            }
        }

        /**
         * 为最近播出、已有单集 BT 下载的剧集查找修正版.
         */
        private suspend fun downloadRevisions() {
            val downloads = collection.episodes
                .filter { !it.isWatched() && it.episodeInfo.type == EpisodeType.MainStory }
                .map { it.episodeInfo }
                .filter { it.airDate.isValid && it.airDate <= today && today - it.airDate <= REVISION_MAX_AGE }
                .mapNotNull { episode ->
                    val download = existing.filter { it.episodeId == episode.episodeId }.maxByOrNull { it.origin.revision() }
                    download?.takeIf { it.origin.kind == MediaSourceKind.BitTorrent }?.let { episode to it.origin }
                }
                .toMap()
            for (episode in downloads.keys.toList().inQueryOrder(MAX_REVISION_QUERIES)) {
                if (!isEnabled(subject.subjectId)) return
                val revision = query(episode).revisionOf(downloads.getValue(episode)) ?: continue
                if (revision.mediaId in subscription.revisionMediaIds) continue // 用户删除了自动添加的修正版
                add(episode, revision, isRevision = true)
            }
        }

        private fun List<EpisodeInfo>.inQueryOrder(limit: Int): List<EpisodeInfo> =
            sortedWith(compareBy<EpisodeInfo> { lastQueried[it.episodeId] ?: 0L }.thenByDescending { it.sort }).take(limit)

        private suspend fun query(episode: EpisodeInfo): AutoDownloadCandidates = coroutineScope {
            lastQueried[episode.episodeId] = getTimeMillis()
            val session = createFetchSession(MediaFetchRequest.create(subject, episode, episodes))
            val selector = selectors.create(
                subject.subjectId, episode.episodeId, session.cumulativeResults, fetchRequest = session.latestRequest,
            )
            val results = MutableStateFlow<List<Media>>(emptyList())
            val collector = launch { session.cumulativeResults.collect { results.value = it } }
            try {
                val media = withTimeoutOrNull(QUERY_TIMEOUT) {
                    session.hasCompleted.first { it.allCompleted() }
                    session.cumulativeResults.first()
                } ?: results.value
                if (media.isEmpty()) session.throwIfAllFailed()

                // 只使用查询结束时的结果; 选源信息没有加载完时筛选不完整, 不能用于自动选择
                val snapshot = withTimeoutOrNull(SELECTOR_TIMEOUT) {
                    selector.autoSelectSnapshots(
                        flowOf(
                            listOf(
                                MediaSourceSelectionSnapshot("", MediaSourceKind.WEB, MediaSourceFetchState.Idle, media),
                            ),
                        ),
                    ).first { it.context.allFieldsLoaded() }
                } ?: error("Media selector context not loaded")
                AutoDownloadCandidates(
                    media, snapshot, defaultMediaPreference.first(), subscription, settings.excludedKeywords,
                    isSupported = { media -> downloadManager.storages.any { it.engine.supports(media) } },
                )
            } finally {
                collector.cancel()
            }
        }

        /**
         * 创建下载并记录到订阅中. 在应用作用域中进行, 检查被取消时也保持两者一致. 失败时记录到 [failure], 不影响其他剧集.
         */
        private suspend fun add(episode: EpisodeInfo, media: Media, isRevision: Boolean = false) {
            // 查询期间用户可能已经手动下载
            if (!isRevision && existingDownloads(subject.subjectId).any { it.episodeId == episode.episodeId }) return
            val key = subject.subjectId to episode.episodeId
            if (key in pendingAdds.value) return
            pendingAdds.update { it + key }
            val adding = downloadManager.backgroundScope.async {
                runCatching {
                    addDownload(
                        subject, episode, media,
                        MediaCacheMetadata(MediaFetchRequest.create(subject, episode)),
                        collection.relations.splitSeason,
                    )
                    updateSubscription(subject.subjectId) {
                        if (isRevision) {
                            copy(revisionMediaIds = (revisionMediaIds + media.mediaId).distinct())
                        } else {
                            copy(addedEpisodeIds = (addedEpisodeIds + episode.episodeId).distinct())
                        }
                    }
                }
            }
            adding.invokeOnCompletion { pendingAdds.update { it - key } }
            val result = withTimeoutOrNull(ADD_TIMEOUT) { adding.await() }
            if (result == null) {
                logger.info { "Episode ${episode.sort} of subject ${subject.subjectId} is still being added" }
                addedCount++
                return
            }
            result.onSuccess {
                addedCount++
                logger.info { "Added episode ${episode.sort} of subject ${subject.subjectId}: ${media.originalTitle}" }
            }.onFailure {
                logger.warn(it) { "Failed to add episode ${episode.episodeId} of subject ${subject.subjectId}" }
                failure = it
            }
        }
    }

    private companion object {
        private val logger = logger<DefaultAutoDownloadService>()

        private val STARTUP_DELAY = 20.seconds
        private val QUERY_TIMEOUT = 60.seconds
        private val SELECTOR_TIMEOUT = 30.seconds
        private val ADD_TIMEOUT = 30.seconds

        /**
         * 一次检查中一个条目最多查询数据源的次数. 一次查询可以下载同一线路的多集.
         */
        private const val MAX_QUERIES = 3
        private const val MAX_REVISION_QUERIES = 2

        /**
         * 播出超过这么久的剧集不再查找修正版.
         */
        private val REVISION_MAX_AGE = 14.days
    }
}

private fun Throwable.toLoadError(): LoadError = LoadError.fromException(
    if (this is CancellationException) this else RepositoryException.wrapOrThrowCancellation(this),
)

/**
 * 所有启用的数据源都失败时抛出其中一个的异常, 以区分查询失败与没有资源.
 */
private fun MediaFetchSession.throwIfAllFailed() {
    val states = mediaSourceResults.map { it.state.value }.filter { it != MediaSourceFetchState.Disabled }
    val failures = states.map { (it as? MediaSourceFetchState.Failed)?.cause ?: return }
    failures.firstOrNull()?.let { throw it }
}
