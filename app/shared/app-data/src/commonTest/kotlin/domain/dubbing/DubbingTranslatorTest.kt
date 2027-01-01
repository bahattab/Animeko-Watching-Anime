/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.him188.ani.app.data.models.preference.DubbingApiProvider
import me.him188.ani.app.data.models.preference.DubbingApiSettings
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.domain.translation.TranslationBackend
import me.him188.ani.utils.ktor.asScopedHttpClient
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DubbingTranslatorTest {
    private val onlineRequests = mutableListOf<String>()
    private var isOnlineAvailable = true
    private val online = object : TranslationBackend {
        override suspend fun translate(
            texts: List<String>,
            sourceLanguage: String?,
            targetLanguage: String,
        ): List<String> {
            check(isOnlineAvailable) { "offline" }
            onlineRequests += "$sourceLanguage-$targetLanguage"
            return texts.map { "$targetLanguage($it)" }
        }
    }

    // region on device

    private val prompts = mutableListOf<String>()
    private var isReady = true
    private var generate: (prompt: String) -> String = { prompt -> sourceOf(prompt).joinToString("\n") { "gen($it)" } }
    private val generator = object : TextGenerator {
        override suspend fun generate(prompt: String): String {
            prompts += prompt
            return generate.invoke(prompt)
        }

        override fun close() {}
    }

    private fun sourceOf(prompt: String) = prompt.substringAfterLast("\n\n").lines()

    private fun onDevice(language: DubbingLanguage = DubbingLanguage.ENGLISH) =
        OnDeviceDubbingTranslator({ isReady }, { generator }, online, language)

    private suspend fun DubbingTranslator.translate(vararg lines: String) =
        translate(lines.toList(), availableMillis = Long.MAX_VALUE)

    @Test
    fun `on-device model sees the lines before`() = runTest {
        val translator = onDevice()
        assertEquals(listOf("gen(a)", "gen(b)"), translator.translate("a", "b"))
        translator.translate("c")
        assertContains(prompts.last(), "a translates to gen(a)\nb translates to gen(b)\n")
        translator.startNewScene()
        translator.translate("d")
        assertFalse("translates to" in prompts.last())
        assertFalse(translator.usedFallback)
    }

    @Test
    fun `arabic comes from the english text`() = runTest {
        assertEquals(listOf("ar(gen(a))"), onDevice(DubbingLanguage.ARABIC).translate("a"))
        assertEquals(listOf("en-ar"), onlineRequests)
    }

    @Test
    fun `arabic works without the online service`() = runTest {
        isOnlineAvailable = false
        assertEquals(listOf("gen(gen(a))"), onDevice(DubbingLanguage.ARABIC).translate("a"))
        assertContains(prompts.last(), "into Arabic")
    }

    @Test
    fun `lines are translated one by one when the model merges them`() = runTest {
        generate = { prompt -> sourceOf(prompt).joinToString(" ") { "gen($it)" } }
        assertEquals(listOf("gen(a)", "gen(b)"), onDevice().translate("a", "b"))
        assertEquals(3, prompts.size)
    }

    @Test
    fun `online service is used while the model is missing or too late`() = runTest {
        val translator = onDevice()
        isReady = false
        assertEquals(listOf("en(a)"), translator.translate("a"))
        isReady = true
        assertEquals(listOf("en(a)"), translator.translate(listOf("a"), availableMillis = 0))
        assertTrue(prompts.isEmpty())
        assertTrue(translator.usedFallback)
        assertEquals(listOf("gen(a)"), translator.translate("a"))
    }

    @Test
    fun `online service is used after the model fails`() = runTest {
        generate = { throw UnsatisfiedLinkError("litertlm") }
        val translator = onDevice()
        assertEquals(listOf("en(a)"), translator.translate("a"))
        assertEquals(listOf("en(b)"), translator.translate("b"))
        assertEquals(1, prompts.size)
    }

    private class UnsatisfiedLinkError(message: String) : Error(message)

    // endregion

    // region API

    private val apiRequests = mutableListOf<ApiRequest>()

    private class ApiRequest(val url: String, val headers: Map<String, String>, val body: JsonObject)

    private fun api(
        settings: DubbingApiSettings,
        status: HttpStatusCode = HttpStatusCode.OK,
        answer: String,
    ) = ApiDubbingTranslator(
        HttpClient(
            MockEngine { request ->
                apiRequests += ApiRequest(
                    request.url.toString(),
                    request.headers.entries().associate { it.key to it.value.first() },
                    Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject,
                )
                val text = JsonPrimitive(answer)
                respond(
                    if (settings.provider == DubbingApiProvider.CLAUDE) {
                        """{"content":[{"type":"thinking","thinking":""},{"type":"text","text":$text}],"stop_reason":"end_turn"}"""
                    } else {
                        """{"choices":[{"message":{"role":"assistant","content":$text}}]}"""
                    },
                    status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        ) {
            expectSuccess = true
            install(ContentNegotiation) { json() }
        }.asScopedHttpClient(),
        settings, online, DubbingLanguage.ARABIC,
    )

    @Test
    fun `asks an OpenAI-compatible service and sends the lines before`() = runTest {
        val translator = api(
            DubbingApiSettings(DubbingApiProvider.CUSTOM, "http://localhost:11434/v1/", "gemma", ""),
            answer = "Sure:\n```json\n[\"أَهْلًا\"]\n```",
        )
        assertEquals(listOf("أَهْلًا"), translator.translate("a"))
        translator.translate("b")
        val request = apiRequests.last()
        assertEquals("http://localhost:11434/v1/chat/completions", request.url)
        assertNull(request.headers[HttpHeaders.Authorization])
        assertEquals("gemma", request.body["model"]?.jsonPrimitive?.content)
        val messages = request.body.getValue("messages").jsonArray.map { it.jsonObject.getValue("content").jsonPrimitive.content }
        assertContains(messages[0], "tanween")
        assertEquals("""{"previous":[{"japanese":"a","translation":"أَهْلًا"}],"lines":["b"]}""", messages[1])
    }

    @Test
    fun `asks Claude with its own request format`() = runTest {
        val translator = api(DubbingApiSettings(DubbingApiProvider.CLAUDE, apiKey = " key "), answer = "[\"x\"]")
        assertEquals(listOf("x"), translator.translate("a"))
        val request = apiRequests.single()
        assertEquals("https://api.anthropic.com/v1/messages", request.url)
        assertEquals("key", request.headers["x-api-key"])
        assertEquals(DubbingApiProvider.CLAUDE.defaultModel, request.body["model"]?.jsonPrimitive?.content)
    }

    @Test
    fun `online service translates lines that the AI service does not answer properly`() = runTest {
        val translator = api(DubbingApiSettings(apiKey = "key"), answer = "I cannot help with that.")
        assertEquals(listOf("ar(a)"), translator.translate("a"))
        assertTrue(translator.usedFallback)
    }

    @Test
    fun `a wrong key is reported and not hidden by the online service`() = runTest {
        val translator = api(DubbingApiSettings(apiKey = "key"), HttpStatusCode.Unauthorized, answer = "")
        assertEquals(DubbingFailure.API, assertFailsWith<DubbingException> { translator.translate("a") }.failure)
        assertTrue(onlineRequests.isEmpty())
    }

    @Test
    fun `the key never appears in logs`() {
        assertFalse("secret" in DubbingApiSettings(apiKey = "secret").toString())
    }

    // endregion
}
