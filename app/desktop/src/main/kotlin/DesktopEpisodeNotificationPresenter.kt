/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.him188.ani.app.domain.autodownload.event.EpisodeNotification
import me.him188.ani.app.domain.autodownload.event.EpisodeNotificationPresenter
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.episode_notification_open
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import me.him188.ani.utils.platform.Platform
import me.him188.ani.utils.platform.currentPlatformDesktop
import org.jetbrains.compose.resources.getString
import java.awt.EventQueue
import java.awt.SystemTray
import java.awt.TrayIcon
import java.io.IOException
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.minutes

/**
 * 桌面端的剧集通知:
 * - Linux 调用 `notify-send`. 多数桌面环境没有 AWT 支持的托盘.
 * - macOS 调用 `osascript`, 通知不能响应点击.
 * - Windows 使用 AWT 托盘图标发送通知, 图标只在通知有效期间显示.
 *
 * 系统不支持时只记录日志.
 */
class DesktopEpisodeNotificationPresenter(
    private val scope: CoroutineScope,
) : EpisodeNotificationPresenter {
    private val logger = logger<DesktopEpisodeNotificationPresenter>()

    private val mutableClicks = MutableSharedFlow<EpisodeNotification>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * 用户点击的通知.
     */
    val clicks: SharedFlow<EpisodeNotification> = mutableClicks.asSharedFlow()

    override suspend fun show(notification: EpisodeNotification) {
        when (currentPlatformDesktop()) {
            is Platform.Linux -> showWithNotifySend(notification)
            is Platform.MacOS -> runCommand(osascriptCommand(notification))
            is Platform.Windows -> showWithTray(notification)
        }
    }

    private suspend fun showWithNotifySend(notification: EpisodeNotification) {
        val openLabel = getString(Lang.episode_notification_open)
        // 带有操作按钮时 notify-send 等到通知关闭才退出
        scope.launch {
            val output = runCommand(notifySendCommand(notification, openLabel))
            when (output?.trim()) {
                null -> runCommand(notifySendCommand(notification, openLabel = null)) // 旧版本不支持操作按钮
                NOTIFY_SEND_ACTION -> mutableClicks.tryEmit(notification)
            }
        }
    }

    /**
     * @return 标准输出. 命令不存在或执行失败时为 `null`
     */
    private suspend fun runCommand(command: List<String>): String? = withContext(Dispatchers.IO) {
        try {
            val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            output.takeIf { process.waitFor() == 0 }
        } catch (e: IOException) {
            logger.warn { "Cannot run ${command.first()}: $e" }
            null
        }
    }

    private fun showWithTray(notification: EpisodeNotification) {
        if (!SystemTray.isSupported()) return
        EventQueue.invokeLater {
            try {
                val tray = SystemTray.getSystemTray()
                val image = javaClass.classLoader.getResourceAsStream(LaunchScreen.ICON)?.use { ImageIO.read(it) }
                    ?: return@invokeLater
                val icon = TrayIcon(image, "Animeko").apply { isImageAutoSize = true }
                icon.addActionListener {
                    mutableClicks.tryEmit(notification)
                    tray.remove(icon)
                }
                tray.add(icon)
                icon.displayMessage(notification.title, notification.text, TrayIcon.MessageType.NONE)
                scope.launch {
                    delay(TRAY_ICON_DURATION)
                    EventQueue.invokeLater { tray.remove(icon) }
                }
            } catch (e: Exception) {
                logger.warn(e) { "Failed to show tray notification" }
            }
        }
    }

    private companion object {
        val TRAY_ICON_DURATION = 1.minutes
    }
}

private const val NOTIFY_SEND_ACTION = "default"

/**
 * @param openLabel `null` 时不带操作按钮
 */
internal fun notifySendCommand(notification: EpisodeNotification, openLabel: String?): List<String> = buildList {
    add("notify-send")
    add("--app-name=Animeko")
    if (openLabel != null) add("--action=$NOTIFY_SEND_ACTION=$openLabel")
    add("--") // 标题可能以 `-` 开头
    add(notification.title)
    add(notification.text.escapeNotificationMarkup())
}

/**
 * 正文支持一部分 HTML 标签.
 */
private fun String.escapeNotificationMarkup(): String =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

/**
 * 标题与正文作为参数传入, 不拼接到脚本中.
 */
internal fun osascriptCommand(notification: EpisodeNotification): List<String> = listOf(
    "osascript",
    "-e", "on run argv",
    "-e", "display notification (item 2 of argv) with title (item 1 of argv)",
    "-e", "end run",
    "--",
    notification.title,
    notification.text,
)
