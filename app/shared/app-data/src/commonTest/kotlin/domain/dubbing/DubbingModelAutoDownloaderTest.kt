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
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.bytestring.ByteString
import me.him188.ani.utils.io.DigestAlgorithm
import me.him188.ani.utils.io.SystemPaths
import me.him188.ani.utils.io.createTempDirectory
import me.him188.ani.utils.io.deleteRecursively
import me.him188.ani.utils.io.digest
import me.him188.ani.utils.ktor.asScopedHttpClient
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class DubbingModelAutoDownloaderTest {
    private val root = SystemPaths.createTempDirectory("dubbing-auto-download-test")
    private val content = "model".encodeToByteArray()
    private val isWanted = MutableStateFlow(false)
    private val isMetered = MutableStateFlow(false)
    private var requests = 0
    private var isOnline = true

    /** 每个请求只收到一个字节就断开. */
    private var sendsOneByte = false

    /** 不为 `null` 时请求一直等到它完成. */
    private var gate: CompletableDeferred<Unit>? = null

    @AfterTest
    fun cleanup() {
        root.deleteRecursively()
    }

    private fun TestScope.create(): Pair<DubbingModelManager, DubbingModelAutoDownloader> {
        val client = HttpClient(
            MockEngine {
                requests++
                gate?.await()
                val start = it.headers[HttpHeaders.Range]?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
                when {
                    !isOnline -> respondError(HttpStatusCode.ServiceUnavailable)
                    sendsOneByte -> respond(content.copyOfRange(start, start + 1), HttpStatusCode.PartialContent)
                    else -> respond(content.copyOfRange(start, content.size), HttpStatusCode.PartialContent)
                }
            },
        ) { install(HttpTimeout) }
        val file = DubbingModelFile(
            "a", "https://example.com/a", content.size.toLong(),
            ByteString(content).digest(DigestAlgorithm.SHA256).toHexString(),
        )
        val models = DubbingModelManager(
            root, client.asScopedHttpClient(), backgroundScope, listOf(file),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        return models to DubbingModelAutoDownloader(models, isWanted, isMetered, backgroundScope)
    }

    /** 下载在 Ktor 自己的线程上进行, 这里等它真正结束. */
    private suspend fun TestScope.settle(models: DubbingModelManager) {
        testScheduler.runCurrent()
        models.awaitDownload()
        testScheduler.runCurrent()
    }

    @Test
    fun `downloads only after the user turns dubbing on`() = runTest {
        val (models, _) = create()
        settle(models)
        assertEquals(0, requests)
        isWanted.value = true
        settle(models)
        assertEquals(DubbingModelState.Ready, models.state.value)
    }

    @Test
    fun `waits for a network that is not metered`() = runTest {
        isMetered.value = true
        isWanted.value = true
        val (models, downloader) = create()
        settle(models)
        assertTrue(downloader.isWaitingForWifi.value)
        assertEquals(0, requests)
        isMetered.value = false
        settle(models)
        assertFalse(downloader.isWaitingForWifi.value)
        assertEquals(DubbingModelState.Ready, models.state.value)
    }

    @Test
    fun `uses a metered network when the user allows it`() = runTest {
        isMetered.value = true
        isWanted.value = true
        val (models, downloader) = create()
        settle(models)
        downloader.useMeteredNetwork()
        settle(models)
        assertEquals(DubbingModelState.Ready, models.state.value)
        assertFalse(downloader.isWaitingForWifi.value)
    }

    @Test
    fun `stops when the network becomes metered or the user cancels`() = runTest {
        gate = CompletableDeferred()
        isWanted.value = true
        val (models, downloader) = create()
        testScheduler.runCurrent()
        assertTrue(models.state.value is DubbingModelState.Downloading)
        isMetered.value = true
        settle(models)
        assertEquals(DubbingModelState.NotDownloaded, models.state.value)
        assertTrue(downloader.isWaitingForWifi.value)
        isMetered.value = false
        testScheduler.runCurrent()
        assertTrue(models.state.value is DubbingModelState.Downloading)
        isWanted.value = false
        settle(models)
        assertEquals(DubbingModelState.NotDownloaded, models.state.value)
    }

    @Test
    fun `keeps trying while the download makes progress`() = runTest {
        sendsOneByte = true
        isWanted.value = true
        val (models, _) = create()
        repeat(content.size) {
            settle(models)
            testScheduler.advanceTimeBy(16.seconds)
        }
        settle(models)
        assertEquals(DubbingModelState.Ready, models.state.value)
        assertEquals(content.size, requests)
    }

    @Test
    fun `tries again by itself a few times and then when asked`() = runTest {
        isOnline = false
        isWanted.value = true
        val (models, downloader) = create()
        repeat(20) {
            settle(models)
            testScheduler.advanceTimeBy(30.seconds)
        }
        testScheduler.advanceTimeBy(10.minutes)
        settle(models)
        assertEquals(4, requests)
        assertEquals(DubbingModelState.Failed, models.state.value)
        isOnline = true
        downloader.retry()
        settle(models)
        assertEquals(DubbingModelState.Ready, models.state.value)
    }
}
