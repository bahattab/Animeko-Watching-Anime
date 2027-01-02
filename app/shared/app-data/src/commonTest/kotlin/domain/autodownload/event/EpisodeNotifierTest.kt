/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.event

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.autodownload.EpisodeEventBus
import me.him188.ani.datasources.api.EpisodeSort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class EpisodeNotifierTest {
    private val settings = MutableStateFlow(EpisodeNotificationSettings())
    private val bus = EpisodeEventBus()
    private val shown = mutableListOf<EpisodeNotification>()
    private val presenter = object : EpisodeNotificationPresenter {
        override suspend fun show(notification: EpisodeNotification) {
            shown += notification
            if (notification.text == "aired 99") error("presenter failure")
        }
    }

    private val notifier = EpisodeNotifier(
        settings, bus, presenter,
        createNotification = { group ->
            EpisodeNotification(
                key = "", title = "",
                text = (if (group.isDownload) "downloaded " else "aired ") +
                        group.events.joinToString(",") { it.episodeId.toString() },
                lines = emptyList(), destination = null,
            )
        },
        batchWindow = 3.seconds,
    )

    private fun aired(id: Int) = EpisodeEvent.Aired(1, "Subject", null, id, EpisodeSort(id), "")
    private fun downloaded(id: Int) = EpisodeEvent.Downloaded(1, "Subject", null, id, EpisodeSort(id), "", "$id")

    @Test
    fun `events close together are grouped by kind`() = runTest {
        backgroundScope.launch { notifier.run() }
        runCurrent()
        listOf(aired(1), downloaded(2), aired(3)).forEach { bus.publish(it) }
        advanceTimeBy(4.seconds)
        bus.publish(aired(4))
        advanceTimeBy(4.seconds)
        assertEquals(listOf("aired 1,3", "downloaded 2", "aired 4"), shown.map { it.text })
    }

    @Test
    fun `disabled kinds are not shown`() = runTest {
        settings.value = EpisodeNotificationSettings(newEpisodes = false)
        backgroundScope.launch { notifier.run() }
        runCurrent()
        bus.publish(aired(1))
        bus.publish(downloaded(2))
        advanceTimeBy(4.seconds)
        assertEquals(listOf("downloaded 2"), shown.map { it.text })
    }

    @Test
    fun `presenter failure does not stop later notifications`() = runTest {
        backgroundScope.launch { notifier.run() }
        runCurrent()
        bus.publish(aired(99))
        advanceTimeBy(4.seconds)
        bus.publish(aired(1))
        advanceTimeBy(4.seconds)
        assertEquals(listOf("aired 99", "aired 1"), shown.map { it.text })
    }
}
