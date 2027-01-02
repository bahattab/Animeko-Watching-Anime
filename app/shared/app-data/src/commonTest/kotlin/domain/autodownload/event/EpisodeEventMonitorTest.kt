/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.event

import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.advanceTimeBy
import me.him188.ani.app.data.models.episode.EpisodeCollectionInfo
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.persistent.MemoryDataStore
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.autodownload.EpisodeEventBus
import me.him188.ani.app.domain.media.cache.MediaCacheState
import me.him188.ani.app.domain.media.cache.engine.MediaCacheEngineKey
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.MediaCacheMetadata
import me.him188.ani.datasources.api.PackedDate
import me.him188.ani.datasources.api.topic.UnifiedCollectionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class EpisodeEventMonitorTest {
    private val startTime = Instant.parse("2026-04-10T12:00:00Z")
    private val store: DataStore<EpisodeMonitorState> = MemoryDataStore(EpisodeMonitorState.Initial)
    private val downloads = MutableStateFlow<List<MonitoredDownload>>(emptyList())
    private var subjects: List<MonitoredSubject> = emptyList()
    private var getSubjectsError: Exception? = null
    private val events = mutableListOf<EpisodeEvent>()

    /** 上一次进程占用的时间. */
    private var elapsed = Duration.ZERO

    /**
     * 模拟一次应用启动, [block] 结束时退出.
     */
    private fun runProcess(block: suspend TestScope.(EpisodeEventMonitor) -> Unit) = runTest {
        val bus = EpisodeEventBus()
        val processStart = startTime + elapsed
        val monitor = EpisodeEventMonitor(
            downloads = downloads,
            store = EpisodeMonitorStore(store),
            getSubjects = { getSubjectsError?.let { throw it } ?: subjects },
            getSubjectDisplay = { null },
            eventBus = bus,
            getCurrentTime = { processStart + testScheduler.currentTime.ms },
            startupDelay = 5.seconds,
        )
        backgroundScope.launch { monitor.run() }
        runCurrent()
        // 其他自动化可能比监视器更晚开始收集
        backgroundScope.launch { bus.events.collect { events.add(it) } }
        advance(6.seconds)
        block(monitor)
        runCurrent()
        elapsed += testScheduler.currentTime.ms
    }

    private val Long.ms get() = Duration.parse("${this}ms")

    private fun TestScope.advance(duration: Duration) {
        advanceTimeBy(duration)
        runCurrent()
    }

    private fun now(): Long = (startTime + elapsed).toEpochMilliseconds()

    private fun download(
        id: String,
        state: MediaCacheState?,
        autoCached: Boolean = false,
        creationTime: Long = 0,
    ) = MonitoredDownload(
        id,
        MediaCacheMetadata(
            subjectId = "1",
            episodeId = "11",
            subjectNameCN = "Subject",
            subjectNames = listOf("Subject"),
            episodeSort = EpisodeSort(1),
            episodeEp = EpisodeSort(1),
            episodeName = "Episode",
            creationTime = creationTime,
            autoCached = autoCached,
        ),
        state,
        MediaCacheEngineKey.Anitorrent,
    )

    private fun episode(
        id: Int,
        airDate: PackedDate,
        type: EpisodeType = EpisodeType.MainStory,
        collectionType: UnifiedCollectionType = UnifiedCollectionType.NOT_COLLECTED,
    ) = EpisodeCollectionInfo(
        EpisodeInfo(episodeId = id, type = type, airDate = airDate, sort = EpisodeSort(id)),
        collectionType,
    )

    private fun subject(vararg episodes: EpisodeCollectionInfo, subjectId: Int = 1) =
        MonitoredSubject(subjectId, "Subject", null, null, episodes.toList())

    private fun downloadedIds() = events.filterIsInstance<EpisodeEvent.Downloaded>().map { it.downloadId }
    private fun airedIds() = events.filterIsInstance<EpisodeEvent.Aired>().map { it.episodeId }

    @Test
    fun `download finished before first run is silent`() = runProcess {
        downloads.value = listOf(download("a", MediaCacheState.COMPLETED))
        runCurrent()
        assertEquals(emptyList(), downloadedIds())
    }

    @Test
    fun `download finishing in this process is published once`() = runProcess {
        downloads.value = listOf(download("a", MediaCacheState.IN_PROGRESS))
        runCurrent()
        downloads.value = listOf(download("a", MediaCacheState.COMPLETED))
        runCurrent()
        // 重新校验文件
        downloads.value = listOf(download("a", MediaCacheState.IN_PROGRESS))
        runCurrent()
        downloads.value = listOf(download("a", MediaCacheState.COMPLETED))
        runCurrent()
        assertEquals(listOf("a"), downloadedIds())
        val event = events.single() as EpisodeEvent.Downloaded
        assertEquals("Subject", event.subjectName)
        assertEquals(11, event.episodeId)
    }

    @Test
    fun `download finished since last run is published after restart only once`() {
        runProcess {
            downloads.value = listOf(download("a", MediaCacheState.PAUSED))
        }
        assertEquals(emptyList(), downloadedIds())
        downloads.value = listOf(download("a", MediaCacheState.COMPLETED))
        runProcess {}
        assertEquals(listOf("a"), downloadedIds())
        runProcess {}
        assertEquals(listOf("a"), downloadedIds())
    }

    @Test
    fun `records restored in parts do not lose progress`() {
        runProcess {
            downloads.value = listOf(download("a", MediaCacheState.IN_PROGRESS))
        }
        downloads.value = emptyList()
        runProcess {
            downloads.value = listOf(download("a", null))
            runCurrent()
            downloads.value = listOf(download("a", MediaCacheState.COMPLETED))
        }
        assertEquals(listOf("a"), downloadedIds())
    }

    @Test
    fun `new download that is complete from the start is published`() {
        runProcess {}
        runProcess {
            downloads.value = listOf(download("a", MediaCacheState.COMPLETED, creationTime = now()))
        }
        assertEquals(listOf("a"), downloadedIds())
    }

    @Test
    fun `download created again after deletion is published again`() {
        runProcess {
            downloads.value = listOf(download("a", MediaCacheState.IN_PROGRESS))
            runCurrent()
            downloads.value = listOf(download("a", MediaCacheState.COMPLETED))
            runCurrent()
            downloads.value = emptyList()
        }
        runProcess {
            val createdAt = now() + 1000
            downloads.value = listOf(download("a", MediaCacheState.IN_PROGRESS, creationTime = createdAt))
            runCurrent()
            downloads.value = listOf(download("a", MediaCacheState.COMPLETED, creationTime = createdAt))
        }
        assertEquals(listOf("a", "a"), downloadedIds())
    }

    @Test
    fun `automatic playback cache is skipped`() = runProcess {
        downloads.value = listOf(download("a", MediaCacheState.IN_PROGRESS, autoCached = true))
        runCurrent()
        downloads.value = listOf(download("a", MediaCacheState.COMPLETED, autoCached = true))
        runCurrent()
        assertEquals(emptyList(), downloadedIds())
    }

    @Test
    fun `first look at aired episodes is silent and later ones are published once`() {
        val first = episode(1, PackedDate(2026, 4, 9))
        val second = episode(2, PackedDate(2026, 4, 12))
        subjects = listOf(subject(first, second))
        runProcess {
            assertEquals(emptyList(), airedIds())
            advance(4.days)
            assertEquals(listOf(2), airedIds())
            advance(1.days)
            assertEquals(listOf(2), airedIds())
        }
        runProcess {}
        assertEquals(listOf(2), airedIds())
    }

    @Test
    fun `episode aired while the app was closed is published on next start`() {
        subjects = listOf(subject(episode(1, PackedDate(2026, 4, 9)), episode(2, PackedDate(2026, 4, 12))))
        runProcess {}
        elapsed += 4.days
        runProcess {}
        assertEquals(listOf(2), airedIds())
    }

    @Test
    fun `newly watched subject is recorded silently`() {
        subjects = listOf(subject(episode(1, PackedDate(2026, 4, 9))))
        runProcess {
            subjects += subject(episode(21, PackedDate(2026, 4, 9)), subjectId = 2)
            advance(2.hours)
        }
        assertEquals(emptyList(), airedIds())
    }

    @Test
    fun `specials watched and long aired episodes are not published`() {
        subjects = listOf(subject(episode(1, PackedDate(2026, 4, 9))))
        runProcess {}
        subjects = listOf(
            subject(
                episode(1, PackedDate(2026, 4, 9)),
                episode(2, PackedDate(2026, 4, 9), type = EpisodeType.SP),
                episode(3, PackedDate(2026, 4, 9), collectionType = UnifiedCollectionType.DONE),
                episode(4, PackedDate(2026, 1, 1)),
            ),
        )
        elapsed += 1.hours
        runProcess {}
        assertEquals(emptyList(), airedIds())
    }

    @Test
    fun `failed check is retried`() = runProcess { monitor ->
        advance(5.minutes)
        getSubjectsError = IllegalStateException("offline")
        advance(1.hours)
        getSubjectsError = null
        subjects = listOf(subject(episode(1, PackedDate(2026, 4, 9)), episode(2, PackedDate(2026, 4, 12))))
        monitor.checkAired()
        advance(4.days)
        assertEquals(listOf(2), airedIds())
    }
}
