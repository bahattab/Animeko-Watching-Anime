/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */


package me.him188.ani.app.domain.autodownload

import me.him188.ani.app.data.models.episode.EpisodeCollectionInfo
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.domain.media.download.requestTestEpisode
import me.him188.ani.datasources.api.DefaultMedia
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.PackedDate
import me.him188.ani.datasources.api.source.MediaSourceKind
import me.him188.ani.datasources.api.topic.EpisodeRange
import me.him188.ani.datasources.api.topic.UnifiedCollectionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoDownloadDecisionsTest {
    private val today = PackedDate(2026, 7, 10)

    // 2026-07-08T17:00:00Z, 在 UTC+8 是 7 月 9 日
    private val subscription = AutoDownloadSubscription(1, "Subject", subscribedAt = 1783530000000)

    private fun episode(
        id: Int,
        airDate: PackedDate,
        type: EpisodeType = EpisodeType.MainStory,
        collectionType: UnifiedCollectionType = UnifiedCollectionType.NOT_COLLECTED,
    ) = EpisodeCollectionInfo(requestTestEpisode(id).copy(airDate = airDate, type = type), collectionType)

    private fun AutoDownloadSubscription.wantedIds(
        vararg episodes: EpisodeCollectionInfo,
        downloaded: Set<Int> = emptySet(),
    ) = wantedEpisodes(episodes.toList(), downloaded, today).map { it.episodeId }

    @Test
    fun `wants only episodes aired between the subscription date and today`() {
        val episodes = arrayOf(
            episode(1, PackedDate(2026, 7, 8)),
            episode(2, PackedDate(2026, 7, 9)),
            episode(3, today),
            episode(4, PackedDate(2026, 7, 11)),
            episode(5, PackedDate.Invalid),
        )
        assertEquals(listOf(2, 3), subscription.wantedIds(*episodes))
        assertEquals(listOf(1, 2, 3, 5), subscription.copy(downloadAired = true).wantedIds(*episodes))
    }

    @Test
    fun `skips watched downloaded already added and special episodes`() {
        val all = subscription.copy(downloadAired = true, addedEpisodeIds = listOf(4))
        assertEquals(
            listOf(6),
            all.wantedIds(
                episode(1, today, collectionType = UnifiedCollectionType.DONE),
                episode(2, today, collectionType = UnifiedCollectionType.DROPPED),
                episode(3, today),
                episode(4, today),
                episode(5, today, type = EpisodeType.SP),
                episode(6, today),
                downloaded = setOf(3),
            ),
        )
    }

    @Test
    fun `parses revision from title`() {
        fun revision(title: String) = autoDownloadTestMedia(1, title = title).revision()
        assertEquals(2, revision("[Group] Show - 01v2 [1080p][HEVC]"))
        assertEquals(3, revision("[Group][Show][01][V3][1080p]"))
        assertEquals(2, revision("[Group] Show [Movie v2][WebRip]"))
        assertEquals(2, revision("show.name.s01e04v2.720p.web"))
        assertEquals(1, revision("[Group] Show - 01 [1080p][HEVC]"))
        assertEquals(1, revision("[Group] Show - 01 [1080p][AV1][v1]"))
        assertEquals(1, revision("[Group] Show Vol.2 - 01 [HEVC 10bit][DV5]"))
        assertEquals(1, revision("[Group] Show - 01 [v264][v2beta]"))
    }

    @Test
    fun `revision must come from the same release line`() {
        val old = autoDownloadTestMedia(1, title = "[G] Show - 01 [1080p]")
        val new = autoDownloadTestMedia(1, title = "[G] Show - 01v2 [1080p]")
        assertTrue(new.isRevisionOf(old))
        assertFalse(old.isRevisionOf(new))
        assertFalse(new.isRevisionOf(new))
        assertFalse(new.with(alliance = "Other").isRevisionOf(old))
        assertFalse(new.with(alliance = "").isRevisionOf(old.with(alliance = "")))
        assertFalse(new.with(resolution = "720P").isRevisionOf(old))
        assertFalse(new.with(languages = listOf("CHT")).isRevisionOf(old))
        assertFalse(new.copy(kind = MediaSourceKind.WEB).isRevisionOf(old))
        assertFalse(new.copy(episodeRange = EpisodeRange.single(EpisodeSort(2))).isRevisionOf(old))
        val pack = EpisodeRange.range(EpisodeSort(1), EpisodeSort(12))
        assertFalse(new.copy(episodeRange = pack).isRevisionOf(old.copy(episodeRange = pack)))
    }

    private fun DefaultMedia.with(
        alliance: String = properties.alliance,
        resolution: String = properties.resolution,
        languages: List<String> = properties.subtitleLanguageIds,
    ) = copy(
        properties = properties.copy(alliance = alliance, resolution = resolution, subtitleLanguageIds = languages),
    )
}
