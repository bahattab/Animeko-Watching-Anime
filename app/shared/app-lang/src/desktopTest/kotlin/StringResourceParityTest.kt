/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.lang

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 默认资源为英文. 阿拉伯语必须翻译全部字符串, 并保留相同的占位符.
 */
class StringResourceParityTest {
    private val resDir = File("src/androidMain/res")
    private val placeholder = Regex("""%\d+\$[sd]""")

    private fun load(qualifier: String): Map<String, String> = buildMap {
        val files = resDir.resolve(qualifier).listFiles { file -> file.extension == "xml" }.orEmpty()
        for (file in files) {
            val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                .getElementsByTagName("string")
            for (i in 0 until strings.length) {
                val element = strings.item(i) as Element
                put(element.getAttribute("name"), element.textContent)
            }
        }
    }

    @Test
    fun `arabic translates every string`() {
        val default = load("values")
        assertTrue(default.isNotEmpty())
        assertEquals(emptySet(), default.keys - load("values-ar").keys)
    }

    @Test
    fun `arabic keeps the placeholders`() {
        val arabic = load("values-ar")
        val mismatched = load("values").filter { (name, text) ->
            // 日期的各语言只引用自己需要的部分
            !name.startsWith("notification_time_") && name != "time_date" &&
                    text.placeholders() != arabic.getValue(name).placeholders()
        }.keys
        assertEquals(emptySet(), mismatched)
    }

    @Test
    fun `default and arabic strings contain no chinese`() {
        val han = Regex("""\p{IsHan}""")
        for (qualifier in listOf("values", "values-ar")) {
            // 示例中的字幕组名称是要匹配的原文
            val untranslated = load(qualifier).filterValues { han.containsMatchIn(it) } - "settings_media_alliance_description"
            assertEquals(emptyMap(), untranslated, qualifier)
        }
    }

    private fun String.placeholders() = placeholder.findAll(this).map { it.value }.toSortedSet()
}
