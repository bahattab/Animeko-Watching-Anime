/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */


package me.him188.ani.app.domain.autodownload

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.him188.ani.app.data.models.episode.EpisodeCollectionInfo
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.preference.AutoDownloadSettings
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.data.models.preference.MediaPreference
import me.him188.ani.app.data.models.preference.MediaSelectorSettings
import me.him188.ani.app.data.models.subject.SplitSeason
import me.him188.ani.app.data.models.subject.SubjectCollectionInfo
import me.him188.ani.app.data.models.subject.SubjectInfo
import me.him188.ani.app.data.models.subject.createTestSubjectCollection
import me.him188.ani.app.data.repository.RepositoryNetworkException
import me.him188.ani.app.data.repository.user.Settings
import me.him188.ani.app.domain.foundation.LoadError
import me.him188.ani.app.domain.media.TestMediaList
import me.him188.ani.app.domain.media.cache.DeleteCacheUseCase
import me.him188.ani.app.domain.media.cache.MediaCache
import me.him188.ani.app.domain.media.cache.MediaCacheState
import me.him188.ani.app.domain.media.cache.TestMediaCache
import me.him188.ani.app.domain.media.cache.engine.MediaCacheEngineKey
import me.him188.ani.app.domain.media.cache.storage.MediaCacheSave
import me.him188.ani.app.domain.media.download.AddDownloadUseCase
import me.him188.ani.app.domain.media.download.DownloadTestStorage
import me.him188.ani.app.domain.media.download.MediaDownloadManager
import me.him188.ani.app.domain.media.download.requestTestCache
import me.him188.ani.app.domain.media.download.requestTestEpisode
import me.him188.ani.app.domain.media.fetch.CompletedConditions
import me.him188.ani.app.domain.media.fetch.MediaFetchSession
import me.him188.ani.app.domain.media.fetch.MediaSourceFetchResult
import me.him188.ani.app.domain.media.selector.DefaultMediaSelector
import me.him188.ani.app.domain.media.selector.MediaSelector
import me.him188.ani.app.domain.media.selector.MediaSelectorContext
import me.him188.ani.app.domain.media.selector.MediaSelectorFactory
import me.him188.ani.datasources.api.DefaultMedia
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.Media
import me.him188.ani.datasources.api.MediaCacheMetadata
import me.him188.ani.datasources.api.MediaExtraFiles
import me.him188.ani.datasources.api.source.MediaFetchRequest
import me.him188.ani.datasources.api.topic.EpisodeRange
import me.him188.ani.datasources.api.topic.UnifiedCollectionType
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * 第 [episode] 集的单集 BT 资源, 其余属性与 [TestMediaList] 首项相同.
 */
internal fun autoDownloadTestMedia(
    episode: Int,
    title: String = "[G] Show - $episode [1080p]",
    alliance: String = "Group",
    resolution: String = "1080P",
    languages: List<String> = listOf("CHS"),
    range: EpisodeRange = EpisodeRange.single(EpisodeSort(episode)),
): DefaultMedia = TestMediaList.first().run {
    copy(
        mediaId = "$title|$alliance|$resolution|$languages",
        originalTitle = title,
        episodeRange = range,
        properties = properties.copy(alliance = alliance, resolution = resolution, subtitleLanguageIds = languages),
    )
}

class DefaultAutoDownloadServiceTest {
    @Test
    fun `downloads new episodes and fills gaps of one line with one query`() = withFixture {
        subscribe(downloadAired = true)
        updateSettings { copy(replaceWithRevision = false) }
        putDownload(autoDownloadTestMedia(2), 2)
        media = (1..4).map { autoDownloadTestMedia(it) }

        service.checkNow()

        assertEquals(setOf(1, 3, 4), created.map { it.second }.toSet())
        assertEquals(1, queried.size)
        assertEquals(AutoDownloadStatus.Added(3), status())
        assertEquals(setOf(1, 3, 4), settings.flow.value.subscriptions.single().addedEpisodeIds.toSet())

        service.checkNow()
        assertEquals(3, created.size)
        assertEquals(AutoDownloadStatus.UpToDate, status())
    }

