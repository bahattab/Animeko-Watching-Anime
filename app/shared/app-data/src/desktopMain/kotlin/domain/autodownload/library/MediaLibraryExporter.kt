/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.library

import androidx.datastore.core.DataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.preference.MediaLibrarySettings
import me.him188.ani.app.data.models.subject.SubjectCollectionInfo
import me.him188.ani.app.domain.media.cache.MediaCache
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.datasources.api.MediaCacheMetadata
import me.him188.ani.datasources.api.topic.ResourceLocation
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension
import kotlin.time.Duration.Companion.seconds

/**
 * 把一个完成的下载整理到媒体库. 同一时间只整理一个.
 */
internal class MediaLibraryExporter(
    private val records: DataStore<MediaLibraryRecords>,
    private val loadSubject: suspend (subjectId: Int) -> SubjectCollectionInfo,
    private val downloadImage: suspend (url: String) -> ByteArray?,
    private val findSubtitles: suspend (MediaCache, video: Path) -> List<Path> = ::findSubtitleFiles,
    private val ioContext: CoroutineContext = Dispatchers.IO,
) {
    private val lock = Mutex()

    /**
     * @param settings 其中的目录必须已经存在
     */
    suspend fun export(cache: MediaCache, settings: MediaLibrarySettings): MediaLibraryExportStatus = lock.withLock {
        withContext(ioContext) {
            try {
                exportImpl(cache, settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "Failed to organize ${cache.cacheId}" }
                MediaLibraryExportStatus.FAILED
            }
        }
    }

    private suspend fun exportImpl(cache: MediaCache, settings: MediaLibrarySettings): MediaLibraryExportStatus {
        val location = cache.getCachedMedia().download as? ResourceLocation.LocalFile
        val video = location?.let { Path.of(it.filePath) }
        if (video == null || !Files.isRegularFile(video) || video.extension.lowercase() !in MEDIA_LIBRARY_VIDEO_EXTENSIONS) {
            logger.warn { "Skipped ${cache.cacheId}: not a single video file" }
            return MediaLibraryExportStatus.SKIPPED
        }

        val subjectId = cache.metadata.subjectId.toInt()
        val episodeId = cache.metadata.episodeId.toInt()
        val subject = loadSubjectOrThrow(subjectId)
        val episode = subject.episodes.firstOrNull { it.episodeId == episodeId }?.episodeInfo
            ?: cache.metadata.toEpisodeInfo(episodeId)
        val show = mediaLibraryShow(subject)
        val number = mediaLibraryEpisodeNumber(episode, show.season, subject.relations.splitSeason)
        if (number == null) {
            logger.warn { "Skipped ${cache.cacheId}: episode ${episode.sort} has no place in a media library" }
            return MediaLibraryExportStatus.SKIPPED
        }

        val files = MediaLibraryFiles(Path.of(settings.directory), records)
        val path = mediaLibraryEpisodePath(show.title, findFirstSeasonYear(subject, show), number)
        fun episodeFile(suffix: String) = files.resolve(path.showFolder, path.seasonFolder, path.fileStem + suffix)

        val status = files.place(
            video, episodeFile(".${video.extension.lowercase()}"), subjectId, episodeId, releaseId = cache.cacheId,
        )
        if (status == MediaLibraryExportStatus.CONFLICT) return status

        // 视频已经可以观看, 附属文件失败不影响结果
        runLogged("subtitles") {
            val used = mutableSetOf<String>()
            for (subtitle in findSubtitles(cache, video).sorted()) {
                val suffix = subtitleSuffix(subtitle.fileName.toString(), video.nameWithoutExtension) ?: continue
                val unique = generateSequence(1) { it + 1 }
                    .map { if (it == 1) suffix else suffix.substringBeforeLast('.') + ".$it." + suffix.substringAfterLast('.') }
                    .first { used.add(it) }
                files.place(subtitle, episodeFile(unique), subjectId, episodeId, releaseId = cache.cacheId)
            }
        }
        val nfo = episodeFile(".nfo")
        runLogged("replaced files") {
            files.removeReplaced(subjectId, episodeId, releaseId = cache.cacheId) { it == nfo }
        }
        if (settings.writeNfo) {
            runLogged("NFO") {
                files.writeGenerated(
                    files.resolve(path.showFolder, "tvshow.nfo"),
                    tvShowNfo(show, subject.subjectInfo).encodeToByteArray(),
                    subjectId, episodeId = null,
                    // 各季共用一个文件, 以第一季的信息为准
                    canReplace = { it.subjectId == subjectId || show.season == 1 },
                )
                files.writeGenerated(nfo, episodeNfo(show, number, episode).encodeToByteArray(), subjectId, episodeId)
            }
            runLogged("poster") {
                val poster = files.resolve(path.showFolder, "poster.jpg")
                val url = subject.subjectInfo.imageLarge
                if (url.isNotEmpty() && !files.exists(poster)) {
                    val image = withTimeoutOrNull(NETWORK_TIMEOUT) { downloadImage(url) }
                    if (image != null && image.isJpeg()) files.writeGenerated(poster, image, subjectId, episodeId = null)
                }
            }
        }
        return status
    }

    private suspend fun loadSubjectOrThrow(subjectId: Int): SubjectCollectionInfo =
        withTimeoutOrNull(NETWORK_TIMEOUT) { loadSubject(subjectId) } ?: error("Timed out loading subject $subjectId")

    /**
     * 同一部作品的各季使用首季的年份, 才能放在同一个目录. 找不到首季时为 `null`.
     */
    private suspend fun findFirstSeasonYear(subject: SubjectCollectionInfo, show: MediaLibraryShow): Int? {
        fun SubjectCollectionInfo.year() = subjectInfo.airDate.takeIf { it.isValid }?.year?.takeIf { it > 0 }

        val firstPart = subject.relations.splitSeason?.parts?.first()?.subjectId
        if (show.season == 1) {
            val first = firstPart?.takeIf { it != subject.subjectId } ?: return subject.year()
            return loadRelated(first)?.year()
        }
        return subject.relations.seriesMainSubjectIds.asSequence()
            .filter { it != subject.subjectId }
            .toList()
            .firstNotNullOfOrNull { id ->
                val candidate = loadRelated(id)?.takeIf { it.relations.splitSeason?.selfIndex in setOf(null, 0) }
                candidate?.takeIf { mediaLibraryShow(it).let { other -> other.season == 1 && other.title == show.title } }
                    ?.year()
            }
    }

    private suspend fun loadRelated(subjectId: Int): SubjectCollectionInfo? = try {
        loadSubjectOrThrow(subjectId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(e) { "Failed to load related subject $subjectId" }
        null
    }

    private inline fun runLogged(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Failed to update $what" }
        }
    }

    private companion object {
        val NETWORK_TIMEOUT = 30.seconds
        val logger = logger<MediaLibraryExporter>()
    }
}

/**
 * 剧集类型被用户过滤时条目里没有这一集, 使用下载时保存的信息.
 */
private fun MediaCacheMetadata.toEpisodeInfo(episodeId: Int): EpisodeInfo {
    val sort = episodeSort
    return EpisodeInfo(
        episodeId = episodeId,
        type = when (sort) {
            is EpisodeSort.Normal -> EpisodeType.MainStory
            is EpisodeSort.Special -> sort.type
            is EpisodeSort.Unknown -> null
        },
        nameCn = episodeName,
        sort = sort,
        ep = episodeEp,
    )
}

private fun ByteArray.isJpeg() =
    size > 3 && this[0] == 0xFF.toByte() && this[1] == 0xD8.toByte() && this[2] == 0xFF.toByte()
