/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */
package me.him188.ani.app.ui.subject.details.autodownload

import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.emptyPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.him188.ani.app.data.models.preference.AutoBangumiConfig
import me.him188.ani.app.data.persistent.MemoryDataStore
import me.him188.ani.app.data.repository.autobangumi.AutoBangumiRepository
import me.him188.ani.app.data.repository.user.PreferencesRepositoryImpl
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.AniComposeUiTest
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.utils.ktor.asScopedHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AutoDownloadContentTest {
    private val config = PreferencesRepositoryImpl(MemoryDataStore(emptyPreferences())).autoBangumiConfig
    private val goodConfig = AutoBangumiConfig("http://server:7892", "good")
    private var subscribeStatus = HttpStatusCode.OK
    private val searches = mutableListOf<Pair<String?, String?>>()

    private val repository = AutoBangumiRepository(
        config,
        HttpClient(
            MockEngine { request ->
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                if (request.headers[HttpHeaders.Authorization] != "Bearer good") {
                    return@MockEngine respond("", HttpStatusCode.Unauthorized)
                }
                when (request.url.encodedPath) {
                    "/api/v1/search/provider" -> respond("""["mikan","nyaa"]""", headers = json)
                    "/api/v1/search/bangumi" -> {
                        val site = request.url.parameters["site"]
                        searches += site to request.url.parameters["keywords"]
                        respond("data: {\"official_title\":\"Found on $site\",\"season\":1,\"rss_link\":\"r\"}\n\n")
                    }

                    "/api/v1/rss/subscribe" -> respond("{}", subscribeStatus, json)
                    else -> respond("", HttpStatusCode.NotFound)
                }
            },
        ) {
            expectSuccess = true
            install(HttpTimeout)
            install(ContentNegotiation) { json() }
        }.asScopedHttpClient(),
    )

    private fun runContentTest(block: AniComposeUiTest.() -> Unit) = runAniComposeUiTest {
        setContent {
            ProvideCompositionLocalsForPreview {
                AutoDownloadContent(remember { AutoDownloadViewModel(listOf("Name", "Alias"), repository) })
            }
        }
        block()
    }

    private fun AniComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun savedConfig() = runBlocking { config.flow.first() }

    @Test
    fun `connect then search then download`() = runContentTest {
        waitForText("Connect")
        onNodeWithTag(AutoDownloadTestTags.SERVER).performTextInput("server:7892/")
        onNodeWithTag(AutoDownloadTestTags.TOKEN).performTextInput("bad")
        onNodeWithText("Connect").performClick()
        waitForText("rejected the token")
        assertEquals(AutoBangumiConfig.Default, savedConfig())

        onNodeWithTag(AutoDownloadTestTags.TOKEN).performTextReplacement("good")
        onNodeWithText("Connect").performClick()
        waitForText("Found on mikan")
        assertEquals(goodConfig, savedConfig())

        onNodeWithText("nyaa").performClick()
        waitForText("Found on nyaa")
        onNodeWithText("Alias").performClick()
        waitUntil(timeoutMillis = 10_000) { searches.size == 3 }
        assertEquals(listOf("mikan" to "Name", "nyaa" to "Name", "nyaa" to "Alias"), searches.toList())

        waitForText("Found on nyaa")
        onNodeWithText("Download").performClick()
        waitForText("New episodes will download automatically")
    }

    @Test
    fun `failed download can be retried`() {
        runBlocking { config.update { goodConfig } }
        subscribeStatus = HttpStatusCode.BadGateway
        runContentTest {
            waitForText("Found on mikan")
            onNodeWithText("Download").performClick()
            waitForText("connected to the download client")
            subscribeStatus = HttpStatusCode.NotAcceptable
            onNodeWithText("Download").performClick()
            waitForText("No matching episodes yet")
        }
    }

    @Test
    fun `server settings show the saved server`() {
        runBlocking { config.update { goodConfig } }
        runContentTest {
            waitForText("Found on mikan")
            onNodeWithContentDescription("Server settings").performClick()
            waitUntil(timeoutMillis = 10_000) {
                onAllNodes(hasSetTextAction() and hasText(goodConfig.baseUrl)).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }
}
