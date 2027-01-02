/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.desktop

import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.Image
import javax.imageio.ImageIO
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.ImageIcon
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.JWindow
import javax.swing.SwingUtilities

/**
 * 主窗口出现之前显示的小窗口: 图标和滚动的进度条.
 *
 * 启动时主线程忙于初始化, Compose 还不能绘制, 因此使用在 EDT 上绘制的 Swing.
 * 显示失败不影响启动.
 */
internal object LaunchScreen {
    private val logger = logger<LaunchScreen>()
    private var window: JWindow? = null // 只在 EDT 访问

    fun show() {
        if (GraphicsEnvironment.isHeadless()) return
        SwingUtilities.invokeLater {
            try {
                window = createWindow().apply { isVisible = true }
            } catch (e: Exception) {
                logger.warn(e) { "Failed to show the launch screen" }
            }
        }
    }

    fun close() {
        SwingUtilities.invokeLater {
            window?.dispose()
            window = null
        }
    }

    private fun createWindow(): JWindow {
        val content = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            background = BACKGROUND
            border = BorderFactory.createEmptyBorder(28, 40, 28, 40)
        }
        LaunchScreen::class.java.classLoader.getResourceAsStream(ICON)?.use { ImageIO.read(it) }?.let { icon ->
            content.add(
                JLabel(ImageIcon(icon.getScaledInstance(ICON_SIZE, ICON_SIZE, Image.SCALE_SMOOTH))).apply {
                    alignmentX = Component.CENTER_ALIGNMENT
                },
            )
            content.add(Box.createVerticalStrut(16))
        }
        content.add(
            JLabel("Animeko").apply {
                alignmentX = Component.CENTER_ALIGNMENT
                foreground = Color.WHITE
                font = Font(Font.SANS_SERIF, Font.BOLD, 20)
            },
        )
        content.add(Box.createVerticalStrut(20))
        content.add(
            JProgressBar().apply {
                alignmentX = Component.CENTER_ALIGNMENT
                isIndeterminate = true
                isBorderPainted = false
                background = TRACK
                foreground = ACCENT
                preferredSize = Dimension(220, 6)
                maximumSize = preferredSize
            },
        )
        return JWindow().apply {
            contentPane.add(content, BorderLayout.CENTER)
            isAlwaysOnTop = true // 主窗口画出第一帧之前仍然可见
            pack()
            setLocationRelativeTo(null)
        }
    }

    private const val ICON = "composeResources/me.him188.ani.desktop.generated.resources/drawable/a_round.png"
    private const val ICON_SIZE = 96
    private val BACKGROUND = Color(0x1B, 0x22, 0x29)
    private val TRACK = Color(0x2F, 0x39, 0x43)
    private val ACCENT = Color(0x7E, 0xBB, 0xED)
}
