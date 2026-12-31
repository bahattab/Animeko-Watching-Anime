/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.foundation.text

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import me.him188.ani.app.data.models.preference.TranslationSettings
import me.him188.ani.app.domain.translation.ContentTranslationService
import me.him188.ani.app.domain.translation.TranslationBackend
import me.him188.ani.app.ui.foundation.TextWithBorder
import me.him188.ani.app.ui.foundation.layout.CarouselItemDefaults
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.ui.richtext.RichText
import me.him188.ani.app.ui.richtext.UIRichElement
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ContentTranslationTest {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val service = ContentTranslationService(
        scope,
        {
            object : TranslationBackend {
                override suspend fun translate(
                    texts: List<String>,
                    sourceLanguage: String?,
                    targetLanguage: String,
                ) = texts.map { "translated-$it" }
            }
        },
    )

    @AfterTest
    fun close() = scope.cancel()

    @Test
    fun `text shows the translation and keeps interface text`() = runAniComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalContentTranslator provides rememberContentTranslator(service, TranslationSettings(), "en"),
            ) {
                Text("葬送的芙莉莲")
                Text("Settings")
                RichText(
                    listOf(UIRichElement.AnnotatedText(listOf(UIRichElement.Annotated.Text("好看")))),
                )
                CompositionLocalProvider(LocalContentTranslator provides null) { Text("简体中文") }
            }
        }
        waitUntil { onAllNodesWithText("translated-葬送的芙莉莲").fetchSemanticsNodes().isNotEmpty() }
        waitUntil { onAllNodesWithText("translated-好看").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Settings").assertExists()
        onNodeWithText("简体中文").assertExists()
        onAllNodesWithText("葬送的芙莉莲").assertCountEquals(0)
    }

    @Test
    fun `carousel and bordered text show the translation`() = runAniComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalContentTranslator provides rememberContentTranslator(service, TranslationSettings(), "en"),
            ) {
                CarouselItemDefaults.Text("葬送的芙莉莲")
                TextWithBorder("好看")
            }
        }
        waitUntil { onAllNodesWithText("translated-葬送的芙莉莲").fetchSemanticsNodes().isNotEmpty() }
        waitUntil { onAllNodesWithText("translated-好看").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText("葬送的芙莉莲").assertCountEquals(0)
        onAllNodesWithText("好看").assertCountEquals(0)
    }

    @Test
    fun `Arabic text keeps its direction and alignment in a left to right layout`() = runAniComposeUiTest {
        val layouts = mutableMapOf<String, TextLayoutResult>()
        val texts = listOf("28  حتى نلتقي مجددًا!", "28  Until we meet again!")
        setContent {
            Column(Modifier.width(400.dp)) {
                for (text in texts) {
                    Text(text, Modifier.fillMaxWidth(), onTextLayout = { layouts[text] = it })
                }
            }
        }
        waitForIdle()
        for (text in texts) {
            val layout = layouts.getValue(text)
            val arabic = text == texts.first()
            assertEquals(
                if (arabic) ResolvedTextDirection.Rtl else ResolvedTextDirection.Ltr,
                layout.getParagraphDirection(0),
            )
            assertEquals(0f, layout.getLineLeft(0), 1f)
            // 序号和标点分别位于阅读方向的开头和结尾
            val number = layout.getBoundingBox(0).left
            val mark = layout.getBoundingBox(text.lastIndex).left
            assertEquals(arabic, mark < number)
        }
    }

    @Test
    fun `interface uses the text component that translates content`() {
        val materialText = Regex(
            """^import androidx\.(compose|tv)\.material3\.(Text|\*)$|(?<!import )androidx\.(compose|tv)\.material3\.Text\(""",
            RegexOption.MULTILINE,
        )
        val offenders = File("..").walk()
            .onEnter { it.name != "build" }
            .filter { it.extension == "kt" && "Test/" !in it.invariantSeparatorsPath }
            // app-data 不依赖 ui-foundation
            .filter { "/app-data/" !in it.invariantSeparatorsPath }
            .filter { materialText.containsMatchIn(it.readText()) }
            .map { it.invariantSeparatorsPath }
            .toList()
        assertEquals(emptyList(), offenders)
    }
}
