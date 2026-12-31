/*
 * Copyright (C) 2024-2025 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

@file:Suppress("RemoveRedundantQualifierName")

package me.him188.ani.app.ui.lang

import androidx.compose.ui.text.intl.Locale

// Easier access
val Lang get() = me.him188.ani.app.ui.lang.Res.string

val LocaleZhCN = Locale("zh-CN")

val LocaleEn = Locale("en")

val LocaleAr = Locale("ar")

/**
 * 用户没有选择过语言时使用的应用语言, 与系统语言无关.
 *
 * "跟随系统" 是用户可以主动选择的选项, 以 `null` 表示.
 */
val DefaultAppLocale = LocaleEn

val SupportedLocales = listOf(
    LocaleEn,
    LocaleAr,
    LocaleZhCN,
    Locale("zh-HK"),
    Locale("zh-TW"),
)

/**
 * 界面文字是否从右向左书写.
 */
val Locale.isRtl: Boolean
    get() = when (language.lowercase()) {
        "ar", "ara" -> true
        else -> false
    }
