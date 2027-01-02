/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import me.him188.ani.app.data.models.preference.MediaLibraryServer
import me.him188.ani.app.data.models.preference.MediaLibraryServerType
import me.him188.ani.utils.ktor.asScopedHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MediaServerClientTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun client(
        respond: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { respond("", HttpStatusCode.NoContent) },
    ) = MediaServerClient(
        HttpClient(
            MockEngine {
                requests += it
                respond(it)
            },
        ).asScopedHttpClient(),
    )

    private fun server(type: MediaLibraryServerType, url: String = "http://server:1234") =
        MediaLibraryServer(type, url, "secret")

    private fun lastRequest() = requests.last().run { "${method.value} $url" }

    @Test
    fun `refresh requests`() = runTest {
        val client = client()
        assertEquals(MediaServerResult.Success, client.refresh(server(MediaLibraryServerType.JELLYFIN)))
        assertEquals("POST http://server:1234/Library/Refresh", lastRequest())
        assertEquals("MediaBrowser Token=\"secret\"", requests.last().headers["Authorization"])

        assertEquals(MediaServerResult.Success, client.refresh(server(MediaLibraryServerType.EMBY)))
        assertEquals("POST http://server:1234/emby/Library/Refresh", lastRequest())
        assertEquals("secret", requests.last().headers["X-Emby-Token"])

        assertEquals(MediaServerResult.Success, client.refresh(server(MediaLibraryServerType.PLEX)))
        assertEquals("GET http://server:1234/library/sections/all/refresh", lastRequest())
        assertEquals("secret", requests.last().headers["X-Plex-Token"])

        assertFalse(requests.any { "secret" in it.url.toString() })
    }

    @Test
    fun `plex falls back to the documented endpoint`() = runTest {
        val client = client { request ->
            respond("", if (request.method.value == "GET") HttpStatusCode.NotFound else HttpStatusCode.OK)
        }
        assertEquals(MediaServerResult.Success, client.refresh(server(MediaLibraryServerType.PLEX)))
        assertEquals("POST http://server:1234/library/sections/refresh", lastRequest())
    }

    @Test
    fun `test does not start a scan`() = runTest {
        val client = client()
        client.test(server(MediaLibraryServerType.JELLYFIN))
        assertEquals("GET http://server:1234/System/Info", lastRequest())
        client.test(server(MediaLibraryServerType.EMBY))
        assertEquals("GET http://server:1234/emby/System/Info", lastRequest())
        client.test(server(MediaLibraryServerType.PLEX))
        assertEquals("GET http://server:1234/library/sections", lastRequest())
    }

    @Test
    fun `accepts addresses as people type them`() = runTest {
        val client = client()
        client.test(server(MediaLibraryServerType.JELLYFIN, " 192.168.1.10:8096/ "))
        assertEquals("GET http://192.168.1.10:8096/System/Info", lastRequest())
        client.test(server(MediaLibraryServerType.JELLYFIN, "https://home.example/jellyfin/"))
        assertEquals("GET https://home.example/jellyfin/System/Info", lastRequest())
        client.test(server(MediaLibraryServerType.EMBY, "http://server/emby"))
        assertEquals("GET http://server/emby/System/Info", lastRequest())
    }

    @Test
    fun `failures`() = runTest {
        val jellyfin = server(MediaLibraryServerType.JELLYFIN)
        assertEquals(
            MediaServerResult.Unauthorized,
            client { respond("", HttpStatusCode.Forbidden) }.test(jellyfin),
        )
        assertEquals(
            MediaServerResult.UnexpectedStatus(500),
            client { respond("", HttpStatusCode.InternalServerError) }.test(jellyfin),
        )
        assertEquals(MediaServerResult.Unreachable, client { throw IOException("down") }.test(jellyfin))
        // 换行不能出现在请求头里
        assertEquals(MediaServerResult.Unreachable, client().test(jellyfin.copy(apiKey = "a\nb")))
    }

    @Test
    fun `a scan that outlives the request still counts`() = runTest {
        val jellyfin = server(MediaLibraryServerType.JELLYFIN)
        val client = client { throw HttpRequestTimeoutException("", 30_000) }
        assertEquals(MediaServerResult.Success, client.refresh(jellyfin))
        assertEquals(MediaServerResult.Unreachable, client.test(jellyfin))
    }
}
