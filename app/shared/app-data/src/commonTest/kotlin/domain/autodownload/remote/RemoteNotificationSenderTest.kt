/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.data.models.preference.RemoteNotificationChannel
import me.him188.ani.app.data.models.preference.RemoteNotificationChannelType
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.autodownload.EpisodeEventBus
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.utils.ktor.asScopedHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RemoteNotificationSenderTest {
    private val event = EpisodeEvent.Aired(
        subjectId = 1,
        subjectName = "Show",
        imageUrl = "https://img/1.jpg",
        episodeId = 2,
        sort = EpisodeSort(5),
        episodeName = "Name",
    )
    private val message = RemoteNotificationMessage("Show", "Episode 05", event)
    private val requests = mutableListOf<HttpRequestData>()

    private fun TestScope.sender(
        respond: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { respond("{}") },
    ) = RemoteNotificationSender(
        // 与应用的客户端一样默认抛出错误状态并重试网络错误
        HttpClient(MockEngine) {
            engine {
                dispatcher = StandardTestDispatcher(testScheduler)
                addHandler { requests += it; respond(it) }
            }
            expectSuccess = true
            // 不安装 HttpTimeout: 虚拟时间在请求切换线程时会直接跳到超时
            install(HttpRequestRetry) { retryOnException(maxRetries = 1, retryOnTimeout = true) }
        }.asScopedHttpClient(),
    )

    private fun channel(
        type: RemoteNotificationChannelType,
        url: String = "",
        token: String = "",
        target: String = "",
        id: String = "id",
        enabled: Boolean = true,
    ) = RemoteNotificationChannel(id, type, enabled, url, token, target)

    private val webhook = channel(RemoteNotificationChannelType.WEBHOOK, url = "https://hook.example/secret?k=v")

    private suspend fun HttpRequestData.json(): JsonElement = Json.parseToJsonElement(body.toByteArray().decodeToString())

    private suspend fun TestScope.assertRequest(
        channel: RemoteNotificationChannel,
        url: String,
        body: String,
        message: RemoteNotificationMessage = this@RemoteNotificationSenderTest.message,
    ) {
        requests.clear()
        assertEquals(RemoteNotificationResult.Success, sender().send(channel, message))
        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals(url, request.url.toString())
        assertEquals("application/json", request.body.contentType.toString())
        assertEquals(Json.parseToJsonElement(body), request.json())
    }

    @Test
    fun `telegram sends the cover with a caption or only text`() = runTest {
        val channel = channel(RemoteNotificationChannelType.TELEGRAM, token = "123:ABC-d_e", target = "42")
        assertRequest(
            channel,
            "https://api.telegram.org/bot123:ABC-d_e/sendPhoto",
            """{"chat_id":"42","photo":"https://img/1.jpg","caption":"Show\nEpisode 05"}""",
        )
        assertRequest(
            channel,
            "https://api.telegram.org/bot123:ABC-d_e/sendMessage",
            """{"chat_id":"42","text":"Show\nEpisode 05"}""",
            message.copy(event = null),
        )
    }

    @Test
    fun `telegram falls back to text when the cover is refused`() = runTest {
        val result = sender {
            if (it.url.encodedPath.endsWith("sendPhoto")) respond("{}", HttpStatusCode.BadRequest) else respond("{}")
        }.send(channel(RemoteNotificationChannelType.TELEGRAM, token = "t", target = "42"), message)
        assertEquals(RemoteNotificationResult.Success, result)
        assertEquals(listOf("/bott/sendPhoto", "/bott/sendMessage"), requests.map { it.url.encodedPath })
    }

    @Test
    fun `discord posts an embed and keeps the thread of the webhook url`() = runTest {
        assertRequest(
            channel(RemoteNotificationChannelType.DISCORD, url = "https://discord.com/api/webhooks/1/abc?thread_id=9"),
            "https://discord.com/api/webhooks/1/abc?thread_id=9&wait=true",
            """{"embeds":[{"title":"Show","description":"Episode 05","thumbnail":{"url":"https://img/1.jpg"}}],"allowed_mentions":{"parse":[]}}""",
        )
    }

    @Test
    fun `ntfy posts to the server root with an optional token`() = runTest {
        val body = """{"topic":"topic","title":"Show","message":"Episode 05","attach":"https://img/1.jpg"}"""
        assertRequest(channel(RemoteNotificationChannelType.NTFY, target = "topic"), "https://ntfy.sh", body)
        assertEquals(null, requests.single().headers[HttpHeaders.Authorization])

        assertRequest(
            channel(RemoteNotificationChannelType.NTFY, url = "http://server:81/", token = "tk_1", target = "topic"),
            "http://server:81/",
            body,
        )
        assertEquals("Bearer tk_1", requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `gotify sends the token in a header`() = runTest {
        for (url in listOf("https://server/gotify", "https://server/gotify/")) {
            assertRequest(
                channel(RemoteNotificationChannelType.GOTIFY, url = url, token = "A1"),
                "https://server/gotify/message",
                """{"title":"Show","message":"Episode 05","priority":5,"extras":{"client::notification":{"bigImageUrl":"https://img/1.jpg"}}}""",
            )
            assertEquals("A1", requests.single().headers["X-Gotify-Key"])
        }
    }

    @Test
    fun `pushover sends the token and the user key`() = runTest {
        assertRequest(
            channel(RemoteNotificationChannelType.PUSHOVER, token = "app", target = "user"),
            "https://api.pushover.net/1/messages.json",
            """{"token":"app","user":"user","title":"Show","message":"Episode 05"}""",
        )
    }

    @Test
    fun `bark uses the official server unless another one is set`() = runTest {
        val body = """{"device_key":"key","title":"Show","body":"Episode 05","icon":"https://img/1.jpg"}"""
        assertRequest(channel(RemoteNotificationChannelType.BARK, token = "key"), "https://api.day.app/push", body)
        assertRequest(
            channel(RemoteNotificationChannelType.BARK, url = "http://server:8080", token = "key"),
            "http://server:8080/push",
            body,
        )
    }

    @Test
    fun `webhook receives the documented fields`() = runTest {
        assertRequest(
            webhook,
            "https://hook.example/secret?k=v",
            """{"event":"episode_aired","title":"Show","message":"Episode 05","subject_id":1,"subject_name":"Show","episode_id":2,"episode":"05","episode_name":"Name","image_url":"https://img/1.jpg"}""",
        )
        val downloaded = EpisodeEvent.Downloaded(1, "Show", null, 2, EpisodeSort(5), "Name", "d")
        assertRequest(
            webhook,
            "https://hook.example/secret?k=v",
            """{"event":"download_completed","title":"Show","message":"Episode 05","subject_id":1,"subject_name":"Show","episode_id":2,"episode":"05","episode_name":"Name","image_url":null}""",
            message.copy(event = downloaded),
        )
    }

    @Test
    fun `network errors and 5xx are retried at most twice`() = runTest {
        assertEquals(RemoteNotificationResult.Unreachable, sender { throw IOException("https://hook.example/secret") }.send(webhook, message))
        assertEquals(3, requests.size)
        assertEquals(25_000, currentTime)

        requests.clear()
        val result = sender { respond("", HttpStatusCode.BadGateway) }.send(webhook, message)
        assertEquals(RemoteNotificationResult.Rejected(502), result)
        assertEquals(3, requests.size)

        requests.clear()
        var failures = 1
        val recovered = sender { respond("", if (failures-- > 0) HttpStatusCode.ServiceUnavailable else HttpStatusCode.NoContent) }
        assertEquals(RemoteNotificationResult.Success, recovered.send(webhook, message))
        assertEquals(2, requests.size)
    }

    @Test
    fun `rate limit waits as long as the service asks`() = runTest {
        suspend fun TestScope.timeUntilSent(channel: RemoteNotificationChannel, limited: suspend MockRequestHandleScope.() -> HttpResponseData): Long {
            val start = currentTime
            var isLimited = true
            val sender = sender { if (isLimited) limited().also { isLimited = false } else respond("{}") }
            assertEquals(RemoteNotificationResult.Success, sender.send(channel, message))
            return currentTime - start
        }
        assertEquals(
            1_500,
            timeUntilSent(webhook) {
                respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "1.5"))
            },
        )
        assertEquals(
            7_000,
            timeUntilSent(channel(RemoteNotificationChannelType.TELEGRAM, token = "t", target = "1")) {
                respond("""{"ok":false,"parameters":{"retry_after":7}}""", HttpStatusCode.TooManyRequests)
            },
        )
        assertEquals(5_000, timeUntilSent(webhook) { respond("not json", HttpStatusCode.TooManyRequests) })

        // 需要等待很久时放弃
        requests.clear()
        val result = sender {
            respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "3600"))
        }.send(webhook, message)
        assertEquals(RemoteNotificationResult.Rejected(429), result)
        assertEquals(1, requests.size)
    }

    @Test
    fun `client errors are not retried and credential errors are recognised`() = runTest {
        suspend fun result(type: RemoteNotificationChannelType, status: Int): RemoteNotificationResult {
            requests.clear()
            val result = sender { respond("{}", HttpStatusCode.fromValue(status)) }
                .send(channel(type, url = "https://server", token = "t", target = "t"), message.copy(event = null))
            assertEquals(1, requests.size)
            return result
        }
        assertEquals(RemoteNotificationResult.WrongCredentials, result(RemoteNotificationChannelType.TELEGRAM, 401))
        assertEquals(RemoteNotificationResult.Rejected(400), result(RemoteNotificationChannelType.TELEGRAM, 400))
        assertEquals(RemoteNotificationResult.WrongCredentials, result(RemoteNotificationChannelType.DISCORD, 404))
        assertEquals(RemoteNotificationResult.WrongCredentials, result(RemoteNotificationChannelType.NTFY, 403))
        assertEquals(RemoteNotificationResult.WrongCredentials, result(RemoteNotificationChannelType.GOTIFY, 401))
        assertEquals(RemoteNotificationResult.WrongCredentials, result(RemoteNotificationChannelType.PUSHOVER, 400))
        assertEquals(RemoteNotificationResult.WrongCredentials, result(RemoteNotificationChannelType.BARK, 400))
        assertEquals(RemoteNotificationResult.Rejected(404), result(RemoteNotificationChannelType.WEBHOOK, 404))
    }

    @Test
    fun `channel does not print or store its secrets in the clear`() {
        val channel = channel(RemoteNotificationChannelType.NTFY, "https://secret-url", "secret-token", "secret-topic")
        val settings = EpisodeNotificationSettings(remoteChannels = listOf(channel))
        val json = Json.encodeToString(EpisodeNotificationSettings.serializer(), settings)
        assertFalse("secret" in settings.toString())
        assertFalse("secret" in json)
        assertEquals(settings, Json.decodeFromString(EpisodeNotificationSettings.serializer(), json))
    }

    @Test
    fun `a stuck or failing channel does not hold up the others`() = runTest {
        val stuck = CompletableDeferred<Unit>()
        val counts = MutableStateFlow(emptyMap<String, Int>())
        suspend fun awaitRequests(host: String, count: Int) = counts.first { it[host] == count }
        val sender = sender {
            val host = it.url.host
            counts.update { counts -> counts + (host to (counts[host] ?: 0) + 1) }
            when (host) {
                "stuck" -> stuck.await()
                "broken" -> error("broken")
            }
            respond("{}")
        }
        fun webhook(host: String, enabled: Boolean = true) =
            channel(RemoteNotificationChannelType.WEBHOOK, url = "https://$host", id = host, enabled = enabled)

        val settings = EpisodeNotificationSettings(
            newEpisodes = false,
            downloadCompleted = false,
            remoteChannels = listOf(webhook("stuck"), webhook("broken"), webhook("off", enabled = false), webhook("ok")),
        )
        val bus = EpisodeEventBus()
        val automation = RemoteNotificationAutomation(flowOf(settings), bus, sender) { message.copy(title = it.episodeName) }
        val job = launch { automation.run() }
        runCurrent()
        bus.publish(event.copy(episodeName = "first"))
        bus.publish(event.copy(episodeName = "second"))
        awaitRequests("ok", 2)
        awaitRequests("broken", 2)
        assertEquals(mapOf("stuck" to 1, "broken" to 2, "ok" to 2), counts.value)

        stuck.complete(Unit)
        awaitRequests("stuck", 2)
        job.cancel()
    }
}
