/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.him188.ani.app.data.models.episode.EpisodeCollectionInfo
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.preference.MediaLibraryServer
import me.him188.ani.app.data.models.preference.MediaLibraryServerType
import me.him188.ani.app.data.models.preference.MediaLibrarySettings
import me.him188.ani.app.data.models.subject.SubjectCollectionInfo
import me.him188.ani.app.data.models.subject.createTestSubjectCollection
import me.him188.ani.app.data.persistent.MemoryDataStore
import me.him188.ani.app.data.persistent.database.dao.SubjectRelations
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.autodownload.EpisodeEventBus
import me.him188.ani.app.domain.media.TestMediaList
import me.him188.ani.app.domain.media.cache.MediaCache
import me.him188.ani.app.domain.media.cache.MediaCacheState
import me.him188.ani.app.domain.media.cache.TestMediaCache
import me.him188.ani.datasources.api.CachedMedia
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.MediaCacheMetadata
import me.him188.ani.datasources.api.PackedDate
import me.him188.ani.datasources.api.topic.ResourceLocation
import me.him188.ani.datasources.api.topic.UnifiedCollectionType
import me.him188.ani.utils.ktor.asScopedHttpClient
import me.him188.ani.utils.platform.annotations.TestOnly
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(TestOnly::class, ExperimentalCoroutinesApi::class)
class DesktopMediaLibraryTest {
    private val temp = Files.createTempDirectory("media-library-test").toFile()
    private val downloads = temp.resolve("downloads").apply { mkdir() }
    private val library = temp.resolve("library").apply { mkdir() }
    private val records = MemoryDataStore(MediaLibraryRecords.Empty)
    private val jpeg = byteArrayOf(-1, -40, -1, 0)
    private val subjects = mutableMapOf(1 to subject(1, "Show", 2023))
    private val settings = MutableStateFlow(MediaLibrarySettings(enabled = true, directory = library.path, writeNfo = false))
    private val caches = mutableListOf<MediaCache>()
    private val season = library.resolve("Show (2023)/Season 01")

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
    }

    private fun subject(id: Int, name: String, year: Int, mainSubjects: List<Int> = emptyList()): SubjectCollectionInfo =
        createTestSubjectCollection(
            id,
            (1..3).map {
                EpisodeCollectionInfo(
                    EpisodeInfo(id * 10 + it, EpisodeType.MainStory, nameCn = "第${it}话", sort = EpisodeSort(it), ep = EpisodeSort(it)),
                    UnifiedCollectionType.WISH,
                )
            },
            UnifiedCollectionType.DOING,
        ).let {
            it.copy(
                subjectInfo = it.subjectInfo.copy(
                    nameCn = name, name = name, airDate = PackedDate(year, 1, 1), imageLarge = "https://example.com/cover",
                ),
                relations = SubjectRelations.Empty.copy(seriesMainSubjectIds = mainSubjects),
            )
        }

    private fun file(name: String, content: String): File =
        downloads.resolve(name).apply { parentFile.mkdirs(); writeText(content) }

    private fun download(
        file: File,
        episode: Int = 1,
        subjectId: Int = 1,
        createdAt: Long = 0,
        mediaId: String = file.name,
    ): MediaCache = TestMediaCache(
        CachedMedia(TestMediaList.first().copy(mediaId = mediaId), "test", ResourceLocation.LocalFile(file.path)),
        MediaCacheMetadata(
            subjectId = subjectId.toString(),
            episodeId = (subjectId * 10 + episode).toString(),
            subjectNames = listOf("Show"),
            episodeSort = EpisodeSort(episode),
            episodeName = "",
            creationTime = createdAt,
        ),
    ).apply { state.value = MediaCacheState.COMPLETED }

    private fun exporter() = MediaLibraryExporter(
        records,
        loadSubject = { subjects[it] ?: throw IOException("offline") },
        downloadImage = { jpeg },
    )

    private suspend fun export(cache: MediaCache) = exporter().export(cache, settings.value)

    private fun sameFile(a: File, b: File) = Files.isSameFile(a.toPath(), b.toPath())

    @Test
    fun `links the episode and repeating changes nothing`() = runTest {
        val source = file("release 01.mkv", "v1")
        val cache = download(source)
        assertEquals(MediaLibraryExportStatus.ADDED, export(cache))
        val target = season.resolve("Show S01E01.mkv")
        assertTrue(sameFile(source, target))
        assertEquals(MediaLibraryExportStatus.ALREADY_THERE, export(cache))
        assertEquals(listOf("Show S01E01.mkv"), season.list()!!.toList())
    }

    @Test
    fun `copies when links are not possible`() = runTest {
        val source = file("a.mkv", "content").toPath()
        val files = MediaLibraryFiles(library.toPath(), records) { _, _ -> throw UnsupportedOperationException() }
        val target = files.resolve("Show", "a.mkv")
        assertEquals(MediaLibraryExportStatus.ADDED, files.place(source, target, 1, 11, "r1"))
        assertEquals("content", target.toFile().readText())
        assertFalse(Files.isSameFile(source, target))
        assertEquals(MediaLibraryExportStatus.ALREADY_THERE, files.place(source, target, 1, 11, "r1"))
        assertEquals(listOf("a.mkv"), target.parent.toFile().list()!!.toList())

        // 记录丢失后仍能认出同一文件
        records.data.value = MediaLibraryRecords.Empty
        assertEquals(MediaLibraryExportStatus.ALREADY_THERE, files.place(source, target, 1, 11, "r1"))
    }

    @Test
    fun `a failed copy leaves nothing behind`() = runTest {
        val files = MediaLibraryFiles(library.toPath(), records) { link, _ ->
            Files.writeString(link, "partial")
            throw Error("killed")
        }
        val target = files.resolve("Show", "a.mkv")
        assertFailsWith<Error> { files.place(file("a.mkv", "content").toPath(), target, 1, 11, "r1") }
        assertEquals(emptyList(), target.parent.toFile().list()!!.toList())
        assertEquals(MediaLibraryRecords.Empty, records.data.value)
    }

    @Test
    fun `never overwrites a file the app did not create`() = runTest {
        season.mkdirs()
        val foreign = season.resolve("Show S01E01.mkv").apply { writeText("mine") }
        file("a.chs.ass", "subtitle")
        assertEquals(MediaLibraryExportStatus.CONFLICT, export(download(file("a.mkv", "v1"))))
        assertEquals("mine", foreign.readText())
        assertEquals(1, season.list()!!.size)
    }

    @Test
    fun `never overwrites a file that was changed after the app created it`() = runTest {
        export(download(file("a.mkv", "v1"), createdAt = 1))
        val target = season.resolve("Show S01E01.mkv")
        target.delete()
        target.writeText("edited by the user")
        assertEquals(MediaLibraryExportStatus.CONFLICT, export(download(file("a v2.mkv", "v2"), createdAt = 2)))
        assertEquals("edited by the user", target.readText())
    }

    @Test
    fun `a corrected release replaces the old files`() = runTest {
        file("a.chs.ass", "subtitle v1")
        val old = file("a.mkv", "v1")
        export(download(old))
        assertEquals(setOf("Show S01E01.mkv", "Show S01E01.zh-CN.ass"), season.list()!!.toSet())

        val corrected = file("a v2.mkv", "v2 content")
        assertEquals(MediaLibraryExportStatus.ADDED, export(download(corrected)))
        assertEquals(listOf("Show S01E01.mkv"), season.list()!!.toList())
        assertTrue(sameFile(corrected, season.resolve("Show S01E01.mkv")))
        assertEquals("v1", old.readText())

        // 扩展名改变时旧文件在另一个位置
        assertEquals(MediaLibraryExportStatus.ADDED, export(download(file("a v3.mp4", "v3"))))
        assertEquals(listOf("Show S01E01.mp4"), season.list()!!.toList())
        assertEquals(1, records.data.value.files.size)
    }

    @Test
    fun `subtitles keep their language and stay unique`() = runTest {
        file("a.ass", "1")
        file("a.chs.ass", "2")
        file("a.sc.ass", "3")
        file("b.ass", "other episode")
        export(download(file("a.mkv", "v1")))
        assertEquals(
            setOf("Show S01E01.mkv", "Show S01E01.ass", "Show S01E01.zh-CN.ass", "Show S01E01.zh-CN.2.ass"),
            season.list()!!.toSet(),
        )
    }

    @Test
    fun `later seasons join the folder of the first season`() = runTest {
        subjects[2] = subject(2, "Show 第二季", 2025, mainSubjects = listOf(1, 2))
        assertEquals(MediaLibraryExportStatus.ADDED, export(download(file("s2.mkv", "s2"), subjectId = 2)))
        assertTrue(library.resolve("Show (2023)/Season 02/Show S02E01.mkv").exists())
    }

    @Test
    fun `skips what is not one video file`() = runTest {
        assertEquals(MediaLibraryExportStatus.SKIPPED, export(download(file("index.m3u8", "#EXTM3U"))))
        assertEquals(MediaLibraryExportStatus.SKIPPED, export(download(downloads.resolve("missing.mkv"))))
        assertEquals(emptyList(), library.list()!!.toList())
    }

    @Test
    fun `fails without creating a folder when the show is unknown`() = runTest {
        assertEquals(MediaLibraryExportStatus.FAILED, export(download(file("a.mkv", "a"), subjectId = 9)))
        assertEquals(emptyList(), library.list()!!.toList())
    }

    @Test
    fun `names cannot leave the library`() {
        val files = MediaLibraryFiles(library.toPath(), records)
        assertFailsWith<IllegalArgumentException> { files.resolve("..", "a.mkv") }
        assertFailsWith<IllegalArgumentException> { files.resolve("a/b") }
        assertFailsWith<IllegalArgumentException> { files.resolve("/etc", "passwd") }
    }

    @Test
    fun `does not follow a show folder that links outside`() = runTest {
        val outside = temp.resolve("outside").apply { mkdir() }
        try {
            Files.createSymbolicLink(library.resolve("Show (2023)").toPath(), outside.toPath())
        } catch (e: IOException) {
            return@runTest // Windows 默认不允许创建符号链接
        }
        assertEquals(MediaLibraryExportStatus.FAILED, export(download(file("a.mkv", "a"))))
        assertEquals(emptyList(), outside.list()!!.toList())
    }

    @Test
    fun `writes NFO and poster without touching foreign ones`() = runTest {
        settings.value = settings.value.copy(writeNfo = true)
        val show = library.resolve("Show (2023)").apply { mkdir() }
        show.resolve("tvshow.nfo").writeText("mine")
        export(download(file("a.mkv", "a")))
        assertEquals("mine", show.resolve("tvshow.nfo").readText())
        assertTrue("<title>第1话</title>" in season.resolve("Show S01E01.nfo").readText())
        assertContentEquals(jpeg, show.resolve("poster.jpg").readBytes())

        // 应用自己写的文件随条目信息更新
        val info = subjects.getValue(1)
        subjects[1] = info.copy(
            episodes = info.episodes.map { it.copy(episodeInfo = it.episodeInfo.copy(nameCn = "新标题")) },
        )
        export(download(file("a.mkv", "a")))
        assertTrue("<title>新标题</title>" in season.resolve("Show S01E01.nfo").readText())
    }

    private fun TestScope.startLibrary(onRequest: () -> Unit = {}, bus: EpisodeEventBus = EpisodeEventBus()): DesktopMediaLibrary {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return DesktopMediaLibrary(
            settings, bus.events, { caches.toList() }, downloads.toPath(),
            MediaLibraryExporter(
                records, { subjects[it] ?: throw IOException("offline") }, { jpeg }, ioContext = dispatcher,
            ),
            MediaServerClient(
                HttpClient(
                    MockEngine.create {
                        this.dispatcher = dispatcher
                        addHandler {
                            onRequest()
                            respond("", HttpStatusCode.NoContent)
                        }
                    },
                ).asScopedHttpClient(),
            ),
            ioContext = dispatcher,
        ).also {
            backgroundScope.launch { it.run() }
            runCurrent()
        }
    }

    private fun event(cache: MediaCache) = EpisodeEvent.Downloaded(
        subjectId = cache.metadata.subjectId.toInt(), subjectName = "", imageUrl = null,
        episodeId = cache.metadata.episodeId.toInt(), sort = cache.metadata.episodeSort, episodeName = "",
        downloadId = cache.cacheId,
    )

    @Test
    fun `finished downloads are grouped into one scan`() = runTest {
        settings.value = settings.value.copy(
            server = MediaLibraryServer(MediaLibraryServerType.JELLYFIN, "http://server", "key"),
        )
        var scans = 0
        val bus = EpisodeEventBus()
        startLibrary({ scans++ }, bus)
        for (episode in 1..3) {
            val cache = download(file("$episode.mkv", "$episode"), episode)
            caches += cache
            bus.publish(event(cache))
            advanceTimeBy(5.seconds)
        }
        assertEquals(3, season.list()!!.size)
        assertEquals(0, scans)
        advanceTimeBy(60.seconds)
        assertEquals(1, scans)
    }

    @Test
    fun `does nothing when turned off`() = runTest {
        settings.value = settings.value.copy(enabled = false)
        val bus = EpisodeEventBus()
        startLibrary(bus = bus)
        caches += download(file("a.mkv", "a"))
        bus.publish(event(caches.single()))
        advanceTimeBy(1.seconds)
        assertEquals(emptyList(), library.list()!!.toList())
    }

    @Test
    fun `organizes everything and counts the results`() = runTest {
        season.mkdirs()
        season.resolve("Show S01E03.mkv").writeText("mine")
        caches += download(file("1.mkv", "old"), 1, createdAt = 1)
        caches += download(file("1 v2.mkv", "corrected"), 1, createdAt = 2)
        caches += download(file("2.m3u8", "playlist"), 2)
        caches += download(file("3.mkv", "3"), 3)
        caches += download(file("9.mkv", "9"), 1, subjectId = 9)
        caches += download(file("unfinished.mkv", ""), 2, subjectId = 9).apply {
            (this as TestMediaCache).state.value = MediaCacheState.IN_PROGRESS
        }
        val service = startLibrary()
        assertEquals(MediaLibraryOrganizeState.Idle, service.organizeState.value)
        service.organizeAll()
        assertTrue(service.organizeState.value is MediaLibraryOrganizeState.Running)
        advanceTimeBy(1.seconds)
        assertEquals(
            MediaLibraryOrganizeState.Finished(MediaLibraryOrganizeResult(added = 1, conflicts = 1, failed = 1, skipped = 1)),
            service.organizeState.value,
        )
        assertEquals("corrected", season.resolve("Show S01E01.mkv").readText())

        service.organizeAll()
        advanceTimeBy(1.seconds)
        assertEquals(
            MediaLibraryOrganizeState.Finished(MediaLibraryOrganizeResult(alreadyThere = 1, conflicts = 1, failed = 1, skipped = 1)),
            service.organizeState.value,
        )
    }

    @Test
    fun `rejects unusable directories`() = runTest {
        val service = startLibrary()
        assertNull(service.checkDirectory(library.path))
        assertEquals(MediaLibraryDirectoryProblem.INVALID, service.checkDirectory("relative/path"))
        assertEquals(MediaLibraryDirectoryProblem.NOT_FOUND, service.checkDirectory(temp.resolve("none").path))
        assertEquals(MediaLibraryDirectoryProblem.INSIDE_DOWNLOADS, service.checkDirectory(downloads.path))
        val inside = downloads.resolve("library").apply { mkdir() }
        assertEquals(MediaLibraryDirectoryProblem.INSIDE_DOWNLOADS, service.checkDirectory(inside.path))

        settings.value = settings.value.copy(directory = temp.resolve("unplugged").path)
        service.organizeAll()
        advanceTimeBy(1.seconds)
        assertEquals(
            MediaLibraryOrganizeState.DirectoryUnavailable(MediaLibraryDirectoryProblem.NOT_FOUND),
            service.organizeState.value,
        )
        assertFalse(temp.resolve("unplugged").exists())
    }
}
