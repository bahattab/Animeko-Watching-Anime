/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.data.models.subject

import me.him188.ani.app.data.models.preference.NsfwMode

/**
 * 计算此条目实际使用的 NSFW 显示模式.
 *
 * - 非 NSFW 条目总是显示;
 * - 带有未成年角色标签的 NSFW 条目总是隐藏, 不受用户设置影响;
 * - 其他 NSFW 条目遵循用户设置 [setting].
 */
fun SubjectInfo.effectiveNsfwMode(setting: NsfwMode): NsfwMode = when {
    !nsfw -> NsfwMode.DISPLAY
    tags.any { it.name.lowercase() in minorCharacterTags } -> NsfwMode.HIDE
    else -> setting
}

private val minorCharacterTags = setOf(
    "萝莉", "蘿莉", "ロリ", "loli", "lolicon",
    "正太", "ショタ", "shota", "shotacon",
)
