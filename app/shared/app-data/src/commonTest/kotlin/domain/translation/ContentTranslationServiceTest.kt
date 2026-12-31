/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.translation

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import me.him188.ani.app.data.models.preference.TranslationSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class ContentTranslationServiceTest {
    private class FakeBackend : TranslationBackend {
        val requests = mutableListOf<Triple<List<String>, String?, String>>()
        var failing = false

        override suspend fun translate(
            texts: List<String>,
            sourceLanguage: String?,
            targetLanguage: String,
        ): List<String> {
            requests.add(Triple(texts, sourceLanguage, targetLanguage))
            if (failing) throw IllegalStateException("failing")
            return texts.map { "$targetLanguage:$it" }
        }
    }

    private val backend = FakeBackend()

    private fun TestScope.service() = ContentTranslationService(backgroundScope, { backend }, testTimeSource)

    private fun TestScope.translator(language: String = "en"): ContentTranslator =
        assertNotNull(service().configure(TranslationSettings(), language))

    @Test
    fun `texts shown together are sent as one request`() = runTest {
        val translator = translator()
        val results = listOf("动画", "漫画", "动画").map { async { translator.translate(it) } }.awaitAll()
        assertEquals(listOf<String?>("en:动画", "en:漫画", "en:动画"), results)
        assertEquals(listOf(Triple(listOf("动画", "漫画"), "zh", "en")), backend.requests.toList())
    }

    @Test
    fun `translations are cached`() = runTest {
        val translator = translator()
        assertNull(translator.getCached("动画"))
        translator.translate("动画")
        translator.translate("动画")
        assertEquals("en:动画", translator.getCached("动画"))
        assertEquals(1, backend.requests.size)
    }

    @Test
    fun `source languages are requested separately`() = runTest {
        val translator = translator()
        listOf("动画", "アニメ", "한국어").map { async { translator.translate(it) } }.awaitAll()
        assertEquals(setOf<String?>("zh", "ja", "ko"), backend.requests.map { it.second }.toSet())
    }

    @Test
    fun `failure keeps the original text and pauses requests`() = runTest {
        val translator = translator()
        backend.failing = true
        assertNull(translator.translate("动画"))
        backend.failing = false
        assertNull(translator.translate("漫画"))
        assertEquals(1, backend.requests.size)

        testScheduler.advanceTimeBy(2.minutes)
        assertEquals("en:漫画", translator.translate("漫画"))
    }

    @Test
    fun `prefetch translates each text once and stops after a failure`() = runTest {
        val translator = translator()
        translator.prefetch(listOf("哈哈", "哈哈", "ok", "好看"))
        assertEquals(listOf("哈哈", "好看"), backend.requests.single().first)
        assertEquals("en:好看", translator.getCached("好看"))

        backend.failing = true
        translator.prefetch(List(1000) { "弹幕$it" })
        assertEquals(2, backend.requests.size)
    }

    @Test
    fun `only foreign text needs translation`() = runTest {
        val english = translator("en")
        assertTrue(english.needsTranslation("葬送のフリーレン"))
        assertTrue(english.needsTranslation("مرحبا"))
        assertFalse(english.needsTranslation("Episode 12 · Café"))
        assertFalse(english.needsTranslation("12:30"))
        assertFalse(english.needsTranslation(""))

        val arabic = translator("ar")
        assertTrue(arabic.needsTranslation("动画"))
        assertTrue(arabic.needsTranslation("This is a very good episode!"))
        assertFalse(arabic.needsTranslation("الحلقة 12"))
        assertFalse(arabic.needsTranslation("Fate Zero"))
        assertFalse(arabic.needsTranslation("https://example.com/a/b/c"))
    }

    @Test
    fun `disabled setting and chinese interface have no translator`() = runTest {
        val service = service()
        assertNull(service.configure(TranslationSettings(enabled = false), "en"))
        assertNull(service.configure(TranslationSettings(), "zh-CN"))
        assertNull(service.translator.value)
    }

    @Test
    fun `translator is replaced only when the configuration changes`() = runTest {
        val service = service()
        val first = assertNotNull(service.configure(TranslationSettings(), "en"))
        assertSame(first, service.configure(TranslationSettings(), "en-US"))
        val second = assertNotNull(service.configure(TranslationSettings(), "ar"))
        assertNotSame(first, second)
        assertSame(second, service.translator.value)
        testScheduler.runCurrent()
        assertNull(first.translate("动画"), "A replaced translator must not suspend forever")
    }
}
