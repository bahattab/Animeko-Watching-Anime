/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.event

import kotlinx.coroutines.test.runTest
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.episode.EpisodeLinkDestination
import me.him188.ani.datasources.api.EpisodeSort
import kotlin.test.Test
import kotlin.test.assertEquals

class EpisodeNotificationTextTest {
    private fun aired(subjectId: Int, episodeId: Int) =
        EpisodeEvent.Aired(subjectId, "Subject $subjectId", null, episodeId, EpisodeSort(episodeId), "Name")

    private suspend fun render(vararg events: EpisodeEvent) =
        groupEpisodeEvents(events.toList()).single().toNotification()

    @Test
    fun `single event opens the episode`() = runTest {
        val notification = render(aired(1, 2))
        assertEquals("Subject 1", notification.title)
        assertEquals(EpisodeLinkDestination(1, 2), notification.destination)
    }

    @Test
    fun `several episodes of one subject open the subject`() = runTest {
        val notification = render(aired(1, 3), aired(1, 2))
        assertEquals("Subject 1", notification.title)
        assertEquals(EpisodeLinkDestination(1), notification.destination)
        assertEquals(true, notification.text.endsWith("02, 03"), notification.text)
    }

    @Test
    fun `several subjects are listed in one notification`() = runTest {
        val notification = render(aired(1, 2), aired(2, 5))
        assertEquals(listOf("Subject 1 · 02", "Subject 2 · 05"), notification.lines)
        assertEquals(null, notification.destination)
    }
}
