/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.android.episode

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.getSystemService
import me.him188.ani.R
import me.him188.ani.android.activity.MainActivity
import me.him188.ani.app.domain.autodownload.event.EpisodeNotification
import me.him188.ani.app.domain.autodownload.event.EpisodeNotificationPresenter
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.episode_notification_channel
import org.jetbrains.compose.resources.getString

class AndroidEpisodeNotificationPresenter(private val context: Context) : EpisodeNotificationPresenter {
    private val manager = context.getSystemService<NotificationManager>()!!

    override suspend fun show(notification: EpisodeNotification) {
        if (!manager.areNotificationsEnabled()) return
        // 渠道已存在时只更新名称, 用户对渠道的设置保持不变
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(Lang.episode_notification_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        manager.notify(
            notification.key, NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(notification.title)
                .setContentText(notification.text)
                .setStyle(
                    if (notification.lines.isEmpty()) {
                        Notification.BigTextStyle().bigText(notification.text)
                    } else {
                        Notification.InboxStyle().also { style -> notification.lines.forEach { style.addLine(it) } }
                    },
                )
                .setContentIntent(createContentIntent(notification))
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun createContentIntent(notification: EpisodeNotification): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
        notification.destination?.let { destination ->
            val episodeId = destination.episodeId
            intent.action = Intent.ACTION_VIEW
            intent.data = Uri.parse(
                if (episodeId == null) "ani://subjects/${destination.subjectId}" else "ani://episodes/$episodeId",
            )
            intent.putExtra(MainActivity.EXTRA_SUBJECT_ID, destination.subjectId)
        }
        return PendingIntent.getActivity(
            context,
            notification.key.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val CHANNEL_ID = "me.him188.ani.episodes"

        /** 与 BT 和 PikPak 服务的通知 id 不同. 同类通知以 [EpisodeNotification.key] 区分. */
        const val NOTIFICATION_ID = 116
    }
}
