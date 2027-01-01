/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import java.util.concurrent.Executors
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/**
 * 用 Java Sound 在系统默认的播放设备上播放合成的语音.
 *
 * 打开设备和写入声音都会阻塞, 因此在单独的线程进行. 每句重新打开设备, 用户切换默认设备后从下一句开始生效.
 *
 * @param openLine 打开默认设备, 返回的 [SourceDataLine] 还没有开始播放.
 */
class JavaSoundDubbingOutput(
    private val openLine: (AudioFormat) -> SourceDataLine = ::openDefaultLine,
) : DubbingAudioOutput {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "live-dubbing-output").apply { isDaemon = true }
    }
    private var current: Playback? = null

    override fun play(speech: SynthesizedSpeech, speed: Float) {
        stop()
        val playback = Playback(speech, speed)
        current = playback
        executor.execute(playback)
    }

    override fun pause() {
        current?.setPaused(true)
    }

    override fun resume() {
        current?.setPaused(false)
    }

    override fun stop() {
        current?.stop()
        current = null
    }

    override val isFinished: Boolean
        get() {
            val playback = current ?: return true
            playback.failure?.let { throw DubbingException(DubbingFailure.OUTPUT, "Failed to play speech", it) }
            return playback.isFinished
        }

    override fun close() {
        stop()
        executor.shutdown()
    }

    private inner class Playback(private val speech: SynthesizedSpeech, private val speed: Float) : Runnable {
        private val lock = Object()
        private var isPaused = false
        private var isStopped = false

        @Volatile
        var isFinished = false
            private set

        @Volatile
        var failure: Exception? = null
            private set

        fun setPaused(value: Boolean) = synchronized(lock) {
            isPaused = value
            lock.notifyAll()
        }

        fun stop() = synchronized(lock) {
            isStopped = true
            lock.notifyAll()
        }

        override fun run() {
            try {
                if (!synchronized(lock) { isStopped }) write()
            } catch (e: Exception) {
                failure = e
            } finally {
                isFinished = true
            }
        }

        private fun write() {
            val bytes = stretchSpeech(speech.samples, speech.sampleRate, speed).toStereoBytes()
            val format = AudioFormat(speech.sampleRate.toFloat(), 16, CHANNELS, true, false)
            val chunkSize = speech.sampleRate * CHUNK_MILLIS / 1000 * format.frameSize
            openLine(format).use { line ->
                line.start()
                var offset = 0
                while (offset < bytes.size) {
                    if (!awaitResumed(line)) {
                        line.stop()
                        line.flush()
                        return
                    }
                    val size = minOf(chunkSize, bytes.size - offset)
                    line.write(bytes, offset, size)
                    offset += size
                }
                line.drain()
            }
        }

        /** 暂停时等待. 返回 `false` 表示不再播放. */
        private fun awaitResumed(line: SourceDataLine): Boolean = synchronized(lock) {
            if (isPaused && !isStopped) {
                line.stop()
                while (isPaused && !isStopped) lock.wait()
                if (!isStopped) line.start()
            }
            !isStopped
        }
    }

    private companion object {
        /** 所有设备都支持双声道, 单声道不一定. */
        const val CHANNELS = 2

        /** 暂停和停止最多延迟一块. */
        const val CHUNK_MILLIS = 20
        const val BUFFER_MILLIS = 100

        fun openDefaultLine(format: AudioFormat): SourceDataLine =
            AudioSystem.getSourceDataLine(format).apply {
                open(format, format.sampleRate.toInt() * BUFFER_MILLIS / 1000 * format.frameSize)
            }

        fun ShortArray.toStereoBytes(): ByteArray {
            val bytes = ByteArray(size * CHANNELS * Short.SIZE_BYTES)
            forEachIndexed { index, sample ->
                val low = sample.toByte()
                val high = (sample.toInt() shr 8).toByte()
                val offset = index * 4
                bytes[offset] = low
                bytes[offset + 1] = high
                bytes[offset + 2] = low
                bytes[offset + 3] = high
            }
            return bytes
        }
    }
}
