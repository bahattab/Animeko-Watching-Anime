/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.him188.ani.utils.coroutines.IO_
import me.him188.ani.utils.io.DigestAlgorithm
import me.him188.ani.utils.io.SystemPath
import me.him188.ani.utils.io.bufferedSink
import me.him188.ani.utils.io.bufferedSource
import me.him188.ani.utils.io.createDirectories
import me.him188.ani.utils.io.delete
import me.him188.ani.utils.io.deleteRecursively
import me.him188.ani.utils.io.exists
import me.him188.ani.utils.io.length
import me.him188.ani.utils.io.moveTo
import me.him188.ani.utils.io.readAndDigest
import me.him188.ani.utils.io.resolve
import me.him188.ani.utils.ktor.ScopedHttpClient
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import kotlin.coroutines.CoroutineContext

sealed interface DubbingModelState {
    /** 正在检查本地文件. */
    data object Checking : DubbingModelState

    /** 没有下载, 或没有下载完. */
    data object NotDownloaded : DubbingModelState

    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : DubbingModelState {
        val progress: Float get() = if (totalBytes == 0L) 0f else downloadedBytes.toFloat() / totalBytes
    }

    /** 下载失败. 已经下载的部分保留, 再次下载时从中断的地方继续. */
    data object Failed : DubbingModelState

    data object Ready : DubbingModelState
}

/**
 * 下载和删除配音的模型文件.
 *
 * 文件先写入 `.part`, 校验通过后才改为正式的名字, 所以有正式名字且大小正确的文件就是完整的.
 *
 * @param directory 专用于模型文件的目录.
 */
class DubbingModelManager(
    val directory: SystemPath,
    private val client: ScopedHttpClient,
    private val backgroundScope: CoroutineScope,
    private val files: List<DubbingModelFile> = DubbingModels.files,
    private val ioDispatcher: CoroutineContext = Dispatchers.IO_,
) {
    private val _state = MutableStateFlow<DubbingModelState>(DubbingModelState.Checking)
    val state: StateFlow<DubbingModelState> = _state.asStateFlow()

    val totalSize: Long = files.sumOf { it.size }

    /** 下载和删除依次进行. */
    private val mutex = Mutex()
    private var downloadJob: Job? = null

    init {
        backgroundScope.launch(ioDispatcher) {
            mutex.withLock {
                _state.compareAndSet(DubbingModelState.Checking, settledState())
            }
        }
    }

    fun startDownload() {
        if (downloadJob?.isActive == true || _state.value == DubbingModelState.Ready) return
        downloadJob = backgroundScope.launch(ioDispatcher) {
            mutex.withLock { download() }
        }
    }

    /** 等待正在进行的下载结束, 不论成功与否. */
    internal suspend fun awaitDownload() {
        downloadJob?.join()
    }

    /** 已经保存到磁盘的字节数, 包括没有下载完的文件. */
    internal suspend fun storedBytes(): Long = withContext(ioDispatcher) {
        files.sumOf { file ->
            listOf(file.name, file.name + ".part").map(directory::resolve).filter { it.exists() }.sumOf { it.length() }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    suspend fun delete() {
        downloadJob?.cancelAndJoin()
        withContext(ioDispatcher) {
            mutex.withLock {
                if (directory.exists()) directory.deleteRecursively()
                _state.value = DubbingModelState.NotDownloaded
            }
        }
    }

    private fun settledState(): DubbingModelState =
        if (files.all(::isComplete)) DubbingModelState.Ready else DubbingModelState.NotDownloaded

    private fun isComplete(file: DubbingModelFile): Boolean {
        val path = directory.resolve(file.name)
        return path.exists() && path.length() == file.size
    }

    private suspend fun download() {
        try {
            directory.createDirectories()
            var finishedBytes = 0L
            for (file in files) {
                if (!isComplete(file)) {
                    downloadFile(file) { _state.value = DubbingModelState.Downloading(finishedBytes + it, totalSize) }
                }
                finishedBytes += file.size
            }
            _state.value = DubbingModelState.Ready
            logger.info { "Dubbing models are ready in $directory" }
        } catch (e: CancellationException) {
            _state.value = DubbingModelState.NotDownloaded
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Failed to download dubbing models" }
            _state.value = DubbingModelState.Failed
        }
    }

    private suspend fun downloadFile(file: DubbingModelFile, onProgress: (Long) -> Unit) {
        val part = directory.resolve(file.name + ".part")
        if (part.exists() && part.length() > file.size) part.delete()
        val existing = if (part.exists()) part.length() else 0L
        onProgress(existing)
        if (existing < file.size) {
            client.use {
                prepareGet(file.url) {
                    expectSuccess = false
                    timeout { requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS }
                    if (existing > 0) header(HttpHeaders.Range, "bytes=$existing-")
                }.execute { response ->
                    check(response.status.isSuccess()) { "Unexpected status ${response.status} for ${file.url}" }
                    val append = response.status == HttpStatusCode.PartialContent
                    var written = if (append) existing else 0L
                    val channel = response.bodyAsChannel()
                    val buffer = ByteArray(BUFFER_SIZE)
                    part.bufferedSink(append).use { sink ->
                        while (true) {
                            val read = channel.readAvailable(buffer, 0, buffer.size)
                            if (read < 0) break
                            written += read
                            check(written <= file.size) { "${file.name} is larger than expected" }
                            sink.write(buffer, 0, read)
                            onProgress(written)
                        }
                    }
                }
            }
        }
        val digest = part.bufferedSource().use { it.readAndDigest(DigestAlgorithm.SHA256) }.toHexString()
        if (digest != file.sha256) {
            val length = part.length()
            // 没有下载完的文件留着继续下载; 已经下载完但内容不对的文件只能重新下载
            if (length >= file.size) part.delete()
            error("Checksum mismatch for ${file.name}: $digest, $length bytes")
        }
        part.moveTo(directory.resolve(file.name))
    }

    private companion object {
        private val logger = logger<DubbingModelManager>()
        const val BUFFER_SIZE = 64 * 1024
    }
}