    @Test
    fun `one season pack serves all wanted episodes`() = withFixture {
        subscribe(downloadAired = true)
        media = listOf(
            autoDownloadTestMedia(1, title = "[G] Show 1-4", range = EpisodeRange.range(EpisodeSort(1), EpisodeSort(4))),
        )
        service.checkNow()
        assertEquals(setOf(1, 2, 3, 4), created.map { it.second }.toSet())
        assertEquals(1, created.map { it.first.mediaId }.distinct().size)
        assertEquals(1, queried.size)
    }

    @Test
    fun `existing pack is reused without querying`() = withFixture {
        subscribe(downloadAired = true)
        val pack = autoDownloadTestMedia(1, title = "Pack", range = EpisodeRange.range(EpisodeSort(1), EpisodeSort(4)))
        putDownload(pack, 1)
        service.checkNow()
        assertEquals(listOf(2, 3, 4), created.map { it.second }.sorted())
        assertEquals(emptyList(), queried)
    }

    @Test
    fun `subscription preference is strict and case insensitive`() = withFixture {
        subscribe { copy(alliance = "beta", resolution = "1080p", subtitleLanguageId = "CHT") }
        media = listOf(
            autoDownloadTestMedia(4, alliance = "Alpha", languages = listOf("CHT")),
            autoDownloadTestMedia(4, alliance = "Beta Subs", resolution = "720P", languages = listOf("CHT")),
            autoDownloadTestMedia(4, alliance = "Beta Subs"),
        )
        service.checkNow()
        assertEquals(emptyList(), created)
        assertEquals(AutoDownloadStatus.WaitingForRelease(1), status())

        val match = autoDownloadTestMedia(4, alliance = "Beta Subs", languages = listOf("CHT"))
        media += match
        service.checkNow()
        assertEquals(listOf(match.mediaId to 4), created.map { it.first.mediaId to it.second })
    }

    @Test
    fun `falls back to saved preference when subscription has none`() = withFixture {
        subscribe()
        savedPreference = MediaPreference.Empty.copy(alliance = "Beta")
        media = listOf(autoDownloadTestMedia(4, alliance = "Alpha"), autoDownloadTestMedia(4, alliance = "Beta"))
        service.checkNow()
        assertEquals("Beta", created.single().first.properties.alliance)
    }

    @Test
    fun `never picks excluded keywords or media excluded by the selector`() = withFixture {
        subscribe()
        updateSettings { copy(excludedKeywords = listOf("hevc", " ")) }
        defaultPreference = MediaPreference.Empty.copy(showWithoutSubtitle = false)
        media = listOf(
            autoDownloadTestMedia(4, title = "[G] Show - 04 [HEVC]"),
            autoDownloadTestMedia(4, title = "[G] Show - 04 raw", languages = emptyList()).copy(extraFiles = MediaExtraFiles.EMPTY),
            autoDownloadTestMedia(3),
        )
        service.checkNow()
        assertEquals(emptyList(), created)
        assertEquals(AutoDownloadStatus.WaitingForRelease(1), status())
    }

    @Test
    fun `picks the newest revision of a new episode`() = withFixture {
        subscribe()
        media = listOf("04", "04v2", "04v3").map { autoDownloadTestMedia(4, title = "[G] Show - $it [1080p]") }
        service.checkNow()
        assertEquals(3, created.single().first.revision())
    }

    @Test
    fun `persisted downloads count before they are restored`() = withFixture {
        subscribe(downloadAired = true)
        media = (1..4).map { autoDownloadTestMedia(it) }
        persisted.value = (1..4).map {
            val cache = requestTestCache(autoDownloadTestMedia(it, alliance = "Other"), 1, it)
            MediaCacheSave(cache.origin, cache.metadata, MediaCacheEngineKey("test"))
        }
        service.checkNow()
        assertEquals(emptyList(), created)
        assertEquals(AutoDownloadStatus.UpToDate, status())
    }

