/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */
package me.him188.ani.app.data.repository.autobangumi

import androidx.datastore.preferences.core.emptyPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.him188.ani.app.data.models.preference.AutoBangumiConfig
import me.him188.ani.app.data.persistent.MemoryDataStore
import me.him188.ani.app.data.repository.RepositoryAuthorizationException
import me.him188.ani.app.data.repository.RepositoryServiceUnavailableException
import me.him188.ani.app.data.repository.user.PreferencesRepositoryImpl
import me.him188.ani.utils.ktor.asScopedHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class AutoBangumiRepositoryTest {
    private val config = AutoBangumiConfig("http://server:7892", "secret-token")
    private val release = AutoBangumiRelease(
        Json.parseToJsonElement(
            """{"official_title":"Title","season":2,"group_name":"Group","dpi":"1080p","subtitle":null,"rss_link":"https://rss/1","future_field":[1]}""",
        ).jsonObject,
    )
    private val requests = mutableListOf<HttpRequestData>()

    private fun repository(
        respond: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ) = AutoBangumiRepository(
        PreferencesRepositoryImpl(MemoryDataStore(emptyPreferences())).autoBangumiConfig,
        HttpClient(MockEngine { requests += it; respond(it) }) {
            expectSuccess = true
            install(HttpTimeout)
            install(ContentNegotiation) { json() }
        }.asScopedHttpClient(),
    )

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun `getSites sends the token`() = runTest {
        val sites = repository { respond("""["mikan","nyaa"]""", headers = jsonHeaders) }.getSites(config)
        assertEquals(listOf("mikan", "nyaa"), sites)
        assertEquals("http://server:7892/api/v1/search/provider", requests.single().url.toString())
        assertEquals("Bearer secret-token", requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `rejected token is an authorization error`() = runTest {
        assertFailsWith<RepositoryAuthorizationException> {
            repository { respond("", HttpStatusCode.Unauthorized) }.getSites(config)
        }
    }

    @Test
    fun `search parses the event stream and ignores pings`() = runTest {
        val body = ": ping\n\ndata: ${release.raw}\n\n: ping\n\ndata: {\"official_title\":\"Other\"}\n\n"
        val result = repository { respond(body) }.search(config, "nyaa", "a b").toList()
        assertEquals(listOf("Title", "Other"), result.map { it.title })
        assertEquals("2", result[0].season)
        assertEquals(null, result[0].subtitle)
        assertEquals("nyaa", requests.single().url.parameters["site"])
        assertEquals("a b", requests.single().url.parameters["keywords"])
    }

    @Test
    fun `subscribe posts the release unchanged`() = runTest {
        val result = repository { respond("{}", headers = jsonHeaders) }.subscribe(config, "nyaa", release)
        assertEquals(AutoBangumiSubscribeResult.DOWNLOADING, result)
        val body = Json.parseToJsonElement(requests.single().body.toByteArray().decodeToString()).jsonObject
        assertEquals(release.raw, body["data"])
        val rss = body.getValue("rss").jsonObject
        assertEquals("https://rss/1", rss.getValue("url").jsonPrimitive.content)
        assertEquals("nyaa", rss.getValue("parser").jsonPrimitive.content)
    }

    @Test
    fun `subscribe distinguishes no episodes from a failed download`() = runTest {
        assertEquals(
            AutoBangumiSubscribeResult.NO_EPISODES_YET,
            repository { respond("{}", HttpStatusCode.NotAcceptable) }.subscribe(config, "mikan", release),
        )
        assertFailsWith<RepositoryServiceUnavailableException> {
            repository { respond("{}", HttpStatusCode.BadGateway) }.subscribe(config, "mikan", release)
        }
    }

    @Test
    fun `config round trips and never exposes the token`() = runTest {
        val settings = repository { respond("") }.config
        settings.update { config }
        assertEquals(config, settings.flow.first())
        assertFalse("secret-token" in config.toString())
        assertFalse("secret-token" in Json.encodeToString(AutoBangumiConfig.serializer(), config))
    }

    @Test
    fun `normalizeBaseUrl`() {
        assertEquals("http://192.168.1.5:7892", AutoBangumiRepository.normalizeBaseUrl(" 192.168.1.5:7892/ "))
        assertEquals("https://a.example/ab", AutoBangumiRepository.normalizeBaseUrl("https://a.example/ab/"))
        assertEquals("", AutoBangumiRepository.normalizeBaseUrl(" "))
    }
}
