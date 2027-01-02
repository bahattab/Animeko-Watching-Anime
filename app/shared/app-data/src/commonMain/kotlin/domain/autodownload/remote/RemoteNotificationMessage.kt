/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.remote

import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.remote_notification_message_aired
import me.him188.ani.app.ui.lang.remote_notification_message_downloaded
import me.him188.ani.app.ui.lang.remote_notification_message_test
import org.jetbrains.compose.resources.getString

/**
 * 发送到远程渠道的一条消息, 文字已经翻译为界面语言.
 * @param event 测试消息没有对应的事件, 为 `null`
 */
data class RemoteNotificationMessage(
    val title: String,
    val body: String,
    val event: EpisodeEvent? = null,
) {
    val imageUrl: String? get() = event?.imageUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

    companion object {
        suspend fun test() = RemoteNotificationMessage(
            title = "Animeko",
            body = getString(Lang.remote_notification_message_test),
        )

        suspend fun of(event: EpisodeEvent): RemoteNotificationMessage {
            val text = getString(
                when (event) {
                    is EpisodeEvent.Aired -> Lang.remote_notification_message_aired
                    is EpisodeEvent.Downloaded -> Lang.remote_notification_message_downloaded
                },
                event.sort.toString(),
            )
            return RemoteNotificationMessage(
                title = event.subjectName,
                body = listOf(text, event.episodeName).filter { it.isNotBlank() }.joinToString("\n"),
                event = event,
            )
        }
    }
}