    @Test
    fun `deleted automatic downloads are not added again`() = withFixture {
        subscribe()
        media = listOf(autoDownloadTestMedia(4))
        service.checkNow()
        storage.listFlow.value = emptyList()
        service.subscribe(settings.flow.value.subscriptions.single().copy(addedEpisodeIds = emptyList()))
        runCurrent()
        assertEquals(1, created.size)
        assertEquals(AutoDownloadStatus.UpToDate, status())
    }

    @Test
    fun `concurrent checks do not create duplicates`() = withFixture {
        subscribe()
        media = listOf(autoDownloadTestMedia(4))
        queryGate = CompletableDeferred()
        val checks = List(3) { scope.launch { service.checkNow(if (it == 0) null else 1) } }
        runCurrent()
        assertEquals(AutoDownloadStatus.Checking, status())
        queryGate!!.complete(Unit)
        checks.forEach { it.join() }
        assertEquals(1, created.size)
        // 第一次检查期间提出的两个请求合并为一次检查
        assertEquals(2, subjectLoads)
    }

    @Test
    fun `manual download during the query is respected`() = withFixture {
        subscribe()
        media = listOf(autoDownloadTestMedia(4))
        queryGate = CompletableDeferred()
        val check = scope.launch { service.checkNow() }
        runCurrent()
        putDownload(autoDownloadTestMedia(4, alliance = "Manual"), 4)
        queryGate!!.complete(Unit)
        check.join()
        assertEquals(emptyList(), created)
    }

    @Test
    fun `subscribe starts the check without waiting and unsubscribe keeps downloads`() = withFixture {
        media = listOf(autoDownloadTestMedia(4))
        queryGate = CompletableDeferred()
        service.subscribe(AutoDownloadSubscription(1, "Subject", subscribedAt = NOW))
        runCurrent()
        assertEquals(AutoDownloadStatus.Checking, status())
        queryGate!!.complete(Unit)
        runCurrent()
        assertEquals(AutoDownloadStatus.Added(1), status())

        service.unsubscribe(1)
        assertNull(service.subscription(1).first())
        assertEquals(1, storage.listFlow.value.size)
    }

    @Test
    fun `disabled subscriptions are not checked`() = withFixture {
        subscribe { copy(enabled = false) }
        service.checkNow()
        service.checkNow(1)
        assertEquals(0, subjectLoads)
        assertNull(service.subscription(1).first()!!.lastCheckedAt)
    }

    @Test
    fun `failure of one subject does not stop the others`() = withFixture {
        subscribe()
        subscribe(subjectId = 2)
        subjectFailure = { if (it == 1) throw RepositoryNetworkException() }
        media = listOf(autoDownloadTestMedia(4))
        service.checkNow()
        assertEquals(AutoDownloadStatus.Failed(LoadError.NetworkError), status(1))
        assertEquals(AutoDownloadStatus.Added(1), status(2))
    }

    @Test
    fun `failure to create one episode does not stop the others`() = withFixture {
        subscribe(downloadAired = true)
        media = (1..4).map { autoDownloadTestMedia(it) }
        creationFailure = 3
        service.checkNow()
        assertEquals(setOf(1, 2, 4), created.map { it.second }.toSet())
        assertIs<AutoDownloadStatus.Failed>(status())

        creationFailure = null
        service.checkNow()
        assertEquals(AutoDownloadStatus.Added(1), status())
    }

    @Test
    fun `download that cannot start yet does not block others or get added twice`() = withFixture {
        val gate = CompletableDeferred<Unit>()
        creationGates[1] = gate
        subscribe()
        subscribe(subjectId = 2)
        media = listOf(autoDownloadTestMedia(4))
        service.checkNow()
        assertEquals(AutoDownloadStatus.Added(1), status(2))
        assertEquals(1, created.size)

        service.checkNow(1)
        gate.complete(Unit)
        runCurrent()
        assertEquals(2, created.size)
    }

