/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.foundation.text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection

@Immutable
class TextDirectionAttributes(val style: TextStyle, val textAlign: TextAlign?)

/**
 * 播放器和 TV 界面固定使用从左到右的布局. 其中的阿拉伯文仍按从右到左排列, 使标点和数字处于正确的一侧;
 * 对齐方式保持布局原有的一侧.
 */
@Composable
fun rememberTextDirection(text: String, style: TextStyle, textAlign: TextAlign?): TextDirectionAttributes {
    val layoutDirection = LocalLayoutDirection.current
    return remember(text, style, textAlign, layoutDirection) {
        if (layoutDirection == LayoutDirection.Ltr &&
            style.textDirection == TextDirection.Unspecified &&
            text.any { it in '\u0620'..'\u064A' }
        ) {
            TextDirectionAttributes(
                style.copy(textDirection = TextDirection.Rtl),
                when (val align = textAlign ?: style.textAlign) {
                    TextAlign.Unspecified, TextAlign.Start, TextAlign.Justify -> TextAlign.Left
                    TextAlign.End -> TextAlign.Right
                    else -> align
                },
            )
        } else {
            TextDirectionAttributes(style, textAlign)
        }
    }
}
