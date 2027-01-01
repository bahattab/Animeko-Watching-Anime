/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.him188.ani.app.domain.cast.CastMediaPublisher
import me.him188.ani.app.domain.cast.transcode.CastFFmpeg
import me.him188.ani.app.domain.cast.transcode.FFmpegLogBuffer
import me.him188.ani.app.domain.media.player.data.AniSystemFileMediaData
import me.him188.ani.utils.coroutines.IO_
import me.him188.ani.utils.io.SystemPath
import me.him188.ani.utils.io.absolutePath
import me.him188.ani.utils.io.deleteRecursively
import me.him188.ani.utils.io.exists
import me.him188.ani.utils.io.readBytes
import me.him188.ani.utils.io.resolve
import org.openani.mediamp.source.MediaData
import org.openani.mediamp.source.SeekableInputMediaData
import kotlin.coroutines.CoroutineContext

/**
 * 在播放位置之前提前读取媒体的声音.
 */
internal interface DubbingAudioSource : AutoCloseable {
    /**
     * @return 从 [startMillis] 起最多 [durationMillis] 的声音, 格式见 [SpeechDetector.accept]. 位置超出媒体结尾时为空.
     */
    suspend fun read(startMillis: Long, durationMillis: Long): FloatArray
}

/**
 * 用应用内置的 FFmpeg 读取声音.
 *
 * FFmpeg 读的是回环地址上的一个转发, 请求头和代理设置由应用处理, 见 [CastMediaPublisher].
 * 应用内的 FFmpeg 同一时刻只能执行一条命令, 所以每次只读一小段, 不长时间占用它.
 *
 * @param directory 存放临时文件的专用目录, [close] 时删除.
 */
internal class FFmpegDubbingAudioSource(
    private val ffmpeg: CastFFmpeg,
    private val media: CastMediaPublisher.FFmpegMedia,
    private val directory: SystemPath,
    private val ioDispatcher: CoroutineContext = Dispatchers.IO_,
) : DubbingAudioSource {
    override suspend fun read(startMillis: Long, durationMillis: Long): FloatArray = withContext(ioDispatcher) {
        val output = directory.resolve("audio.mp4")
        val log = FFmpegLogBuffer(capacity = 50)
        val exitCode = ffmpeg.execute(
            listOf("-hide_banner", "-nostdin", "-y", "-ss", seconds(startMillis), "-t", seconds(durationMillis)) +
                    media.input.options +
                    listOf(
                        "-i", media.input.uri,
                        "-map", "0:a:0", "-ac", "1", "-ar", DUBBING_SAMPLE_RATE.toString(),
                        // 应用内的 FFmpeg 没有裸 PCM 的封装格式. MP4 里只有一条音轨时, mdat 的内容就是连续的采样
                        "-c:a", "pcm_s16le", "-f", "mp4", output.absolutePath,
                    ),
            log::add,
        )
        if (exitCode != 0 || !output.exists()) {
            throw DubbingException(
                DubbingFailure.MEDIA,
                "FFmpeg cannot read the audio (exit code $exitCode): " + log.drain().takeLast(5).joinToString(" | "),
            )
        }
        Mp4PcmReader.read(output.readBytes())
    }

    override fun close() {
        media.resource.close()
        runCatching { directory.deleteRecursively() }
    }

    class Factory(
        private val ffmpeg: CastFFmpeg,
        private val publisher: CastMediaPublisher,
        private val createDirectory: () -> SystemPath,
    ) {
        suspend fun open(data: MediaData): DubbingAudioSource {
            if (data is SeekableInputMediaData && data !is AniSystemFileMediaData) {
                // 这种媒体 (正在下载的 BT) 同时只能打开一次, 播放器已经打开了它
                throw DubbingException(DubbingFailure.MEDIA, "The media can only be opened once")
            }
            return FFmpegDubbingAudioSource(ffmpeg, publisher.publishToFFmpeg(data), createDirectory())
        }
    }

    private companion object {
        fun seconds(millis: Long): String = "${millis / 1000}.${(millis % 1000).toString().padStart(3, '0')}"
    }
}

/**
 * 从只有一条 16 位 PCM 音轨的 MP4 中取出采样.
 */
internal object Mp4PcmReader {
    fun read(bytes: ByteArray): FloatArray {
        var position = 0
        while (position + 8 <= bytes.size) {
            var size = bytes.uint32(position)
            val type = bytes.decodeToString(position + 4, position + 8)
            var headerSize = 8
            if (size == 1L) {
                size = (bytes.uint32(position + 8) shl 32) or bytes.uint32(position + 12)
                headerSize = 16
            }
            if (type == "mdat") {
                val start = position + headerSize
                val end = if (size == 0L) bytes.size else minOf(position + size, bytes.size.toLong()).toInt()
                return FloatArray((end - start) / 2) { i ->
                    val low = bytes[start + i * 2].toInt() and 0xff
                    val high = bytes[start + i * 2 + 1].toInt()
                    ((high shl 8) or low) / 32768f
                }
            }
            if (size < headerSize) break
            position += size.toInt()
        }
        return FloatArray(0)
    }

    private fun ByteArray.uint32(offset: Int): Long =
        (0 until 4).fold(0L) { value, i -> (value shl 8) or (this[offset + i].toLong() and 0xff) }
}
