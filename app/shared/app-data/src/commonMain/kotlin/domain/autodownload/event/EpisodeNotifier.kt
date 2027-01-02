/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.event

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.domain.autodownload.EpisodeAutomation
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.autodownload.EpisodeEventBus
import me.him188.ani.app.domain.episode.EpisodeLinkDestination
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.episode_notification_aired
import me.him188.ani.app.ui.lang.episode_notification_aired_many
import me.him188.ani.app.ui.lang.episode_notification_aired_title
import me.him188.ani.app.ui.lang.episode_notification_downloaded
import me.him188.ani.app.ui.lang.episode_notification_downloaded_many
import me.him188.ani.app.ui.lang.episode_notification_downloaded_title
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * @property key 相同 [key] 的通知替换之前的, 而不是再增加一条
 * @property lines 涉及多个条目时, 每个条目一行; 否则为空
 * @property destination 点击后打开的页面, `null` 表示只打开应用
 */
data class EpisodeNotification(
    val key: String,
    val title: String,
    val text: String,
    val lines: List<String>,
    val destination: EpisodeLinkDestination?,
)

/**
 * 在本机显示系统通知. 由平台模块注册, 没有注册时不显示通知, 设置中也没有相关选项.
 */
interface EpisodeNotificationPresenter {
    /**
     * 没有通知权限或系统不支持时什么也不做.
     */
    suspend fun show(notification: EpisodeNotification)
}

/**
 * 把 [EpisodeEvent] 显示为系统通知. [batchWindow] 内的同类事件合并为一条.
 */
internal class EpisodeNotifier(
    private val settings: Flow<EpisodeNotificationSettings>,
    private val eventBus: EpisodeEventBus,
    private val presenter: EpisodeNotificationPresenter?,
    private val createNotification: suspend (EpisodeEventGroup) -> EpisodeNotification = { it.toNotification() },
    private val batchWindow: Duration = 3.seconds,
) : EpisodeAutomation {
    private val logger = logger<EpisodeNotifier>()

    override suspend fun run(): Unit = coroutineScope {
        val presenter = presenter ?: return@coroutineScope
        val events = Channel<EpisodeEvent>(Channel.UNLIMITED)
        launch { eventBus.events.collect { events.send(it) } }
        while (true) {
            val batch = mutableListOf(events.receive())
            delay(batchWindow)
            while (true) {
                batch += events.tryReceive().getOrNull() ?: break
            }
            val settings = settings.first()
            val groups = groupEpisodeEvents(
                batch.filter {
                    when (it) {
                        is EpisodeEvent.Aired -> settings.newEpisodes
                        is EpisodeEvent.Downloaded -> settings.downloadCompleted
                    }
                },
            )
            for (group in groups) {
                try {
                    presenter.show(createNotification(group))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.warn(e) { "Failed to show episode notification" }
                }
            }
        }
    }
}

/**
 * 合并为一条通知的同类事件.
 */
internal class EpisodeEventGroup(
    val isDownload: Boolean,
    val events: List<EpisodeEvent>,
)

internal fun groupEpisodeEvents(events: List<EpisodeEvent>): List<EpisodeEventGroup> =
    events.groupBy { it is EpisodeEvent.Downloaded }.map { (isDownload, list) -> EpisodeEventGroup(isDownload, list) }

internal suspend fun EpisodeEventGroup.toNotification(): EpisodeNotification {
    val kind = if (isDownload) "downloaded" else "aired"
    val single = events.singleOrNull()
    val bySubject = events.groupBy { it.subjectId }.values
    val first = events.first()
    return when {
        single != null -> EpisodeNotification(
            key = "$kind-${single.subjectId}",
            title = single.subjectName,
            text = listOf(
                getString(
                    if (isDownload) Lang.episode_notification_downloaded else Lang.episode_notification_aired,
                    single.sort.toString(),
                ),
                single.episodeName,
            ).filter { it.isNotBlank() }.joinToString("\n"),
            lines = emptyList(),
            destination = EpisodeLinkDestination(single.subjectId, single.episodeId),
        )

        bySubject.size == 1 -> EpisodeNotification(
            key = "$kind-${first.subjectId}",
            title = first.subjectName,
            text = getString(
                if (isDownload) Lang.episode_notification_downloaded_many else Lang.episode_notification_aired_many,
                events.renderSorts(),
            ),
            lines = emptyList(),
            destination = EpisodeLinkDestination(first.subjectId),
        )

        else -> {
            val lines = bySubject.map { "${it.first().subjectName} · ${it.renderSorts()}" }
            EpisodeNotification(
                key = kind,
                title = getString(
                    if (isDownload) Lang.episode_notification_downloaded_title
                    else Lang.episode_notification_aired_title,
                ),
                text = lines.joinToString("\n"),
                lines = lines,
                destination = null,
            )
        }
    }
}

private fun List<EpisodeEvent>.renderSorts(): String = map { it.sort }.distinct().sorted().joinToString(", ")
