/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 改变语音的速度而不改变音高 (WSOLA): 按新的间隔取出重叠的窗口再叠加,
 * 每个窗口在目标位置附近选择与前一个窗口衔接最好的起点.
 *
 * @param speed 大于 1 时变快.
 */
internal fun stretchSpeech(samples: ShortArray, sampleRate: Int, speed: Float): ShortArray {
    val hop = sampleRate * HALF_WINDOW_MILLIS / 1000
    val window = hop * 2
    if (speed == 1f || samples.size < window * 2) return samples

    val output = FloatArray((samples.size / speed).roundToInt() + window)
    val weights = FloatArray(window) { (0.5 - 0.5 * cos(2 * PI * it / window)).toFloat() }
    val tolerance = sampleRate * SEARCH_MILLIS / 1000
    val lastStart = samples.size - window
    var start = 0
    var frame = 0
    while (true) {
        val outputStart = frame * hop
        if (outputStart + window > output.size) break
        for (i in 0 until window) {
            // 第一个窗口的前半没有可叠加的部分
            val weight = if (frame == 0 && i < hop) 1f else weights[i]
            output[outputStart + i] += samples[start + i] * weight
        }
        frame++
        val target = (frame * hop * speed).roundToInt()
        if (target > lastStart) break
        start = bestStart(
            samples, continuation = (start + hop).coerceAtMost(lastStart),
            from = (target - tolerance).coerceAtLeast(0), to = (target + tolerance).coerceAtMost(lastStart),
            length = hop,
        )
    }
    return ShortArray((samples.size / speed).roundToInt()) {
        output[it].roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}

/** [from]..[to] 中与 [continuation] 处的声音最相似的位置. */
private fun bestStart(samples: ShortArray, continuation: Int, from: Int, to: Int, length: Int): Int {
    var best = from
    var bestScore = Double.NEGATIVE_INFINITY
    for (candidate in from..to step SEARCH_STEP) {
        var product = 0.0
        var energy = 1.0
        for (i in 0 until length step SEARCH_STEP) {
            val value = samples[candidate + i].toDouble()
            product += value * samples[continuation + i]
            energy += value * value
        }
        val score = product / sqrt(energy)
        if (score > bestScore) {
            bestScore = score
            best = candidate
        }
    }
    return best
}

private const val HALF_WINDOW_MILLIS = 15
private const val SEARCH_MILLIS = 8

/** 人声的能量集中在低频, 比较时每几个采样取一个就够了. */
private const val SEARCH_STEP = 4
