/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.translation

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.him188.ani.utils.ktor.asScopedHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TranslationBackendTest {
    private val requests = mutableListOf<String>()

    private fun client(respond: (body: String) -> String) = HttpClient(
        MockEngine { request ->
            val body = request.body.toByteArray().decodeToString()
            requests.add(request.url.toString() + " " + body)
            respond(respond(body), headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        },
    ) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }.asScopedHttpClient()

    @Test
    fun `google joins texts by line and splits the result`() = runTest {
        val backend = GoogleTranslationBackend(
            client { """[[["A\n","甲\n"],["B1\n","乙一\n"],["B2","乙二"],[null,null,"jia"]],null,"zh-CN"]""" },
        )
        assertEquals(listOf("A", "B1\nB2"), backend.translate(listOf("甲", "乙一\n乙二"), "zh", "en"))
        val form = parseQueryString(requests.single().substringAfter(' '))
        assertEquals("甲\n乙一\n乙二", form["q"])
        assertEquals("zh-CN", form["sl"])
        assertEquals("en", form["tl"])
    }

    @Test
    fun `google retries one by one when lines are merged`() = runTest {
        val backend = GoogleTranslationBackend(
            client { body ->
                when (parseQueryString(body)["q"]) {
                    "甲" -> """[[["A","甲"]]]"""
                    "乙" -> """[[["B","乙"]]]"""
                    else -> """[[["A B","甲乙"]]]"""
                }
            },
        )
        assertEquals(listOf("A", "B"), backend.translate(listOf("甲", "乙"), null, "en"))
        assertEquals(3, requests.size)
    }

    @Test
    fun `libretranslate request and response`() = runTest {
        val backend = LibreTranslateBackend(
            client { """{"detectedLanguage":[],"translatedText":["أ","ب"]}""" }, "https://example.com/", apiKey = "",
        )
        assertEquals(listOf("أ", "ب"), backend.translate(listOf("甲", "乙"), "zh", "ar"))
        val (url, body) = requests.single().split(' ', limit = 2)
        assertEquals("https://example.com/translate", url)
        val json = Json.parseToJsonElement(body).jsonObject
        assertEquals("auto", json.getValue("source").jsonPrimitive.content)
        assertEquals("ar", json.getValue("target").jsonPrimitive.content)
        assertFalse("api_key" in json)
    }
}
