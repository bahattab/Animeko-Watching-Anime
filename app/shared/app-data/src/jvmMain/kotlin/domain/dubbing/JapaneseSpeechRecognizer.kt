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
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * 用 ReazonSpeech k2 模型识别日语. 模型是 transducer: 编码器处理整句, 然后逐帧选出概率最高的字.
 */
internal class JapaneseSpeechRecognizer(
    private val environment: OrtEnvironment,
    private val encoder: OrtSession,
    private val decoder: OrtSession,
    private val joiner: OrtSession,
    tokensFile: File,
) : AutoCloseable {
    private val fbank = KaldiFbank()
    private val tokens: Map<Int, String> = tokensFile.readLines().filter { it.isNotBlank() }.associate { line ->
        line.substringAfterLast('\t').trim().toInt() to line.substringBeforeLast('\t')
    }

    fun recognize(samples: FloatArray): String {
        val features = fbank.compute(samples)
        val frames = features.size / KaldiFbank.BINS
        if (frames < MIN_FRAMES) return ""
        OnnxTensor.createTensor(
            environment, FloatBuffer.wrap(features), longArrayOf(1, frames.toLong(), KaldiFbank.BINS.toLong()),
        ).use { x ->
            OnnxTensor.createTensor(environment, longArrayOf(frames.toLong())).use { lengths ->
                encoder.run(mapOf("x" to x, "x_lens" to lengths)).use { result ->
                    return decode(result.floats("encoder_out"))
                }
            }
        }
    }

    private fun decode(encoded: FloatArray): String {
        val context = LongArray(CONTEXT_SIZE) { BLANK.toLong() }
        val text = StringBuilder()
        var decoded = runDecoder(context)
        try {
            for (frame in 0 until encoded.size / JOINER_SIZE) {
                val token = runJoiner(encoded, frame, decoded)
                if (token == BLANK || token == UNKNOWN) continue
                text.append(tokens[token].orEmpty())
                context[0] = context[1]
                context[1] = token.toLong()
                decoded.close()
                decoded = runDecoder(context)
            }
        } finally {
            decoded.close()
        }
        return text.toString().replace('▁', ' ').trim()
    }

    private fun runDecoder(context: LongArray): OrtSession.Result =
        OnnxTensor.createTensor(environment, LongBuffer.wrap(context), longArrayOf(1, CONTEXT_SIZE.toLong())).use {
            decoder.run(mapOf("y" to it))
        }

    private fun runJoiner(encoded: FloatArray, frame: Int, decoded: OrtSession.Result): Int {
        OnnxTensor.createTensor(
            environment,
            FloatBuffer.wrap(encoded, frame * JOINER_SIZE, JOINER_SIZE),
            longArrayOf(1, JOINER_SIZE.toLong()),
        ).use { encoderOut ->
            joiner.run(
                mapOf("encoder_out" to encoderOut, "decoder_out" to decoded.tensor("decoder_out")),
            ).use { result ->
                val logits = result.floats("logit")
                return logits.indices.maxBy { logits[it] }
            }
        }
    }

    override fun close() {
        encoder.close()
        decoder.close()
        joiner.close()
    }

    private companion object {
        const val BLANK = 0
        const val UNKNOWN = 5222
        const val CONTEXT_SIZE = 2
        const val JOINER_SIZE = 512

        /** 编码器的降采样层需要的最少帧数. */
        const val MIN_FRAMES = 20
    }
}
