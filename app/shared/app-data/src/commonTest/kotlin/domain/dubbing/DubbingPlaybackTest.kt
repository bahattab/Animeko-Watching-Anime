/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlin.test.Test
import kotlin.test.assertEquals

class DubbingPlaybackTest {
    private val output = FakeDubbingAudioOutput()
    private val ducking = mutableListOf<Boolean>()
    private val playback = DubbingPlayback(output) { ducking += it }

    private fun update(position: Long, isPlaying: Boolean = true) = playback.update(position, isPlaying, 1f)

    @Test
    fun `plays each line once when its time comes`() {
        val first = line(1000, 2000)
        val second = line(3000, 4000)
        playback.add(first)
        playback.add(second)

        update(500)
        assertEquals(emptyList(), output.played)
        update(1000)
        update(1100)
        assertEquals(listOf(first.speech), output.played)
        output.isFinished = true
        update(3010)
        assertEquals(listOf(first.speech, second.speech), output.played)
    }

    @Test
    fun `lowers the original until both voices have finished`() {
        playback.add(line(1000, 2000))
        update(500)
        assertEquals(emptyList(), ducking)
        update(900)
        assertEquals(listOf(true), ducking)
        update(1000)
        output.isFinished = true
        update(1900)
        assertEquals(listOf(true), ducking)
        update(2000)
        assertEquals(listOf(true, false), ducking)
    }

    @Test
    fun `waits for the previous line and skips lines that are too late`() {
        val long = line(1000, 2000)
        val late = line(2500, 3000)
        val onTime = line(6000, 7000)
        listOf(long, late, onTime).forEach(playback::add)
        update(1000)
        update(5500)
        assertEquals(listOf(long.speech), output.played)
        output.isFinished = true
        update(6000)
        assertEquals(listOf(long.speech, onTime.speech), output.played)
    }

    @Test
    fun `counts consecutive lines that were generated too late`() {
        update(10_000)
        playback.add(line(1000, 2000))
        playback.add(line(3000, 4000))
        update(10_050)
        assertEquals(2, playback.consecutiveMissedLines)
        assertEquals(emptyList(), output.played)
        playback.add(line(10_100, 11_000))
        update(10_100)
        assertEquals(0, playback.consecutiveMissedLines)
    }

    @Test
    fun `pauses and resumes with the video`() {
        playback.add(line(1000, 2000))
        update(1000)
        update(1100, isPlaying = false)
        update(1100, isPlaying = false)
        update(1100)
        assertEquals(listOf("play", "pause", "resume"), output.calls)
    }

    @Test
    fun `plays a line again after seeking back`() {
        val line = line(1000, 2000)
        playback.add(line)
        update(1000)
        output.isFinished = true
        update(5000)
        playback.onSeek(500)
        update(500)
        update(1000)
        assertEquals(listOf(line.speech, line.speech), output.played)
    }

    @Test
    fun `seeking stops the current line and restores the original`() {
        playback.add(line(1000, 2000))
        update(1000)
        playback.onSeek(50_000)
        update(50_000)
        assertEquals(listOf("play", "stop"), output.calls)
        assertEquals(listOf(true, false), ducking)
    }
}

internal fun line(start: Long, end: Long) =
    DubbedLine(start, end, "text", SynthesizedSpeech(ShortArray(0), 44100))

internal class FakeDubbingAudioOutput : DubbingAudioOutput {
    val played = mutableListOf<SynthesizedSpeech>()
    val calls = mutableListOf<String>()
    override var isFinished = true

    override fun play(speech: SynthesizedSpeech, speed: Float) {
        played += speech
        calls += "play"
        isFinished = false
    }

    override fun pause() {
        calls += "pause"
    }

    override fun resume() {
        calls += "resume"
    }

    override fun stop() {
        calls += "stop"
        isFinished = true
    }

    override fun close() {
        calls += "close"
    }
}
