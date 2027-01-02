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
import me.him188.ani.app.data.models.subject.RatingInfo
import me.him188.ani.app.data.models.subject.SubjectInfo
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.PackedDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MediaLibraryNfoTest {
    private val show = MediaLibraryShow("A & B", "<Original>", 1)
    private val subject = SubjectInfo.Empty.copy(
        subjectId = 42,
        summary = "Line 1\u0008\nTom's \"quote\" ]]>",
        airDate = PackedDate(2023, 4, 7),
        ratingInfo = RatingInfo.Empty.copy(score = "7.9", total = 1234),
    )

    @Test
    fun `tv show`() {
        assertEquals(
            """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <tvshow>
              <title>A &amp; B</title>
              <originaltitle>&lt;Original&gt;</originaltitle>
              <plot>Line 1
            Tom&apos;s &quot;quote&quot; ]]&gt;</plot>
              <premiered>2023-04-07</premiered>
              <rating>7.9</rating>
              <ratings><rating name="bangumi" max="10" default="true"><value>7.9</value><votes>1234</votes></rating></ratings>
              <uniqueid type="bangumi" default="true">42</uniqueid>
            </tvshow>

            """.trimIndent(),
            tvShowNfo(show, subject),
        )
    }

    @Test
    fun `later seasons do not claim the premiere date`() {
        assertFalse("premiered" in tvShowNfo(show.copy(season = 2), subject))
    }

    @Test
    fun `episode omits unknown values`() {
        val episode = EpisodeInfo(7, EpisodeType.MainStory, name = "原題", nameCn = "标题", sort = EpisodeSort(5))
        assertEquals(
            """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <episodedetails>
              <title>标题</title>
              <originaltitle>原題</originaltitle>
              <showtitle>A &amp; B</showtitle>
              <season>1</season>
              <episode>5</episode>
              <uniqueid type="bangumi" default="true">7</uniqueid>
            </episodedetails>

            """.trimIndent(),
            episodeNfo(show, MediaLibraryEpisodeNumber(1, 5), episode),
        )
    }

    @Test
    fun `drops characters that XML cannot hold`() {
        assertEquals("a😀b", "a\uD83Db\u0000".replace("\uD83Db", "😀b\uDE00").escapeXml())
        assertEquals("ab", "a\uD83Db\uFFFF".escapeXml())
    }
}
