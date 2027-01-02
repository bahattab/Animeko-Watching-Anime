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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.him188.ani.app.domain.media.cache.MediaCache
import me.him188.ani.app.domain.media.cache.engine.TorrentMediaCacheEngine
import me.him188.ani.app.torrent.api.files.FilePriority
import me.him188.ani.app.torrent.api.files.TorrentFileEntry
import me.him188.ani.utils.io.absolutePath
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 查找 [video] 的字幕文件: 与视频在同一目录的, 以及同一个种子里的.
 *
 * 应用只下载种子里的视频, 因此种子里的字幕需要在这里下载. 字幕很小, 在 [timeout] 内没有下载完的忽略.
 */
internal suspend fun findSubtitleFiles(
    cache: MediaCache,
    video: Path,
    timeout: Duration = 60.seconds,
): List<Path> {
    val stem = video.nameWithoutExtension
    val fromTorrent = mutableListOf<Path>()
    if (cache is TorrentMediaCacheEngine.TorrentMediaCache) {
        withTimeoutOrNull(timeout) {
            val session = cache.fileHandle.session.first() ?: return@withTimeoutOrNull
            for (entry in session.getFiles()) {
                if (subtitleSuffix(entry.fileName, stem) == null) continue
                entry.downloadOrNull()?.let { fromTorrent.add(it) }
            }
        }
    }
    val siblings = Files.list(video.parent).use { files ->
        files.filter { Files.isRegularFile(it) && subtitleSuffix(it.name, stem) != null }.toList()
    }
    // 种子正在写入的同目录字幕可能不完整, 名字相同时以确认下载完的为准
    return fromTorrent.ifEmpty { siblings }
}

private suspend fun TorrentFileEntry.downloadOrNull(): Path? = try {
    if (!fileStats.first().isDownloadFinished) {
        val handle = createHandle()
        try {
            handle.resume(FilePriority.HIGH)
            fileStats.first { it.isDownloadFinished }
        } finally {
            withContext(NonCancellable) { handle.close() }
        }
    }
    Path.of(resolveFile().absolutePath).takeIf { Files.isRegularFile(it) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    logger.warn(e) { "Failed to download subtitle $fileName" }
    null
}

private val logger = logger("MediaLibrarySubtitles")
