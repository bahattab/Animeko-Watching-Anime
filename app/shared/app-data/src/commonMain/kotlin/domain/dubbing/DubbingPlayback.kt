/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

/**
 * 播放合成的语音. 同一时刻只播放一句.
 */
interface DubbingAudioOutput : AutoCloseable {
    /**
     * 从头播放 [speech], 取代正在播放的语音.
     *
     * @param speed 播放速度, 与视频的倍速一致.
     */
    fun play(speech: SynthesizedSpeech, speed: Float)

    fun pause()

    fun resume()

    fun stop()

    /** 最近一次 [play] 的语音是否已经播完. */
    val isFinished: Boolean
}

/**
 * 按播放位置播放生成好的配音. 所有方法都在同一个线程调用.
 *
 * @param setDucked 是否应当压低原声. 只在变化时调用.
 */
internal class DubbingPlayback(
    private val output: DubbingAudioOutput,
    private val setDucked: (Boolean) -> Unit,
) {
    private val lines = ArrayDeque<DubbedLine>()
    private var current: DubbedLine? = null
    private var lastPlayed: DubbedLine? = null
    private var isPaused = false
    private var isDucked = false

    /** 起点在此之前的配音已经播过或者跳过了. */
    private var cursorMillis = Long.MIN_VALUE

    /** 连续多少句生成得太晚, 没有赶上播放. */
    var consecutiveMissedLines = 0
        private set

    /** @param line 起点不早于已经添加的各句. */
    fun add(line: DubbedLine) {
        lines.addLast(line)
    }

    /** 用户跳转到了 [positionMillis]. 已经生成的配音保留. */
    fun onSeek(positionMillis: Long) {
        stopCurrent()
        cursorMillis = positionMillis - LATE_TOLERANCE_MILLIS
        consecutiveMissedLines = 0
    }

    fun clear() {
        stopCurrent()
        lines.clear()
        cursorMillis = Long.MIN_VALUE
        consecutiveMissedLines = 0
    }

    fun update(positionMillis: Long, isPlaying: Boolean, speed: Float) {
        if (!isPlaying) {
            if (current != null && !isPaused) {
                isPaused = true
                output.pause()
            }
            return
        }
        if (isPaused) {
            isPaused = false
            output.resume()
        }
        if (current != null && output.isFinished) current = null
        if (current == null) startNext(positionMillis, speed)
        while (lines.isNotEmpty() && lines.first().endMillis < positionMillis - KEEP_MILLIS) lines.removeFirst()
        updateDucking(positionMillis)
    }

    private fun startNext(positionMillis: Long, speed: Float) {
        for (line in lines) {
            if (line.startMillis < cursorMillis) continue
            if (line.startMillis > positionMillis) return
            cursorMillis = line.startMillis + 1
            if (line.startMillis < positionMillis - LATE_TOLERANCE_MILLIS) {
                consecutiveMissedLines++
                continue
            }
            consecutiveMissedLines = 0
            current = line
            lastPlayed = line
            output.play(line.speech, speed)
            return
        }
    }

    private fun updateDucking(positionMillis: Long) {
        val played = lastPlayed
        val shouldDuck = current != null ||
                // 配音已经说完, 原声的同一句还没有
                played != null && positionMillis in played.startMillis until played.endMillis ||
                // 下一句马上开始
                lines.any { it.startMillis >= cursorMillis && positionMillis >= it.startMillis - DUCK_LEAD_MILLIS }
        if (shouldDuck != isDucked) {
            isDucked = shouldDuck
            setDucked(shouldDuck)
        }
    }

    private fun stopCurrent() {
        if (current != null) output.stop()
        current = null
        lastPlayed = null
        isPaused = false
        if (isDucked) {
            isDucked = false
            setDucked(false)
        }
    }

    companion object {
        /** 晚于对白开始超过这个时间的配音不再播放, 否则会与画面脱节. */
        internal const val LATE_TOLERANCE_MILLIS = 2_500L

        /** 播过的配音保留一会, 供向后跳转. */
        internal const val KEEP_MILLIS = 30_000L
        private const val DUCK_LEAD_MILLIS = 150L
    }
}
