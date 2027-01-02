/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload

import kotlinx.coroutines.flow.Flow
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.domain.foundation.LoadError

/**
 * 管理自动下载订阅, 并按订阅检查和下载新剧集.
 */
interface AutoDownloadService {
    /**
     * 按订阅时间倒序.
     */
    val subscriptions: Flow<List<AutoDownloadSubscriptionState>>

    fun subscription(subjectId: Int): Flow<AutoDownloadSubscriptionState?>

    /**
     * 添加订阅, 或替换同一条目的订阅, 然后立即开始检查该条目 (不等待检查完成).
     */
    suspend fun subscribe(subscription: AutoDownloadSubscription)

    /**
     * 只取消订阅, 已有的下载保留.
     */
    suspend fun unsubscribe(subjectId: Int)

    /**
     * 立即检查并等待完成. 单个条目失败只反映在它的 [AutoDownloadSubscriptionState.status] 中, 不抛出.
     * @param subjectId 为 `null` 时检查所有启用的订阅
     */
    suspend fun checkNow(subjectId: Int? = null)
}

data class AutoDownloadSubscriptionState(
    val subscription: AutoDownloadSubscription,
    val status: AutoDownloadStatus,
    /**
     * 上次检查完成的时间, epoch millis. 本次启动以来没有检查过时为 `null`.
     */
    val lastCheckedAt: Long?,
)

sealed interface AutoDownloadStatus {
    /**
     * 没有需要下载的剧集.
     */
    data object UpToDate : AutoDownloadStatus

    data object Checking : AutoDownloadStatus

    /**
     * 上次检查添加了 [episodeCount] 集下载.
     */
    data class Added(val episodeCount: Int) : AutoDownloadStatus

    /**
     * 有 [episodeCount] 集已经播出, 但没有找到符合偏好的资源; 下次检查时重试.
     */
    data class WaitingForRelease(val episodeCount: Int) : AutoDownloadStatus

    /**
     * 当前是计费网络且用户没有允许使用.
     */
    data object WaitingForUnmeteredNetwork : AutoDownloadStatus

    data class Failed(val error: LoadError) : AutoDownloadStatus
}
