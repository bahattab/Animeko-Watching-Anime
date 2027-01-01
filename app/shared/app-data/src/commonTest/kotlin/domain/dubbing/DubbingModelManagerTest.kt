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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.bytestring.ByteString
import me.him188.ani.utils.io.DigestAlgorithm
import me.him188.ani.utils.io.SystemPaths
import me.him188.ani.utils.io.createDirectories
import me.him188.ani.utils.io.createTempDirectory
import me.him188.ani.utils.io.deleteRecursively
import me.him188.ani.utils.io.digest
import me.him188.ani.utils.io.exists
import me.him188.ani.utils.io.readBytes
import me.him188.ani.utils.io.resolve
import me.him188.ani.utils.io.writeBytes
import me.him188.ani.utils.ktor.asScopedHttpClient
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DubbingModelManagerTest {
    private val root = SystemPaths.createTempDirectory("dubbing-models-test")
    private val directory = root.resolve("models")
    private val contents = mapOf("a.onnx" to ByteArray(200_000) { it.toByte() }, "b.json" to "{}".encodeToByteArray())
    private val files = contents.map { (name, bytes) ->
        DubbingModelFile(
            name, "https://example.com/$name", bytes.size.toLong(),
            ByteString(bytes).digest(DigestAlgorithm.SHA256).toHexString(),
        )
    }
    private val requestedRanges = mutableListOf<String?>()

    /** 源站返回的内容, 默认与 [contents] 相同. */
    private val served = contents.toMutableMap()
    private var isOnline = true

    @AfterTest
    fun cleanup() {
        root.deleteRecursively()
    }

    private fun TestScope.manager(): DubbingModelManager {
        val engine = MockEngine { request ->
            if (!isOnline) return@MockEngine respondError(HttpStatusCode.TooManyRequests)
            val bytes = served.getValue(request.url.encodedPath.removePrefix("/"))
            val range = request.headers[HttpHeaders.Range]
            requestedRanges += range
            if (range == null) return@MockEngine respond(bytes)
            val start = range.removePrefix("bytes=").removeSuffix("-").toInt()
            respond(bytes.copyOfRange(start, bytes.size), HttpStatusCode.PartialContent)
        }
        val client = HttpClient(engine) { install(HttpTimeout) }
        return DubbingModelManager(
            directory, client.asScopedHttpClient(), backgroundScope, files,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
    }

    private suspend fun DubbingModelManager.download(): DubbingModelState {
        startDownload()
        awaitDownload()
        return state.value
    }

    @Test
    fun `downloads every file and remembers it`() = runTest {
        val manager = manager()
        assertEquals(DubbingModelState.NotDownloaded, manager.state.value)
        assertEquals(DubbingModelState.Ready, manager.download())
        contents.forEach { (name, bytes) -> assertContentEquals(bytes, directory.resolve(name).readBytes()) }
        assertEquals(DubbingModelState.Ready, manager().state.value)
    }

    @Test
    fun `continues an interrupted download`() = runTest {
        directory.createDirectories()
        directory.resolve("a.onnx.part").writeBytes(contents.getValue("a.onnx").copyOf(150_000))
        assertEquals(DubbingModelState.Ready, manager().download())
        assertEquals(listOf("bytes=150000-", null), requestedRanges)
        assertContentEquals(contents.getValue("a.onnx"), directory.resolve("a.onnx").readBytes())
    }

    @Test
    fun `rejects content that does not match the checksum`() = runTest {
        served["a.onnx"] = ByteArray(200_000)
        val manager = manager()
        assertEquals(DubbingModelState.Failed, manager.download())
        assertFalse(directory.resolve("a.onnx").exists())
        assertFalse(directory.resolve("a.onnx.part").exists())

        served["a.onnx"] = contents.getValue("a.onnx")
        assertEquals(DubbingModelState.Ready, manager.download())
    }

    @Test
    fun `can try again after the server refused`() = runTest {
        isOnline = false
        val manager = manager()
        assertEquals(DubbingModelState.Failed, manager.download())
        isOnline = true
        assertEquals(DubbingModelState.Ready, manager.download())
    }

    @Test
    fun `deletes the files`() = runTest {
        val manager = manager()
        manager.download()
        manager.delete()
        assertEquals(DubbingModelState.NotDownloaded, manager.state.value)
        assertFalse(directory.exists())
    }

    @Test
    fun `published files have distinct names and pinned content`() {
        assertEquals(DubbingModels.files.size, DubbingModels.files.map { it.name }.toSet().size)
        assertTrue(DubbingModels.files.all { it.sha256.length == 64 && it.size > 0 && it.url.startsWith("https://") })
    }
}
