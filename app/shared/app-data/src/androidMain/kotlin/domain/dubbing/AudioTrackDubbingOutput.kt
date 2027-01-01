/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

/**
 * 用 [AudioTrack] 播放合成的语音. 每句使用一个静态缓冲的 [AudioTrack], 整句一次写入.
 */
class AudioTrackDubbingOutput : DubbingAudioOutput {
    private var track: AudioTrack? = null
    private var frameCount = 0

    override fun play(speech: SynthesizedSpeech, speed: Float) {
        stop()
        if (speech.samples.isEmpty()) return
        val track = try {
            createTrack(speech)
        } catch (e: UnsupportedOperationException) {
            throw DubbingException(DubbingFailure.OUTPUT, "Failed to create AudioTrack", e)
        }
        track.write(speech.samples, 0, speech.samples.size)
        if (speed != 1f) track.playbackParams = track.playbackParams.setSpeed(speed)
        track.play()
        this.track = track
        frameCount = speech.samples.size
    }

    private fun createTrack(speech: SynthesizedSpeech): AudioTrack =
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(speech.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(speech.samples.size * Short.SIZE_BYTES)
            .build()

    override fun pause() {
        track?.pause()
    }

    override fun resume() {
        track?.play()
    }

    override fun stop() {
        track?.release()
        track = null
    }

    override val isFinished: Boolean
        get() = track.let { it == null || it.playbackHeadPosition >= frameCount }

    override fun close() {
        stop()
    }
}