    @Test
    fun `cancellation propagates and restores the status`() = withFixture {
        subscribe()
        queryGate = CompletableDeferred()
        val check = scope.launch { service.checkNow() }
        runCurrent()
        check.cancelAndJoin()
        assertTrue(check.isCancelled)
        assertEquals(AutoDownloadStatus.UpToDate, status())
        assertNull(service.subscription(1).first()!!.lastCheckedAt)

        queryGate = null
        media = listOf(autoDownloadTestMedia(4))
        service.checkNow()
        assertEquals(AutoDownloadStatus.Added(1), status())
    }

    @Test
    fun `query that never completes times out with the results so far`() = withFixture {
        subscribe()
        completes = false
        media = listOf(autoDownloadTestMedia(4))
        service.checkNow()
        assertEquals(AutoDownloadStatus.Added(1), status())
    }

    @Test
    fun `queries only a few episodes per check and rotates`() = withFixture {
        subscribe(downloadAired = true)
        episodeCount = 5
        service.checkNow()
        assertEquals(listOf(5, 4, 3), queried)
        assertEquals(AutoDownloadStatus.WaitingForRelease(5), status())
        advanceTimeBy(1.hours)
        service.checkNow()
        assertEquals(listOf(5, 4, 3, 2, 1, 5), queried)
    }

    @Test
    fun `waits for unmetered network and continues when available`() = withFixture {
        subscribe()
        media = listOf(autoDownloadTestMedia(4))
        metered.value = true
        scope.launch { service.run() }
        advanceTimeBy(1.minutes)
        assertEquals(AutoDownloadStatus.WaitingForUnmeteredNetwork, status())
        assertEquals(0, subjectLoads)

        metered.value = false
        runCurrent()
        assertEquals(AutoDownloadStatus.Added(1), status())
    }

    @Test
    fun `allowing metered network continues the check`() = withFixture {
        subscribe()
        metered.value = true
        scope.launch { service.run() }
        advanceTimeBy(1.minutes)
        updateSettings { copy(allowMeteredNetwork = true) }
        runCurrent()
        assertEquals(AutoDownloadStatus.WaitingForRelease(1), status())
    }

    @Test
    fun `automation checks after startup and then by the interval`() = withFixture {
        subscribe()
        scope.launch { service.run() }
        runCurrent()
        assertEquals(0, subjectLoads)
        advanceTimeBy(30.seconds)
        assertEquals(1, subjectLoads)
        advanceTimeBy(2.hours)
        assertEquals(1, subjectLoads)
        advanceTimeBy(1.hours)
        assertEquals(2, subjectLoads)

        updateSettings { copy(checkIntervalHours = 1) }
        advanceTimeBy(50.minutes)
        assertEquals(2, subjectLoads)
        advanceTimeBy(10.minutes)
        assertEquals(3, subjectLoads)
    }

    @Test
    fun `revision replaces the old download only after completion and not while playing`() = withFixture {
        subscribe()
        val old = putDownload(autoDownloadTestMedia(4, title = "[G] Show - 04 [1080p]"), 4)
        media = listOf(
            autoDownloadTestMedia(4, title = "[G] Show - 04v2 [1080p]"),
            autoDownloadTestMedia(4, title = "[Other] Show - 04v3 [1080p]", alliance = "Other"),
        )
        service.checkNow()
        assertEquals(AutoDownloadStatus.Added(1), status())
        val revision = storage.listFlow.value.single { it !== old } as TestMediaCache
        assertEquals(2, revision.origin.revision())

        service.checkNow()
        assertEquals(1, created.size)
        assertEquals(emptyList(), deleted)

        revision.state.value = MediaCacheState.COMPLETED
        playing = 1 to 4
        service.checkNow()
        assertEquals(emptyList(), deleted)

        playing = null
        service.checkNow()
        assertEquals(listOf<MediaCache>(old), deleted)
        assertEquals(1, created.size)
    }

