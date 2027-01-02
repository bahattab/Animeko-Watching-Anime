/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.subject.SplitSeason
import me.him188.ani.app.data.models.subject.SubjectCollectionInfo
import me.him188.ani.app.data.models.subject.createTestSubjectCollection
import me.him188.ani.app.data.persistent.database.dao.SubjectRelations
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.topic.UnifiedCollectionType
import me.him188.ani.utils.platform.annotations.TestOnly
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(TestOnly::class)
class MediaLibraryNamingTest {
    private fun subject(
        nameCn: String,
        name: String = "",
        splitSeason: SplitSeason? = null,
    ): SubjectCollectionInfo = createTestSubjectCollection(1, emptyList(), UnifiedCollectionType.DOING).let {
        it.copy(
            subjectInfo = it.subjectInfo.copy(nameCn = nameCn, name = name),
            relations = SubjectRelations.Empty.copy(splitSeason = splitSeason),
        )
    }

    private fun episode(type: EpisodeType, sort: String, ep: String? = null) = EpisodeInfo(
        episodeId = 1, type = type, sort = EpisodeSort(sort), ep = ep?.let { EpisodeSort(it) },
    )

    private val splitSeason = SplitSeason(
        parts = listOf(
            SplitSeason.Part(1, listOf("Show 第二季"), emptyList(), firstSort = 13, episodeCount = 12),
            SplitSeason.Part(2, listOf("Show 第二季 后篇"), listOf("后篇"), firstSort = 25, episodeCount = 12),
        ),
        selfIndex = 1,
        baseNames = listOf("Show 第二季"),
    )

    @Test
    fun `season comes from the title`() {
        val expected = mapOf(
            "无职转生" to ("无职转生" to 1),
            "无职转生 第二季" to ("无职转生" to 2),
            "我推的孩子 第3期" to ("我推的孩子" to 3),
            "Show Season 2" to ("Show" to 2),
            "Show 2nd Season" to ("Show" to 2),
            "Show S4" to ("Show" to 4),
            "Show II" to ("Show" to 2),
            "Show Ⅲ" to ("Show" to 3),
            "Show 第四季 夺还篇" to ("Show" to 4),
            // 罗马数字和季度词是名字的一部分
            "機動戦士Vガンダム" to ("機動戦士Vガンダム" to 1),
            "X" to ("X" to 1),
            "Mix" to ("Mix" to 1),
            "Mob Psycho 100" to ("Mob Psycho 100" to 1),
        )
        for ((name, show) in expected) {
            val actual = mediaLibraryShow(subject(name, name))
            assertEquals(show, actual.title to actual.season, name)
        }
    }

    @Test
    fun `season falls back to the original title`() {
        val show = mediaLibraryShow(subject("作品 新篇", "作品 2nd Season"))
        assertEquals(MediaLibraryShow("作品 新篇", "作品", 2), show)
    }

    @Test
    fun `parts of one season share the show and continue the numbering`() {
        val show = mediaLibraryShow(subject("Show 第二季 后篇", splitSeason = splitSeason))
        assertEquals("Show" to 2, show.title to show.season)
        assertEquals(
            MediaLibraryEpisodeNumber(2, 13),
            mediaLibraryEpisodeNumber(episode(EpisodeType.MainStory, "25", "1"), 2, splitSeason),
        )
    }

    @Test
    fun `episode numbers`() {
        fun number(type: EpisodeType, sort: String, ep: String? = null, season: Int = 1) =
            mediaLibraryEpisodeNumber(episode(type, sort, ep), season, null)?.let { it.season to it.episode }

        assertEquals(1 to 5, number(EpisodeType.MainStory, "5", "5"))
        assertEquals(2 to 1, number(EpisodeType.MainStory, "13", "1", season = 2))
        assertEquals(1 to 7, number(EpisodeType.MainStory, "7"))
        assertEquals(1 to 0, number(EpisodeType.MainStory, "0", "0"))
        assertEquals(0 to 1125, number(EpisodeType.MainStory, "12.5", "12.5"))
        assertEquals(0 to 1, number(EpisodeType.SP, "SP1"))
        assertEquals(0 to 201, number(EpisodeType.SP, "SP1", season = 2))
        assertEquals(0 to 2, number(EpisodeType.OVA, "OVA2"))
        assertNull(number(EpisodeType.PV, "PV1"))
        assertNull(number(EpisodeType.SP, "SP"))
    }

    @Test
    fun `builds the folder structure`() {
        val path = mediaLibraryEpisodePath("Show: A/B", 2023, MediaLibraryEpisodeNumber(1, 5))
        assertEquals(MediaLibraryEpisodePath("Show A B (2023)", "Season 01", "Show A B S01E05"), path)
        assertEquals("Show", mediaLibraryEpisodePath("Show", null, MediaLibraryEpisodeNumber(0, 1)).showFolder)
        assertEquals(
            "/media/Show (2023)/Season 01/Show S01E05.mkv",
            mediaLibraryExamplePath("/media/", "Show", 2023),
        )
        assertEquals(
            "D:\\Anime\\Show (2023)\\Season 01\\Show S01E05.mkv",
            mediaLibraryExamplePath("D:\\Anime", "Show", 2023),
        )
    }

    @Test
    fun `file names are valid on every system`() {
        assertEquals("a b", sanitizeFileName("a\\/:*?\"<>|\u0000\nb"))
        assertEquals("etc passwd", sanitizeFileName("../../etc/passwd").replace(" .. ", " ").trim())
        assertEquals("Unknown", sanitizeFileName(".."))
        assertEquals("Unknown", sanitizeFileName(" ... "))
        assertEquals("Name", sanitizeFileName("Name. . "))
        assertEquals("CON_", sanitizeFileName("CON"))
        assertEquals("nul_.txt", sanitizeFileName("nul.txt"))
        assertEquals("COM1_", sanitizeFileName("COM1"))
        assertEquals("Console", sanitizeFileName("Console"))
        assertEquals("abc", sanitizeFileName("a\u202Ebc"))
        for (long in listOf("长".repeat(200), "😀".repeat(200), "x".repeat(500))) {
            val name = sanitizeFileName(long)
            assertTrue(name.encodeToByteArray().size in 115..120)
            assertTrue(long.startsWith(name))
            assertTrue(!name.last().isHighSurrogate())
        }
    }

    @Test
    fun `subtitle suffix`() {
        fun suffix(name: String) = subtitleSuffix(name, "[Group] Show - 01 [1080p]")
        assertEquals(".ass", suffix("[Group] Show - 01 [1080p].ass"))
        assertEquals(".zh-CN.ass", suffix("[Group] Show - 01 [1080p].chs.ass"))
        assertEquals(".zh-TW.srt", suffix("[Group] Show - 01 [1080p].TC.SRT"))
        assertEquals(".zh-CN.ass", suffix("[Group] Show - 01 [1080p][zh-Hans].ass"))
        assertEquals(".ja.ass", suffix("[Group] Show - 01 [1080p].jpn.ass"))
        assertEquals(".ar.ass", suffix("[Group] Show - 01 [1080p].Ara.ass"))
        assertEquals(".signs.ass", suffix("[Group] Show - 01 [1080p].Signs.ass"))
        assertNull(suffix("[Group] Show - 01 [1080p].mka"))
        assertNull(suffix("[Group] Show - 02 [1080p].ass"))
        assertNull(subtitleSuffix("Show 01.5.ass", "Show 01"))
        assertNull(subtitleSuffix("Show 10.ass", "Show 1"))
    }
}
