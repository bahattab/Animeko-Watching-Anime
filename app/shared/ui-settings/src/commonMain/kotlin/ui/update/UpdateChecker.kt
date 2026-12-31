/*
 * Copyright (C) 2024-2025 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.update

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.appendPathSegments
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import me.him188.ani.app.data.network.protocol.ReleaseClass
import me.him188.ani.app.data.network.protocol.ReleaseUpdatesDetailedResponse
import me.him188.ani.app.platform.currentAniBuildConfig
import me.him188.ani.app.tools.TimeFormatter
import me.him188.ani.app.tools.getTimeFormatterStrings
import me.him188.ani.utils.coroutines.withExceptionCollector
import me.him188.ani.utils.ktor.getPlatformKtorEngine
import me.him188.ani.utils.logging.error
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.platform.Platform
import me.him188.ani.utils.platform.currentPlatform
import me.him188.ani.utils.platform.isAndroidTv

/**
 * @param serverUrls 版本 API 的服务器, 按顺序尝试, 前一个失败才用下一个. 为空时不检查更新, 也不发出任何请求.
 * 端到端测试用它指向本机 mock 的服务器.
 */
class UpdateChecker(
    private val serverUrls: List<String> = DEFAULT_SERVER_URLS,
) {
    /**
     * 是否有可用的版本服务器. 为 `false` 时不能调用 [checkLatestVersion].
     */
    val isAvailable: Boolean get() = serverUrls.isNotEmpty()

    /**
     * 检查是否有更新的版本. 返回最新版本的信息, 或者 `null` 表示没有新版本.
     */
    suspend fun checkLatestVersion(
        releaseClass: ReleaseClass,
        currentVersion: String = currentAniBuildConfig.versionName,
    ): NewVersion? {
        require(serverUrls.isNotEmpty()) { "serverUrls must not be empty" }
        HttpClient(getPlatformKtorEngine()) {
            expectSuccess = true
        }.use { client ->
            withExceptionCollector {
                for (baseUrl in serverUrls) {
                    try {
                        return client.getVersionFromAniServer(baseUrl, currentVersion, releaseClass).also {
                            logger.info { "Got latest version from $baseUrl: ${it?.name}" }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        collect(e)
                    }
                }
                val finalException = getLast()!!
                if (finalException !is IOException) {
                    logger.error(finalException) { "Failed to get latest version" }
                }
                throwLast()
            }
        }
    }

    private suspend fun HttpClient.getVersionFromAniServer(
        baseUrl: String,
        currentVersion: String = currentAniBuildConfig.versionName,
        releaseClass: ReleaseClass,
    ): NewVersion? {
//        val versions = get(baseUrl) {
//            url {
//                appendPathSegments("v1/updates/incremental")
//            }
//            val platform = currentPlatform
//            parameter("clientVersion", currentAniBuildConfig.versionName)
//            parameter("clientArch", platform.arch.displayName)
//            parameter("releaseClass", "beta")
//        }.bodyAsChannel().toInputStream().use {
//            json.decodeFromStream(UpdatesIncrementalResponse.serializer(), it)
//        }.versions
//
//        val newestVersion = versions.lastOrNull() ?: return null
        val updates = get(baseUrl) {
            url {
                appendPathSegments("v1/updates/incremental/details")
            }
            val platform = currentPlatform()
            parameter("clientVersion", currentAniBuildConfig.versionName)
            parameter("clientPlatform", platform.updateClientPlatform())
            parameter("clientArch", platform.arch.displayName)
            parameter("releaseClass", releaseClass.name)
        }.bodyAsText().let {
            json.decodeFromString(ReleaseUpdatesDetailedResponse.serializer(), it)
        }.updates

        if (updates.isEmpty()) {
            return null
        }

        return updates.last().let { latest ->
            NewVersion(
                name = latest.version,
                changelogs = updates.asReversed().take(10).filter { it.version != currentVersion }.map {
                    Changelog(it.version, formatTime(it.publishTime), it.description)
                },
                downloadUrlAlternatives = latest.downloadUrlAlternatives,
                publishedAt = formatTime(latest.publishTime),
            )
        }
    }

    companion object {
        private val logger = logger<UpdateChecker>()

        /**
         * 上游的版本服务器只提供上游的安装包, 安装后会替换掉本仓库的版本, 因此默认没有版本服务器.
         * 新版本由用户从 [me.him188.ani.app.ui.settings.tabs.AniHelperDestination.RELEASES] 下载.
         */
        val DEFAULT_SERVER_URLS: List<String> = emptyList()
        private val json = Json {
            ignoreUnknownKeys = true
        }

        private suspend fun formatTime(
            seconds: Long,
        ): String = kotlin.runCatching { TimeFormatter(strings = getTimeFormatterStrings()).format(seconds * 1000) }.getOrElse { seconds.toString() }
    }
}

internal fun Platform.updateClientPlatform(): String =
    if (isAndroidTv()) "androidtv" else name.lowercase()