    @Test
    fun `revision deleted by the user is not downloaded again`() = withFixture {
        subscribe()
        val old = putDownload(autoDownloadTestMedia(4, title = "[G] Show - 04 [1080p]"), 4)
        media = listOf(autoDownloadTestMedia(4, title = "[G] Show - 04v2 [1080p]"))
        service.checkNow()
        storage.listFlow.value = listOf(old)
        service.checkNow()
        assertEquals(1, created.size)
    }

    @Test
    fun `manually downloaded revision does not delete the old download`() = withFixture {
        subscribe()
        putDownload(autoDownloadTestMedia(4, title = "[G] Show - 04 [1080p]"), 4)
        putDownload(autoDownloadTestMedia(4, title = "[G] Show - 04v2 [1080p]"), 4).state.value = MediaCacheState.COMPLETED
        service.checkNow()
        assertEquals(emptyList(), deleted)
        assertEquals(emptyList(), created)
    }

    @Test
    fun `revisions are only searched for recent episodes and when enabled`() = withFixture {
        subscribe()
        for (episode in 1..4) putDownload(autoDownloadTestMedia(episode), episode)
        updateSettings { copy(replaceWithRevision = false) }
        service.checkNow()
        assertEquals(emptyList(), queried)

        updateSettings { copy(replaceWithRevision = true) }
        service.checkNow()
        assertEquals(listOf(4, 3), queried)
        assertEquals(AutoDownloadStatus.UpToDate, status())
    }

