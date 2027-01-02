/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import me.him188.ani.datasources.api.EpisodeSort

/**
 * 用户关心的剧集事件. 由 [EpisodeEventBus] 分发给系统通知、外部通知渠道和媒体库整理.
 */
sealed interface EpisodeEvent {
    val subjectId: Int
    val subjectName: String
    val imageUrl: String?
    val episodeId: Int
    val sort: EpisodeSort
    val episodeName: String

    /**
     * 用户在追的条目播出了新的一集.
     */
    data class Aired(
        override val subjectId: Int,
        override val subjectName: String,
        override val imageUrl: String?,
        override val episodeId: Int,
        override val sort: EpisodeSort,
        override val episodeName: String,
    ) : EpisodeEvent

    /**
     * 一集下载完成, 可以离线观看.
     * @param downloadId 对应 `MediaDownload.id`
     */
    data class Downloaded(
        override val subjectId: Int,
        override val subjectName: String,
        override val imageUrl: String?,
        override val episodeId: Int,
        override val sort: EpisodeSort,
        override val episodeName: String,
        val downloadId: String,
    ) : EpisodeEvent
}

/**
 * 每个事件只发布一次. 没有收集者时事件丢失.
 */
class EpisodeEventBus {
    private val mutableEvents = MutableSharedFlow<EpisodeEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<EpisodeEvent> = mutableEvents.asSharedFlow()

    fun publish(event: EpisodeEvent) {
        mutableEvents.tryEmit(event)
    }
}
