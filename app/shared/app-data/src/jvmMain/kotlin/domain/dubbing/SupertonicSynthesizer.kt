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
import ai.onnxruntime.OnnxTensorLike
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.Random

/**
 * 用 Supertonic 3 合成语音: 先预测整段语音的时长, 再把噪声逐步还原为语音.
 */
internal class SupertonicSynthesizer(
    private val environment: OrtEnvironment,
    private val durationPredictor: OrtSession,
    private val textEncoder: OrtSession,
    private val vectorEstimator: OrtSession,
    private val vocoder: OrtSession,
    indexerFile: File,
) : AutoCloseable {
    private val indexer: IntArray = Json.decodeFromString(indexerFile.readText())
    private val random = Random()

    class Style(val textToLatent: FloatArray, val duration: FloatArray) {
        companion object {
            fun load(file: File): Style {
                val data = json.decodeFromString<StyleFile>(file.readText())
                return Style(data.style_ttl.data.flatten(), data.style_dp.data.flatten())
            }

            private fun JsonElement.flatten(): FloatArray {
                val result = ArrayList<Float>()
                fun visit(element: JsonElement) {
                    if (element is JsonArray) element.forEach(::visit) else result += element.jsonPrimitive.float
                }
                visit(this)
                return result.toFloatArray()
            }
        }
    }

    /**
     * @param steps 还原的步数. 步数越多音质越好, 耗时也按比例增加.
     * @param speedFor 由原速朗读的秒数决定语速.
     */
    fun synthesize(
        text: String,
        language: String,
        style: Style,
        steps: Int,
        speedFor: (seconds: Float) -> Float,
    ): SynthesizedSpeech {
        val prepared = "<$language>${normalize(text)}</$language>"
        // 模型不认识的字符 (表情等) 不发音
        val ids = prepared.map { indexer[it.code].toLong() }.filter { it >= 0 }.toLongArray()
        val tensors = mutableListOf<AutoCloseable>()
        fun floats(data: FloatArray, vararg shape: Long): OnnxTensor =
            OnnxTensor.createTensor(environment, FloatBuffer.wrap(data), shape).also(tensors::add)

        try {
            val length = ids.size.toLong()
            val textIds = OnnxTensor.createTensor(environment, LongBuffer.wrap(ids), longArrayOf(1, length))
                .also(tensors::add)
            val textMask = floats(FloatArray(ids.size) { 1f }, 1, 1, length)
            val styleTtl = floats(style.textToLatent, 1, 50, 256)
            val styleDp = floats(style.duration, 1, 8, 16)

            val naturalSeconds = durationPredictor.run(
                mapOf("text_ids" to textIds, "style_dp" to styleDp, "text_mask" to textMask),
            ).use { it.floats("duration")[0] }
            val sampleCount = (naturalSeconds / speedFor(naturalSeconds) * SAMPLE_RATE).toInt()
            val latentLength = ((sampleCount + LATENT_SAMPLES - 1) / LATENT_SAMPLES).coerceAtLeast(1)

            val textEmbedding = textEncoder.run(
                mapOf("text_ids" to textIds, "style_ttl" to styleTtl, "text_mask" to textMask),
            ).also(tensors::add).tensor("text_emb")
            val latentMask = floats(FloatArray(latentLength) { 1f }, 1, 1, latentLength.toLong())
            val totalStep = floats(floatArrayOf(steps.toFloat()), 1)
            var latent = FloatArray(LATENT_CHANNELS * latentLength) { random.nextGaussian().toFloat() }
            val latentShape = longArrayOf(1, LATENT_CHANNELS.toLong(), latentLength.toLong())
            for (step in 0 until steps) {
                OnnxTensor.createTensor(environment, FloatBuffer.wrap(latent), latentShape).use { noisy ->
                    OnnxTensor.createTensor(environment, floatArrayOf(step.toFloat())).use { current ->
                        val inputs = mapOf<String, OnnxTensorLike>(
                            "noisy_latent" to noisy,
                            "text_emb" to textEmbedding,
                            "style_ttl" to styleTtl,
                            "latent_mask" to latentMask,
                            "text_mask" to textMask,
                            "current_step" to current,
                            "total_step" to totalStep,
                        )
                        latent = vectorEstimator.run(inputs).use { it.floats("denoised_latent") }
                    }
                }
            }
            val wave = vocoder.run(mapOf("latent" to floats(latent, *latentShape))).use { it.floats("wav_tts") }
            return SynthesizedSpeech(
                ShortArray(minOf(sampleCount, wave.size)) {
                    (wave[it].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                },
                SAMPLE_RATE,
            )
        } finally {
            tensors.asReversed().forEach { it.close() }
        }
    }

    override fun close() {
        durationPredictor.close()
        textEncoder.close()
        vectorEstimator.close()
        vocoder.close()
    }

    @Suppress("PropertyName") // 与文件中的名称一致
    @Serializable
    private class StyleFile(val style_ttl: StyleTensor, val style_dp: StyleTensor)

    @Serializable
    private class StyleTensor(val data: JsonArray)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private const val SAMPLE_RATE = 44100
        private const val LATENT_CHANNELS = 24 * 6

        /** 每个潜变量对应的采样数: 512 采样一块, 6 块合为一个. */
        private const val LATENT_SAMPLES = 512 * 6

        private val removed = Regex("[♥☆♡©\\\\]")
        private val blank = Regex("[_\\[\\]|/#→←<>\\s]+")
        private val spaceBeforePunctuation = Regex(" ([,.!?;:'،؟])")
        private val endsWithPunctuation = Regex("[.!?;:,'\")}…؟،]$")

        /** 与模型训练时的文本处理一致. */
        internal fun normalize(text: String): String {
            var result = Normalizer.normalize(text, Normalizer.Form.NFKD)
                .replace(removed, "")
                .replace('–', '-').replace('‑', '-').replace('—', '-')
                .replace('“', '"').replace('”', '"')
                .replace('‘', '\'').replace('’', '\'').replace('´', '\'').replace('`', '\'')
                .replace('؛', '،')
                .replace("@", " at ")
                .replace(blank, " ")
                .replace(spaceBeforePunctuation, "$1")
                .trim()
            if (!endsWithPunctuation.containsMatchIn(result)) result += "."
            return result
        }
    }
}