    private fun withFixture(block: suspend Fixture.() -> Unit) = runTest {
        val fixture = Fixture(this)
        try {
            fixture.block()
        } finally {
            fixture.scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }

    /**
     * 每个条目有 [episodeCount] 集, 每周一集, 最后一集在 [NOW] 当天播出. 查询返回 [media].
     */
    private class Fixture(private val testScope: TestScope) {
        val scope = CoroutineScope(
            testScope.backgroundScope.coroutineContext + SupervisorJob(testScope.backgroundScope.coroutineContext[Job]),
        )
        val settings = MutableSettings(AutoDownloadSettings())
        val storage = DownloadTestStorage()
        val persisted = MutableStateFlow<List<MediaCacheSave>>(emptyList())
        val metered = MutableStateFlow(false)

        var episodeCount = 4
        var media: List<Media> = emptyList()
        var savedPreference = MediaPreference.Empty
        var defaultPreference = MediaPreference.Empty
        var subjectFailure: (Int) -> Unit = {}
        var creationFailure: Int? = null
        val creationGates = mutableMapOf<Int, CompletableDeferred<Unit>>()
        var queryGate: CompletableDeferred<Unit>? = null
        var completes = true
        var playing: Pair<Int, Int>? = null

        var subjectLoads = 0
        val queried = mutableListOf<Int>()
        val created = mutableListOf<Pair<Media, Int>>()
        val deleted = mutableListOf<MediaCache>()

        private val downloadManager = MediaDownloadManager(listOf(storage), scope)

        val service = DefaultAutoDownloadService(
            settings = settings,
            defaultMediaPreference = flow { emit(defaultPreference) },
            loadSubject = {
                subjectLoads++
                subjectFailure(it)
                subject(it)
            },
            createFetchSession = { FetchSession(it) },
            selectors = Selectors(),
            downloadManager = downloadManager,
            addDownload = AddDownload(),
            deleteCache = object : DeleteCacheUseCase {
                override suspend fun invoke(cache: MediaCache) {
                    deleted += cache
                    storage.listFlow.value -= cache
                }
            },
            persistedDownloads = persisted,
            isMeteredNetwork = metered,
            isPlaying = { subjectId, episodeId -> playing == subjectId to episodeId },
            getTimeMillis = { NOW + testScope.testScheduler.currentTime },
            checkContext = EmptyCoroutineContext,
        )

        suspend fun subscribe(
            subjectId: Int = 1,
            downloadAired: Boolean = false,
            change: AutoDownloadSubscription.() -> AutoDownloadSubscription = { this },
        ) = updateSettings {
            val subscription =
                AutoDownloadSubscription(subjectId, "Subject", downloadAired = downloadAired, subscribedAt = NOW)
            copy(subscriptions = subscriptions + subscription.change())
        }

        suspend fun updateSettings(update: AutoDownloadSettings.() -> AutoDownloadSettings) = settings.update(update)

        suspend fun status(subjectId: Int = 1) = service.subscription(subjectId).first()!!.status

        fun runCurrent() = testScope.runCurrent()
        fun advanceTimeBy(duration: Duration) {
            testScope.advanceTimeBy(duration)
            testScope.runCurrent()
        }

        fun putDownload(media: Media, episodeId: Int): TestMediaCache =
            requestTestCache(media, 1, episodeId).also { storage.listFlow.value += it }

        private fun episode(id: Int): EpisodeInfo =
            requestTestEpisode(id).copy(airDate = epochMillisToDate(NOW - (episodeCount - id) * WEEK))

        private fun subject(id: Int): SubjectCollectionInfo = createTestSubjectCollection(
            id,
            (1..episodeCount).map { EpisodeCollectionInfo(episode(it), UnifiedCollectionType.NOT_COLLECTED) },
            UnifiedCollectionType.DOING,
        )

        private inner class FetchSession(fetchRequest: MediaFetchRequest) : MediaFetchSession {
            init {
                queried += fetchRequest.episodeId.toInt()
            }

            override val request: Flow<MediaFetchRequest> = flowOf(fetchRequest)
            override val mediaSourceResults: List<MediaSourceFetchResult> = emptyList()
            override val cumulativeResults: Flow<List<Media>> = flow {
                queryGate?.await()
                emit(media)
                awaitCancellation()
            }
            override val hasCompleted: Flow<CompletedConditions> = flow {
                queryGate?.await()
                if (completes) emit(CompletedConditions.AllCompleted)
                awaitCancellation()
            }

            override fun setFetchRequest(request: MediaFetchRequest) = Unit
        }

        private inner class Selectors : MediaSelectorFactory {
            override fun create(
                subjectId: Int,
                episodeId: Int,
                mediaList: Flow<List<Media>>,
                flowCoroutineContext: CoroutineContext,
                fetchRequest: Flow<MediaFetchRequest>?,
            ): MediaSelector = DefaultMediaSelector(
                // 与正式实现一样, 先发出没有加载完的状态
                mediaSelectorContextNotCached = flowOf(
                    MediaSelectorContext.Initial,
                    MediaSelectorContext.EmptyForPreview.copy(episodeInfo = episode(episodeId)),
                ),
                mediaListNotCached = mediaList,
                savedUserPreference = flowOf(savedPreference),
                savedDefaultPreference = flowOf(defaultPreference),
                mediaSelectorSettings = flowOf(MediaSelectorSettings.Default),
                flowCoroutineContext = EmptyCoroutineContext,
                enableCaching = false,
            )
        }

        private inner class AddDownload : AddDownloadUseCase {
            override suspend fun invoke(
                subject: SubjectInfo,
                episode: EpisodeInfo,
                media: Media,
                metadata: MediaCacheMetadata,
                splitSeason: SplitSeason?,
            ): MediaCache {
                creationGates[subject.subjectId]?.await()
                check(episode.episodeId != creationFailure) { "create failed" }
                val cache = requestTestCache(media, subject.subjectId, episode.episodeId)
                created += media to episode.episodeId
                storage.listFlow.value += cache
                return cache
            }
        }
    }

    private class MutableSettings<T>(initial: T) : Settings<T> {
        override val flow = MutableStateFlow(initial)
        override suspend fun set(value: T) {
            flow.value = value
        }

        override suspend fun update(update: T.() -> T) {
            flow.update { it.update() }
        }
    }

    private companion object {
        /**
         * 2026-07-10T04:00:00Z
         */
        const val NOW = 1783656000000L
        const val WEEK = 7 * 24 * 3600 * 1000L
    }
}
