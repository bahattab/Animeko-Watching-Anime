/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.data.models.preference

import kotlinx.serialization.Serializable

/**
 * 剧集事件的提醒设置: 本机系统通知, 以及转发到用户自己的聊天或推送服务.
 */
@Serializable
data class EpisodeNotificationSettings(
    val newEpisodes: Boolean = true,
    val downloadCompleted: Boolean = true,
    val remoteChannels: List<RemoteNotificationChannel> = emptyList(),
) {
    companion object {
        val Default = EpisodeNotificationSettings()
    }
}

@Serializable
enum class RemoteNotificationChannelType {
    TELEGRAM, DISCORD, NTFY, GOTIFY, PUSHOVER, BARK, WEBHOOK,
}

/**
 * 各 [type] 使用的字段不同, 见发送实现.
 */
@Serializable
data class RemoteNotificationChannel(
    val id: String,
    val type: RemoteNotificationChannelType,
    val enabled: Boolean = true,
    /**
     * 服务器地址. Discord 和 Webhook 的地址本身就是凭据, 所以与 [token] 一样保存.
     */
    @Serializable(with = ObscuredStringSerializer::class)
    val url: String = "",
    @Serializable(with = ObscuredStringSerializer::class)
    val token: String = "",
    /**
     * Telegram 的 chat id, ntfy 的 topic, Pushover 的 user key. 知道 topic 或 user key 的人可以读取或发送消息, 所以也不明文保存.
     */
    @Serializable(with = ObscuredStringSerializer::class)
    val target: String = "",
) {
    override fun toString(): String = "RemoteNotificationChannel(id=$id, type=$type, enabled=$enabled)"
}
