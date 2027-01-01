/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.coroutines.CoroutineContext

/**
 * 用 Silero VAD 模型把声音切成一句句对白.
 *
 * 安静超过 [END_SILENCE_WINDOWS] 视为一句结束. 连续说话时在 [SOFT_MAX_WINDOWS] 之后遇到短暂停顿就切开,
 * 到 [HARD_MAX_WINDOWS] 强制切开, 因为识别模型不能处理太长的声音.
 */
internal class SileroSpeechDetector(
    private val environment: OrtEnvironment,
    private val session: OrtSession,
    private val startMillis: Long,
    private val dispatcher: CoroutineContext,
) : SpeechDetector {
    private var h = FloatArray(STATE_SIZE)
    private var c = FloatArray(STATE_SIZE)
    private var pending = FloatArray(0)

    /** 正在说的句子, 不在说话时是最近的 [PADDING_WINDOWS] 个窗口. */
    private val windows = ArrayDeque<FloatArray>()
    private var nextWindow = 0L
    private var isSpeaking = false
    private var speechWindows = 0
    private var silentWindows = 0

    override suspend fun accept(samples: FloatArray): List<SpeechSegment> = withContext(dispatcher) {
        val all = pending + samples
        val result = mutableListOf<SpeechSegment>()
        var offset = 0
        while (offset + WINDOW_SIZE <= all.size) {
            process(all.copyOfRange(offset, offset + WINDOW_SIZE))?.let(result::add)
            offset += WINDOW_SIZE
        }
        pending = all.copyOfRange(offset, all.size)
        result
    }

    override suspend fun finish(): List<SpeechSegment> = withContext(dispatcher) {
        listOfNotNull(if (isSpeaking) endSegment() else null)
    }

    private fun process(window: FloatArray): SpeechSegment? {
        val probability = probability(window)
        windows.addLast(window)
        nextWindow++
        if (!isSpeaking) {
            if (probability >= START_THRESHOLD) {
                isSpeaking = true
                speechWindows = 1
                silentWindows = 0
            } else if (windows.size > PADDING_WINDOWS) {
                windows.removeFirst()
            }
            return null
        }
        if (probability >= END_THRESHOLD) {
            speechWindows++
            silentWindows = 0
        } else {
            silentWindows++
        }
        val endSilence = if (windows.size >= SOFT_MAX_WINDOWS) SOFT_END_SILENCE_WINDOWS else END_SILENCE_WINDOWS
        return if (silentWindows >= endSilence || windows.size >= HARD_MAX_WINDOWS) endSegment() else null
    }

    private fun endSegment(): SpeechSegment? {
        val firstWindow = nextWindow - windows.size
        val count = windows.size - (silentWindows - PADDING_WINDOWS).coerceAtLeast(0)
        val segment = if (speechWindows < MIN_SPEECH_WINDOWS) {
            null
        } else {
            val samples = FloatArray(count * WINDOW_SIZE)
            for (i in 0 until count) windows[i].copyInto(samples, i * WINDOW_SIZE)
            SpeechSegment(startMillis + firstWindow * WINDOW_SIZE * 1000 / DUBBING_SAMPLE_RATE, samples)
        }
        isSpeaking = false
        while (windows.size > silentWindows.coerceAtMost(PADDING_WINDOWS)) windows.removeFirst()
        return segment
    }

    private fun probability(window: FloatArray): Float {
        OnnxTensor.createTensor(environment, FloatBuffer.wrap(window), longArrayOf(1, WINDOW_SIZE.toLong())).use { x ->
            OnnxTensor.createTensor(environment, FloatBuffer.wrap(h), STATE_SHAPE).use { hTensor ->
                OnnxTensor.createTensor(environment, FloatBuffer.wrap(c), STATE_SHAPE).use { cTensor ->
                    session.run(mapOf("x" to x, "h" to hTensor, "c" to cTensor)).use { result ->
                        h = result.floats("new_h")
                        c = result.floats("new_c")
                        return result.floats("prob")[0]
                    }
                }
            }
        }
    }

    private companion object {
        /** 每个窗口 32 毫秒. */
        const val WINDOW_SIZE = 512
        const val STATE_SIZE = 2 * 64
        val STATE_SHAPE = longArrayOf(2, 1, 64)
        const val START_THRESHOLD = 0.5f
        const val END_THRESHOLD = 0.35f
        const val PADDING_WINDOWS = 5
        const val MIN_SPEECH_WINDOWS = 8
        const val END_SILENCE_WINDOWS = 14
        const val SOFT_MAX_WINDOWS = 220
        const val SOFT_END_SILENCE_WINDOWS = 5
        const val HARD_MAX_WINDOWS = 420
    }
}
