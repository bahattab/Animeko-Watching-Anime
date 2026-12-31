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
import me.him188.ani.app.data.models.preference.SearchSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class SubjectNsfwTest {
    private fun subject(nsfw: Boolean, vararg tags: String) =
        SubjectInfo.Empty.copy(nsfw = nsfw, tags = tags.map { Tag(it, 1) })

    @Test
    fun `nsfw subjects are displayed by default`() {
        assertEquals(NsfwMode.DISPLAY, SearchSettings().nsfwMode)
    }

    @Test
    fun `nsfw subjects follow the setting`() {
        for (mode in NsfwMode.entries) {
            assertEquals(mode, subject(nsfw = true, "R18", "恋爱").effectiveNsfwMode(mode))
        }
    }

    @Test
    fun `other subjects are always displayed`() {
        for (mode in NsfwMode.entries) {
            assertEquals(NsfwMode.DISPLAY, subject(nsfw = false, "萝莉").effectiveNsfwMode(mode))
        }
    }

    @Test
    fun `nsfw subjects tagged with minor characters are always hidden`() {
        for (tag in listOf("萝莉", "正太", "Loli", "ロリ")) {
            for (mode in NsfwMode.entries) {
                assertEquals(NsfwMode.HIDE, subject(nsfw = true, "R18", tag).effectiveNsfwMode(mode))
            }
        }
    }
}
