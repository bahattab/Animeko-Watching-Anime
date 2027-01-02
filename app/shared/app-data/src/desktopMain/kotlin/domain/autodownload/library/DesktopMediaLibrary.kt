/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.him188.ani.app.data.models.preference.MediaLibraryServer
import me.him188.ani.app.data.models.preference.MediaLibrarySettings
import me.him188.ani.app.domain.autodownload.EpisodeAutomation
import me.him188.ani.app.domain.autodownload.EpisodeEvent
import me.him188.ani.app.domain.media.cache.MediaCache
import me.him188.ani.app.domain.media.cache.MediaCacheState
import me.him188.ani.utils.logging.error
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.seconds

/**
 * 在 [run] 期间工作: 整理刚下载完的剧集和 [organizeAll] 请求的全部剧集, 有新文件后让媒体服务器扫描.
 *
 * @param downloadDirectory 应用保存下载的目录
 */
internal class DesktopMediaLibrary(
    private val settings: Flow<MediaLibrarySettings>,
    private val events: Flow<EpisodeEvent>,
    private val getCaches: suspend () -> List<MediaCache>,
    private val downloadDirectory: Path,
    private val exporter: MediaLibraryExporter,
    private val server: MediaServerClient,
    private val ioContext: CoroutineContext = Dispatchers.IO,
) : MediaLibrary, EpisodeAutomation {
    private val mutableOrganizeState = MutableStateFlow<MediaLibraryOrganizeState>(MediaLibraryOrganizeState.Idle)
    override val organizeState: StateFlow<MediaLibraryOrganizeState> = mutableOrganizeState.asStateFlow()

    private val organizeRequests = Channel<Unit>(Channel.CONFLATED)
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    override fun organizeAll() {
        val current = mutableOrganizeState.value
        if (current is MediaLibraryOrganizeState.Running) return
        if (mutableOrganizeState.compareAndSet(current, MediaLibraryOrganizeState.Running(0, 0))) {
            organizeRequests.trySend(Unit)
        }
    }

    override suspend fun checkDirectory(path: String): MediaLibraryDirectoryProblem? = withContext(ioContext) {
        val directory = try {
            Path.of(path)
        } catch (e: InvalidPathException) {
            return@withContext MediaLibraryDirectoryProblem.INVALID
        }
        when {
            path.isBlank() || !directory.isAbsolute -> MediaLibraryDirectoryProblem.INVALID
            // 不创建: 目录不存在可能是因为磁盘没有挂载
            !Files.isDirectory(directory) -> MediaLibraryDirectoryProblem.NOT_FOUND
            directory.resolvedRealPath().startsWith(downloadDirectory.resolvedRealPath()) ->
                MediaLibraryDirectoryProblem.INSIDE_DOWNLOADS

            !Files.isWritable(directory) -> MediaLibraryDirectoryProblem.NOT_WRITABLE
            else -> null
        }
    }

    private fun Path.resolvedRealPath(): Path =
        if (Files.exists(this)) toRealPath() else toAbsolutePath().normalize()

    override suspend fun testServer(server: MediaLibraryServer): MediaServerResult = this.server.test(server)

    override suspend fun run(): Unit = coroutineScope {
        launch { refreshServer() }
        launch {
            for (request in organizeRequests) organizeEverything()
        }
        // 整理可能比下载慢, 不能让事件总线丢弃后面的事件
        events.filterIsInstance<EpisodeEvent.Downloaded>().buffer(Channel.UNLIMITED).collect { event ->
            runLogged("Failed to organize a finished download") { onDownloaded(event) }
        }
    }

    private suspend fun onDownloaded(event: EpisodeEvent.Downloaded) {
        val settings = settings.first()
        if (!settings.enabled || settings.directory.isEmpty()) return
        checkDirectory(settings.directory)?.let {
            logger.warn { "Media library directory is unavailable: $it" }
            return
        }
        val episode = getCaches().filter {
            it.metadata.subjectId == event.subjectId.toString() && it.metadata.episodeId == event.episodeId.toString() &&
                    (it.cacheId == event.downloadId || it.isCompleted())
        }
        val status = exporter.export(episode.newest() ?: return, settings)
        logger.info { "Organized subject ${event.subjectId} episode ${event.episodeId}: $status" }
        if (status == MediaLibraryExportStatus.ADDED) refreshRequests.trySend(Unit)
    }

    private suspend fun organizeEverything() {
        var result = MediaLibraryOrganizeResult()
        var finalState: MediaLibraryOrganizeState? = null
        try {
            val settings = settings.first()
            val problem = checkDirectory(settings.directory)
            if (problem != null) {
                finalState = MediaLibraryOrganizeState.DirectoryUnavailable(problem)
                return
            }
            val episodes = getCaches().filter { it.isCompleted() }
                .groupBy { it.metadata.subjectId to it.metadata.episodeId }
                .values.mapNotNull { it.newest() }
            episodes.forEachIndexed { index, cache ->
                mutableOrganizeState.value = MediaLibraryOrganizeState.Running(index, episodes.size)
                result += exporter.export(cache, settings)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error(e) { "Failed to organize downloads" }
            result += MediaLibraryExportStatus.FAILED
        } finally {
            mutableOrganizeState.value = finalState ?: MediaLibraryOrganizeState.Finished(result)
            if (result.added > 0) refreshRequests.trySend(Unit)
        }
    }

    /**
     * 同一集有多个下载时只整理最新的一个, 通常是修正版.
     */
    private fun List<MediaCache>.newest(): MediaCache? = maxByOrNull { it.metadata.creationTime }

    private suspend fun MediaCache.isCompleted() = state.first() == MediaCacheState.COMPLETED

    private suspend fun refreshServer() {
        for (request in refreshRequests) {
            // 一批下载常常相继完成, 合并成一次扫描
            delay(REFRESH_DELAY)
            refreshRequests.tryReceive()
            runLogged("Failed to refresh the media server") {
                val server = settings.first().server?.takeIf { it.isComplete } ?: return@runLogged
                val result = this.server.refresh(server)
                logger.info { "Requested ${server.type} library scan: $result" }
            }
        }
    }

    private inline fun runLogged(message: String, block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error(e) { message }
        }
    }

    internal companion object {
        val REFRESH_DELAY = 30.seconds
        private val logger = logger<DesktopMediaLibrary>()
    }
}
