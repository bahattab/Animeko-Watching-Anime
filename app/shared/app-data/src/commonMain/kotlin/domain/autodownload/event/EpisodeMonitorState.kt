/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.event

import androidx.datastore.core.DataStore
import kotlinx.serialization.Serializable

/**
 * [EpisodeEventMonitor] 已经处理过的下载与剧集, 保证每个事件跨重启只发布一次. 不参与设置备份.
 */
@Serializable
data class EpisodeMonitorState(
    /**
     * 第一次运行的时间, epoch millis. `0` 表示从未运行.
     */
    val startedAt: Long = 0,
    /**
     * 见过其未完成状态的下载 id.
     */
    val unfinishedDownloads: Set<String> = emptySet(),
    /**
     * 已完成的下载 id 到记录它完成的时间.
     */
    val finishedDownloads: Map<String, Long> = emptyMap(),
    /**
     * 条目 id 到已经播出的正片 id. 没有记录的条目在第一次检查时只记录.
     */
    val airedEpisodes: Map<Int, Set<Int>> = emptyMap(),
) {
    companion object {
        val Initial = EpisodeMonitorState()
    }
}

class EpisodeMonitorStore(val dataStore: DataStore<EpisodeMonitorState>)
