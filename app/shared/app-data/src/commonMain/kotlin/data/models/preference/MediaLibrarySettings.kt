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
 * 把下载完成的剧集整理成 Jellyfin、Emby、Plex 和 Kodi 能直接识别的媒体库.
 */
@Serializable
data class MediaLibrarySettings(
    val enabled: Boolean = false,
    /**
     * 媒体库根目录的绝对路径, 空字符串表示尚未选择.
     */
    val directory: String = "",
    val writeNfo: Boolean = true,
    val server: MediaLibraryServer? = null,
) {
    companion object {
        val Default = MediaLibrarySettings()
    }
}

@Serializable
enum class MediaLibraryServerType { JELLYFIN, EMBY, PLEX }

/**
 * 整理完成后要求刷新媒体库的服务器.
 */
@Serializable
data class MediaLibraryServer(
    val type: MediaLibraryServerType,
    val url: String,
    @Serializable(with = ObscuredStringSerializer::class)
    val apiKey: String,
) {
    override fun toString(): String = "MediaLibraryServer(type=$type, url=$url, apiKey=***)"
}
