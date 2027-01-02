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
 * 应用自己检查并下载新剧集的设置. 不需要外部服务器, 与 [AutoBangumiConfig] 无关.
 */
@Serializable
data class AutoDownloadSettings(
    val subscriptions: List<AutoDownloadSubscription> = emptyList(),
    val checkIntervalHours: Int = 3,
    val allowMeteredNetwork: Boolean = false,
    /**
     * 标题包含任意一项 (不区分大小写) 的资源不会被自动下载.
     */
    val excludedKeywords: List<String> = emptyList(),
    /**
     * 同一字幕组发布修正版 (v2, v3...) 时, 下载修正版并删除旧版.
     */
    val replaceWithRevision: Boolean = true,
) {
    companion object {
        val Default = AutoDownloadSettings()
    }
}

/**
 * 一个条目的自动下载订阅. 为 `null` 的偏好表示沿用该条目和全局的资源偏好.
 */
@Serializable
data class AutoDownloadSubscription(
    val subjectId: Int,
    val subjectName: String,
    val enabled: Boolean = true,
    /**
     * 是否补全订阅之前已经播出、尚未看过也没有下载的剧集.
     */
    val downloadAired: Boolean = false,
    /**
     * 订阅时间, epoch millis.
     */
    val subscribedAt: Long = 0,
    val alliance: String? = null,
    val resolution: String? = null,
    val subtitleLanguageId: String? = null,
    /**
     * 已经为该订阅自动添加过下载的剧集. 用户删除这些下载后不会重新添加.
     */
    val addedEpisodeIds: List<Int> = emptyList(),
    /**
     * 自动添加过的修正版的资源 ID. 只有这些修正版下载完成后才会删除旧版.
     */
    val revisionMediaIds: List<String> = emptyList(),
)
