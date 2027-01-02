/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.desktop

import me.him188.ani.app.domain.autodownload.event.EpisodeNotification
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopEpisodeNotificationCommandTest {
    private val notification = EpisodeNotification("key", "-title\" & x", "a < b & c", emptyList(), null)

    @Test
    fun `notify-send escapes markup in the body only`() {
        assertEquals(
            listOf(
                "notify-send", "--app-name=Animeko", "--action=default=Open", "--",
                "-title\" & x", "a &lt; b &amp; c",
            ),
            notifySendCommand(notification, openLabel = "Open"),
        )
        assertEquals(false, notifySendCommand(notification, openLabel = null).any { it.startsWith("--action") })
    }

    @Test
    fun `osascript receives texts as arguments`() {
        val command = osascriptCommand(notification)
        assertEquals(listOf("-title\" & x", "a < b & c"), command.takeLast(2))
        assertEquals(1, command.count { it.contains("title\"") })
    }
}
