/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.remote

import io.ktor.client.plugins.expectSuccess
import io.ktor.client.plugins.retry
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.appendPathSegments
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.him188.ani.app.data.models.preference.RemoteNotificationChannel
import me.him188.ani.app.data.models.preference.RemoteNotificationChannelType
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.utils.coroutines.runCatchingCancellable
import me.him188.ani.utils.ktor.ScopedHttpClient
import me.him188.ani.utils.ktor.hideUrlInLog
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 发送结果. 只包含可以展示给用户的信息, 不包含地址和凭据.
 */
sealed interface RemoteNotificationResult {
    data object Success : RemoteNotificationResult

    sealed interface Failure : RemoteNotificationResult

    /**
     * 令牌, 密钥或 Webhook 地址无效.
     */
    data object WrongCredentials : Failure

    /**
     * 没有收到回应, 例如没有网络或服务器地址不正确.
     */
    data object Unreachable : Failure

    data class Rejected(val statusCode: Int) : Failure

    data object Other : Failure
}

/**
 * 向用户自己的聊天或推送服务发送消息. 每次调用只发往一个渠道, 失败通过 [RemoteNotificationResult] 返回而不抛出.
 *
 * [RemoteNotificationChannelType.WEBHOOK] 收到的 JSON 字段:
 * - `event`: `episode_aired`, `download_completed` 或 `test`
 * - `title`, `message`: 界面语言的文字
 * - `subject_id`, `subject_name`, `episode_id`, `episode` (序号, 例如 `"05"`), `episode_name`, `image_url` (可能为 `null`): `test` 没有这些字段
 */
