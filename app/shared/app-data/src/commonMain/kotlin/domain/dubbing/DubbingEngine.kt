/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.DubbingVoice

/**
 * 配音使用的语音模型: 找出对白, 识别日语, 合成译文的语音. 全部在本机运行.
 *
 * 实例占用大量内存, 不配音时应当 [close]. 各方法不能并发调用.
 */
interface DubbingEngine : AutoCloseable {
    /**
     * @param startMillis 之后传给 [SpeechDetector.accept] 的第一个采样在媒体中的位置.
     */
    fun createSpeechDetector(startMillis: Long): SpeechDetector

    /**
     * @return 识别出的日语. 听不清时可能为空.
     */
    suspend fun recognize(segment: SpeechSegment): String

    /**
     * @param maxDurationMillis 希望语音不超过的时长. 译文太长时加快语速, 但不会快到听不清, 所以结果仍可能更长.
     */
    suspend fun synthesize(
        text: String,
        language: DubbingLanguage,
        voice: DubbingVoice,
        maxDurationMillis: Long,
    ): SynthesizedSpeech
}

/**
 * 从连续的声音中找出一句句对白. 句子可以跨越多次 [accept].
 */
interface SpeechDetector {
    /**
     * @param samples 紧接着上一次的单声道采样, 采样率为 [DUBBING_SAMPLE_RATE], 范围 `-1..1`.
     * @return 到目前为止已经说完的句子.
     */
    suspend fun accept(samples: FloatArray): List<SpeechSegment>

    /**
     * 声音已经结束.
     *
     * @return 最后一句没有说完的句子.
     */
    suspend fun finish(): List<SpeechSegment>
}

/**
 * 一句对白的声音, 采样率为 [DUBBING_SAMPLE_RATE].
 */
class SpeechSegment(
    val startMillis: Long,
    val samples: FloatArray,
) {
    val endMillis: Long get() = startMillis + samples.size * 1000L / DUBBING_SAMPLE_RATE
}

/**
 * @property samples 单声道 16 位采样.
 */
class SynthesizedSpeech(
    val samples: ShortArray,
    val sampleRate: Int,
) {
    val durationMillis: Long get() = samples.size * 1000L / sampleRate
}

/** 语音检测与识别模型使用的采样率. */
const val DUBBING_SAMPLE_RATE = 16000
