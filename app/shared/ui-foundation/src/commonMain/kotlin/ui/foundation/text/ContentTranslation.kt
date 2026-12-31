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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import me.him188.ani.app.data.models.preference.TranslationSettings
import me.him188.ani.app.domain.translation.ContentTranslationService
import me.him188.ani.app.domain.translation.ContentTranslator

/**
 * [Text] 使用的翻译器, 由 App 根组件提供. `null` 表示显示原文, 预览与测试无需额外接线.
 *
 * 需要显示原文的界面 (例如以各语言自身名称列出的语言选项) 应提供 `null`.
 */
val LocalContentTranslator: ProvidableCompositionLocal<ContentTranslator?> = staticCompositionLocalOf { null }

@Composable
fun rememberContentTranslator(
    service: ContentTranslationService,
    settings: TranslationSettings,
    languageTag: String,
): ContentTranslator? = remember(service, settings, languageTag) { service.configure(settings, languageTag) }

/**
 * 返回 [text] 的译文. 译文到达前, 以及不需要翻译或翻译失败时, 返回 [text].
 */
@Composable
fun translateContent(text: String): String {
    val translator = LocalContentTranslator.current ?: return text
    var translated by remember(translator, text) { mutableStateOf(translator.getCached(text)) }
    if (translated == null && remember(translator, text) { translator.needsTranslation(text) }) {
        LaunchedEffect(translator, text) { translated = translator.translate(text) }
    }
    return translated ?: text
}
