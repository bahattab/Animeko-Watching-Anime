/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.remote

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.domain.autodownload.EpisodeAutomation
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.autodownload.EpisodeEventBus

/**
 * 把每个 [EpisodeEvent] 发送到所有启用的远程渠道.
 *
 * 各渠道互不等待; 同一渠道按事件顺序逐条发送, 避免一次完成很多下载时触发服务的频率限制.
 */
internal class RemoteNotificationAutomation(
    private val settings: Flow<EpisodeNotificationSettings>,
    private val eventBus: EpisodeEventBus,
    private val sender: RemoteNotificationSender,
    private val createMessage: suspend (EpisodeEvent) -> RemoteNotificationMessage = { RemoteNotificationMessage.of(it) },
) : EpisodeAutomation {
    override suspend fun run(): Unit = coroutineScope {
        val queues = mutableMapOf<String, Mutex>()
        eventBus.events.collect { event ->
            val channels = settings.first().remoteChannels.filter { it.enabled }
            if (channels.isEmpty()) return@collect
            val message = createMessage(event)
            for (channel in channels) {
                val queue = queues.getOrPut(channel.id) { Mutex() }
                launch(start = CoroutineStart.UNDISPATCHED) {
                    queue.withLock { sender.send(channel, message) }
                }
            }
        }
    }
}