class RemoteNotificationSender(
    private val client: ScopedHttpClient,
) {
    /**
     * 网络错误, 429 和 5xx 会重试.
     */
    suspend fun send(channel: RemoteNotificationChannel, message: RemoteNotificationMessage): RemoteNotificationResult {
        val result = sendWithRetry(channel, message, RETRY_DELAYS)
        when (result) {
            RemoteNotificationResult.Success -> logger.info { "Sent a notification to ${channel.type}" }
            is RemoteNotificationResult.Failure -> logger.warn { "Failed to send a notification to ${channel.type}: $result" }
        }
        return result
    }

    /**
     * 发送一条测试消息. 用户正在等待结果, 所以不重试.
     */
    suspend fun sendTest(channel: RemoteNotificationChannel): RemoteNotificationResult =
        sendWithRetry(channel, RemoteNotificationMessage.test(), emptyList())

    private suspend fun sendWithRetry(
        channel: RemoteNotificationChannel,
        message: RemoteNotificationMessage,
        retryDelays: List<Duration>,
    ): RemoteNotificationResult {
        // 各服务的长度限制中最小的是 Telegram 图片说明的 1024 和 Pushover 标题的 250
        val shortened = message.copy(title = message.title.take(200), body = message.body.take(800))
        for (retryDelay in retryDelays) {
            val attempt = attempt(channel, shortened)
            if (!attempt.canRetry) return attempt.result
            val wait = attempt.retryAfter ?: retryDelay
            if (wait > MAX_RETRY_AFTER) return attempt.result
            delay(wait)
        }
        return attempt(channel, shortened).result
    }

    private class Attempt(
        val result: RemoteNotificationResult,
        val canRetry: Boolean = false,
        val retryAfter: Duration? = null,
    )

    private suspend fun attempt(channel: RemoteNotificationChannel, message: RemoteNotificationMessage): Attempt = try {
        val response = request(channel, message)
        val status = response.status.value
        when {
            response.status.isSuccess() -> Attempt(RemoteNotificationResult.Success)
            status in channel.type.wrongCredentialsStatuses -> Attempt(RemoteNotificationResult.WrongCredentials)
            status == 429 -> Attempt(RemoteNotificationResult.Rejected(status), canRetry = true, response.retryAfter())
            else -> Attempt(RemoteNotificationResult.Rejected(status), canRetry = status >= 500)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        // 异常信息可能包含带有凭据的地址, 所以不记录
        Attempt(RemoteNotificationResult.Unreachable, canRetry = true)
    } catch (e: Exception) {
        logger.warn { "Unexpected ${e::class.simpleName} when sending to ${channel.type}" }
        Attempt(RemoteNotificationResult.Other)
    }

    private suspend fun request(
        channel: RemoteNotificationChannel,
        message: RemoteNotificationMessage,
    ): HttpResponse = when (channel.type) {
        RemoteNotificationChannelType.TELEGRAM -> sendToTelegram(channel, message)

        // https://docs.discord.com/developers/resources/webhook#execute-webhook
        RemoteNotificationChannelType.DISCORD -> post(
            buildJsonObject {
                putJsonArray("embeds") {
                    addJsonObject {
                        put("title", message.title)
                        put("description", message.body)
                        message.imageUrl?.let { putJsonObject("thumbnail") { put("url", it) } }
                    }
                }
                putJsonObject("allowed_mentions") { putJsonArray("parse") {} }
            },
        ) {
            url(channel.url)
            url.parameters["wait"] = "true" // 没有这个参数时, 消息没有保存也返回成功
        }

        // https://docs.ntfy.sh/publish/#publish-as-json
        RemoteNotificationChannelType.NTFY -> post(
            buildJsonObject {
                put("topic", channel.target)
                put("title", message.title)
                put("message", message.body)
                message.imageUrl?.let { put("attach", it) }
            },
        ) {
            url(channel.url.ifEmpty { DEFAULT_NTFY_SERVER })
            if (channel.token.isNotEmpty()) bearerAuth(channel.token)
        }

        // https://gotify.net/api-docs, https://gotify.net/docs/msgextras
        RemoteNotificationChannelType.GOTIFY -> post(
            buildJsonObject {
                put("title", message.title)
                put("message", message.body)
                put("priority", 5)
                message.imageUrl?.let {
                    putJsonObject("extras") { putJsonObject("client::notification") { put("bigImageUrl", it) } }
                }
            },
        ) {
            url(channel.url)
            url.appendPathSegments("message")
            header("X-Gotify-Key", channel.token)
        }

        // https://pushover.net/api
        RemoteNotificationChannelType.PUSHOVER -> post(
            buildJsonObject {
                put("token", channel.token)
                put("user", channel.target)
                put("title", message.title)
                put("message", message.body)
            },
        ) { url("https://api.pushover.net/1/messages.json") }

        // https://github.com/Finb/bark-server/blob/master/docs/API_V2.md
        RemoteNotificationChannelType.BARK -> post(
            buildJsonObject {
                put("device_key", channel.token)
                put("title", message.title)
                put("body", message.body)
                message.imageUrl?.let { put("icon", it) }
            },
        ) {
            url(channel.url.ifEmpty { DEFAULT_BARK_SERVER })
            url.appendPathSegments("push")
        }

        RemoteNotificationChannelType.WEBHOOK -> post(webhookBody(message)) { url(channel.url) }
    }

    /**
     * Telegram 服务器自行下载封面. 下载失败时 `sendPhoto` 返回 400, 此时只发送文字.
     *
     * https://core.telegram.org/bots/api#sendphoto
     */
    private suspend fun sendToTelegram(
        channel: RemoteNotificationChannel,
        message: RemoteNotificationMessage,
    ): HttpResponse {
        val text = "${message.title}\n${message.body}"
        suspend fun call(method: String, content: JsonObjectBuilder.() -> Unit) = post(
            buildJsonObject {
                put("chat_id", channel.target)
                content()
            },
        ) {
            url("https://api.telegram.org")
            url.appendPathSegments("bot${channel.token}", method)
        }

        message.imageUrl?.let { imageUrl ->
            val response = call("sendPhoto") {
                put("photo", imageUrl)
                put("caption", text)
            }
            if (response.status.value != 400) return response
        }
        return call("sendMessage") { put("text", text) }
    }

    private fun webhookBody(message: RemoteNotificationMessage) = buildJsonObject {
        val event = message.event
        put(
            "event",
            when (event) {
                is EpisodeEvent.Aired -> "episode_aired"
                is EpisodeEvent.Downloaded -> "download_completed"
                null -> "test"
            },
        )
        put("title", message.title)
        put("message", message.body)
        if (event != null) {
            put("subject_id", event.subjectId)
            put("subject_name", event.subjectName)
            put("episode_id", event.episodeId)
            put("episode", event.sort.toString())
            put("episode_name", event.episodeName)
            put("image_url", message.imageUrl)
        }
    }

    private suspend fun post(body: JsonObject, block: HttpRequestBuilder.() -> Unit): HttpResponse = client.use {
        post {
            block()
            hideUrlInLog()
            expectSuccess = false
            retry { noRetry() }
            timeout { requestTimeoutMillis = 30_000 }
            setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
    }

    /**
     * 多数服务使用 `Retry-After`, Telegram 在正文中返回 `parameters.retry_after`.
     */
    private suspend fun HttpResponse.retryAfter(): Duration? {
        val seconds = headers[HttpHeaders.RetryAfter]?.toDoubleOrNull()
            ?: runCatchingCancellable {
                Json.parseToJsonElement(bodyAsText()).jsonObject["parameters"]
                    ?.jsonObject?.get("retry_after")?.jsonPrimitive?.intOrNull?.toDouble()
            }.getOrNull()
        return seconds?.coerceAtLeast(0.0)?.seconds
    }

    companion object {
        const val DEFAULT_NTFY_SERVER = "https://ntfy.sh"
        const val DEFAULT_BARK_SERVER = "https://api.day.app"

        /**
         * Pushover 要求两次请求至少间隔 5 秒.
         */
        private val RETRY_DELAYS = listOf(5.seconds, 20.seconds)
        private val MAX_RETRY_AFTER = 60.seconds
        private val logger = logger<RemoteNotificationSender>()
    }
}

/**
 * 表示凭据错误的状态码. 其余 4xx 可能是 chat id 或内容的问题.
 */
private val RemoteNotificationChannelType.wrongCredentialsStatuses: Set<Int>
    get() = when (this) {
        // 令牌格式错误时 Telegram 返回 404; Webhook 被删除时 Discord 返回 404
        RemoteNotificationChannelType.TELEGRAM, RemoteNotificationChannelType.DISCORD -> setOf(401, 404)
        // 这两个服务对无效的密钥返回 400
        RemoteNotificationChannelType.PUSHOVER, RemoteNotificationChannelType.BARK -> setOf(400, 401)
        RemoteNotificationChannelType.NTFY,
        RemoteNotificationChannelType.GOTIFY,
        RemoteNotificationChannelType.WEBHOOK -> setOf(401, 403)
    }
