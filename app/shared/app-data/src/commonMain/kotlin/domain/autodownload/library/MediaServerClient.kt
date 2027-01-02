/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import me.him188.ani.app.data.models.preference.MediaLibraryServer
import me.him188.ani.app.data.models.preference.MediaLibraryServerType
import me.him188.ani.utils.ktor.ScopedHttpClient

sealed interface MediaServerResult {
    data object Success : MediaServerResult

    /**
     * 密钥错误或没有管理员权限.
     */
    data object Unauthorized : MediaServerResult
    data object Unreachable : MediaServerResult
    data class UnexpectedStatus(val code: Int) : MediaServerResult
}

/**
 * 请求 Jellyfin, Emby 和 Plex 扫描媒体库.
 *
 * 密钥只放在请求头里: 请求地址会进入日志.
 */
internal class MediaServerClient(private val client: ScopedHttpClient) {
    /**
     * 要求服务器扫描全部媒体库. 刷新需要管理员权限.
     */
    suspend fun refresh(server: MediaLibraryServer): MediaServerResult = when (server.type) {
        MediaLibraryServerType.JELLYFIN, MediaLibraryServerType.EMBY ->
            request(server, HttpMethod.Post, "/Library/Refresh", timeoutIsSuccess = true)

        MediaLibraryServerType.PLEX -> {
            val result = request(server, HttpMethod.Get, "/library/sections/all/refresh", timeoutIsSuccess = true)
            if (result is MediaServerResult.UnexpectedStatus && result.code in PLEX_ENDPOINT_MISSING) {
                // Plex 文档记载的等价接口
                request(server, HttpMethod.Post, "/library/sections/refresh", timeoutIsSuccess = true)
            } else {
                result
            }
        }
    }

    /**
     * 检查地址和密钥, 不触发扫描.
     */
    suspend fun test(server: MediaLibraryServer): MediaServerResult = when (server.type) {
        MediaLibraryServerType.JELLYFIN, MediaLibraryServerType.EMBY ->
            request(server, HttpMethod.Get, "/System/Info", timeoutIsSuccess = false)

        MediaLibraryServerType.PLEX -> request(server, HttpMethod.Get, "/library/sections", timeoutIsSuccess = false)
    }

    /**
     * @param timeoutIsSuccess Jellyfin 在扫描完成后才响应. 已经连接但没有等到响应时扫描仍在进行
     */
    private suspend fun request(
        server: MediaLibraryServer,
        method: HttpMethod,
        path: String,
        timeoutIsSuccess: Boolean,
    ): MediaServerResult = try {
        val status = client.use {
            request(baseUrl(server) + path) {
                this.method = method
                header(HttpHeaders.Accept, "application/json")
                when (server.type) {
                    MediaLibraryServerType.JELLYFIN ->
                        header(HttpHeaders.Authorization, "MediaBrowser Token=\"${server.apiKey}\"")

                    MediaLibraryServerType.EMBY -> header("X-Emby-Token", server.apiKey)
                    MediaLibraryServerType.PLEX -> header("X-Plex-Token", server.apiKey)
                }
                timeout {
                    connectTimeoutMillis = 10_000
                    requestTimeoutMillis = 30_000
                }
            }.status
        }
        status.toResult()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ResponseException) {
        e.response.status.toResult()
    } catch (e: ConnectTimeoutException) {
        MediaServerResult.Unreachable
    } catch (e: HttpRequestTimeoutException) {
        if (timeoutIsSuccess) MediaServerResult.Success else MediaServerResult.Unreachable
    } catch (e: SocketTimeoutException) {
        if (timeoutIsSuccess) MediaServerResult.Success else MediaServerResult.Unreachable
    } catch (e: Exception) {
        // 异常信息可能包含请求头, 不能记录或展示
        MediaServerResult.Unreachable
    }

    private fun HttpStatusCode.toResult(): MediaServerResult = when {
        isSuccess() -> MediaServerResult.Success
        this == HttpStatusCode.Unauthorized || this == HttpStatusCode.Forbidden -> MediaServerResult.Unauthorized
        else -> MediaServerResult.UnexpectedStatus(value)
    }

    private fun baseUrl(server: MediaLibraryServer): String {
        val url = server.url.trim().trimEnd('/')
        val withScheme = if ("://" in url) url else "http://$url"
        return if (server.type == MediaLibraryServerType.EMBY && !withScheme.endsWith("/emby", ignoreCase = true)) {
            "$withScheme/emby"
        } else {
            withScheme
        }
    }

    private companion object {
        val PLEX_ENDPOINT_MISSING = setOf(HttpStatusCode.NotFound.value, HttpStatusCode.MethodNotAllowed.value)
    }
}

internal val MediaLibraryServer.isComplete: Boolean get() = url.isNotBlank() && apiKey.isNotBlank()
