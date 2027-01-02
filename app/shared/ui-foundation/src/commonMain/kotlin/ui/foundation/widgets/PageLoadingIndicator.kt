/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.foundation.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

const val TAG_PAGE_LOADING_INDICATOR = "PageLoadingIndicator"

/**
 * 应用图标的蓝色, 在黑色和白色背景上都清晰. 用于主题还没有读取到时.
 */
val LaunchIndicatorColor = Color(0xFF4A90D9)

/**
 * 整个页面还没有任何内容可以显示时, 在中央显示的加载动画, 让用户知道应用仍在运行.
 */
@Composable
fun PageLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = ProgressIndicatorDefaults.circularColor,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            Modifier.size(48.dp).testTag(TAG_PAGE_LOADING_INDICATOR),
            color = color,
            strokeWidth = 4.dp,
        )
    }
}
