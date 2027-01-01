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
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * 语音识别模型的输入特征: 80 维对数梅尔频谱, 每 10 毫秒一帧.
 *
 * 模型用 Kaldi 的特征训练, 所以窗函数, 预加重和频带的划分都与 Kaldi 的 `compute-fbank-feats` 一致
 * (`snip_edges=false`, `dither=0`, `high_freq=-400`).
 */
internal class KaldiFbank {
    private val window = FloatArray(FRAME_LENGTH) { i ->
        (0.5 - 0.5 * cos(2 * PI * i / (FRAME_LENGTH - 1))).pow(0.85).toFloat()
    }
    private val cosTable = FloatArray(FFT_SIZE / 2) { cos(2 * PI * it / FFT_SIZE).toFloat() }
    private val sinTable = FloatArray(FFT_SIZE / 2) { -sin(2 * PI * it / FFT_SIZE).toFloat() }
    private val melStarts = IntArray(BINS)
    private val melWeights: Array<FloatArray>

    init {
        val low = mel(20.0)
        val delta = (mel(DUBBING_SAMPLE_RATE / 2 - 400.0) - low) / (BINS + 1)
        melWeights = Array(BINS) { bin ->
            val left = low + bin * delta
            val center = left + delta
            val right = center + delta
            val weights = mutableListOf<Float>()
            for (k in 0 until FFT_SIZE / 2) {
                val m = mel(k * DUBBING_SAMPLE_RATE.toDouble() / FFT_SIZE)
                if (m <= left || m >= right) continue
                if (weights.isEmpty()) melStarts[bin] = k
                weights += (if (m <= center) (m - left) / delta else (right - m) / delta).toFloat()
            }
            weights.toFloatArray()
        }
    }

    fun frameCount(sampleCount: Int): Int = (sampleCount + FRAME_SHIFT / 2) / FRAME_SHIFT

    /**
     * @return 依次排列的各帧, 每帧 [BINS] 个值.
     */
    fun compute(samples: FloatArray): FloatArray {
        val frames = frameCount(samples.size)
        val result = FloatArray(frames * BINS)
        val real = FloatArray(FFT_SIZE)
        val imaginary = FloatArray(FFT_SIZE)
        for (frame in 0 until frames) {
            real.fill(0f)
            imaginary.fill(0f)
            readFrame(samples, frame, real)
            fft(real, imaginary)
            for (bin in 0 until BINS) {
                var energy = 0f
                val start = melStarts[bin]
                melWeights[bin].forEachIndexed { i, weight ->
                    val k = start + i
                    energy += weight * (real[k] * real[k] + imaginary[k] * imaginary[k])
                }
                result[frame * BINS + bin] = ln(max(energy, MIN_ENERGY))
            }
        }
        return result
    }

    private fun readFrame(samples: FloatArray, frame: Int, output: FloatArray) {
        val start = frame * FRAME_SHIFT + FRAME_SHIFT / 2 - FRAME_LENGTH / 2
        var sum = 0f
        for (i in 0 until FRAME_LENGTH) {
            var index = start + i
            // 开头和结尾不足一帧的部分用镜像补齐
            while (index < 0 || index >= samples.size) {
                index = if (index < 0) -index - 1 else 2 * samples.size - 1 - index
            }
            output[i] = samples[index]
            sum += samples[index]
        }
        val mean = sum / FRAME_LENGTH
        for (i in 0 until FRAME_LENGTH) output[i] -= mean
        for (i in FRAME_LENGTH - 1 downTo 1) output[i] -= PRE_EMPHASIS * output[i - 1]
        output[0] -= PRE_EMPHASIS * output[0]
        for (i in 0 until FRAME_LENGTH) output[i] *= window[i]
    }

    private fun fft(real: FloatArray, imaginary: FloatArray) {
        var j = 0
        for (i in 1 until FFT_SIZE) {
            var bit = FFT_SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            // 输入是实数, 虚部全为零, 不需要交换
            if (i < j) real[i] = real[j].also { real[j] = real[i] }
        }
        var size = 2
        while (size <= FFT_SIZE) {
            val half = size / 2
            val step = FFT_SIZE / size
            for (block in 0 until FFT_SIZE step size) {
                for (k in 0 until half) {
                    val a = block + k
                    val b = a + half
                    val c = cosTable[k * step]
                    val s = sinTable[k * step]
                    val r = real[b] * c - imaginary[b] * s
                    val i = real[b] * s + imaginary[b] * c
                    real[b] = real[a] - r
                    imaginary[b] = imaginary[a] - i
                    real[a] += r
                    imaginary[a] += i
                }
            }
            size *= 2
        }
    }

    companion object {
        const val BINS = 80
        private const val FRAME_LENGTH = 400
        private const val FRAME_SHIFT = 160
        private const val FFT_SIZE = 512
        private const val PRE_EMPHASIS = 0.97f
        private const val MIN_ENERGY = 1.1920929e-7f

        private fun mel(frequency: Double): Double = 1127.0 * ln(1.0 + frequency / 700.0)
    }
}
