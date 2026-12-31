/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.data.repository.autobangumi

import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.him188.ani.app.data.models.preference.AutoBangumiConfig
import me.him188.ani.app.data.repository.Repository
import me.him188.ani.app.data.repository.RepositoryException
import me.him188.ani.app.data.repository.user.Settings
import me.him188.ani.utils.ktor.ScopedHttpClient

/**
 * One search result of Auto-Bangumi: a series from one fansub group.
 *
 * [raw] is posted back unchanged when subscribing, so fields unknown to this app are preserved.
 */
data class AutoBangumiRelease(val raw: JsonObject) {
    val rssLink: String get() = string("rss_link").orEmpty()
    val title: String get() = string("official_title").orEmpty()
    val season: String? get() = string("season")
    val groupName: String? get() = string("group_name")
    val resolution: String? get() = string("dpi")
    val subtitle: String? get() = string("subtitle")

    private fun string(key: String): String? =
        raw[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
}

enum class AutoBangumiSubscribeResult {
    DOWNLOADING,

    /** The subscription is saved, but the feed has no matching episode yet. */
    NO_EPISODES_YET,
}

/**
 * Client of the user's own Auto-Bangumi server (`/api/v1`).
 */
class AutoBangumiRepository(
    val config: Settings<AutoBangumiConfig>,
    private val client: ScopedHttpClient,
) : Repository() {
    /** Search sites of the server. Also serves as the connection and token check. */
    suspend fun getSites(config: AutoBangumiConfig): List<String> = request {
        client.use {
            get("${config.baseUrl}/api/v1/search/provider") { bearerAuth(config.apiToken) }.body()
        }
    }

    /** Emits each result as soon as the server has parsed it. */
    fun search(config: AutoBangumiConfig, site: String, keywords: String): Flow<AutoBangumiRelease> = flow {
        client.use {
            prepareGet("${config.baseUrl}/api/v1/search/bangumi") {
                bearerAuth(config.apiToken)
                parameter("site", site)
                parameter("keywords", keywords)
                waitForFeed()
            }.execute { response ->
                val channel = response.bodyAsChannel()
                while (true) {
                    val line = channel.readUTF8Line() ?: break
                    if (line.startsWith(SSE_DATA)) {
                        emit(AutoBangumiRelease(Json.parseToJsonElement(line.removePrefix(SSE_DATA)).jsonObject))
                    }
                }
            }
        }
    }.catch { throw RepositoryException.wrapOrThrowCancellation(it) }.flowOn(defaultDispatcher)

    /** Downloads the released episodes and every future one. */
    suspend fun subscribe(
        config: AutoBangumiConfig,
        site: String,
        release: AutoBangumiRelease,
    ): AutoBangumiSubscribeResult = request {
        client.use {
            try {
                post("${config.baseUrl}/api/v1/rss/subscribe") {
                    bearerAuth(config.apiToken)
                    contentType(ContentType.Application.Json)
                    setBody(
                        buildJsonObject {
                            put("data", release.raw)
                            put(
                                "rss",
                                buildJsonObject {
                                    put("url", release.rssLink)
                                    put("parser", site)
                                },
                            )
                        },
                    )
                    waitForFeed()
                }
                AutoBangumiSubscribeResult.DOWNLOADING
            } catch (e: ClientRequestException) {
                if (e.response.status != HttpStatusCode.NotAcceptable) throw e
                AutoBangumiSubscribeResult.NO_EPISODES_YET
            }
        }
    }

    private suspend inline fun <T> request(crossinline block: suspend () -> T): T = withContext(defaultDispatcher) {
        try {
            block()
        } catch (e: Exception) {
            throw RepositoryException.wrapOrThrowCancellation(e)
        }
    }

    /** The server fetches the RSS feed (with retries) before it answers, longer than the default socket timeout. */
    private fun HttpRequestBuilder.waitForFeed() = timeout { socketTimeoutMillis = 180_000 }

    companion object {
        private const val SSE_DATA = "data: "

        /** `192.168.1.5:7892/` -> `http://192.168.1.5:7892` */
        fun normalizeBaseUrl(input: String): String {
            val url = input.trim().trimEnd('/')
            return if (url.isEmpty() || "://" in url) url else "http://$url"
        }
    }
}
