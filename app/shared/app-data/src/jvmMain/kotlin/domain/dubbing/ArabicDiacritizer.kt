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
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.zip.ZipFile

/**
 * 为阿拉伯语补上全部标音符号, 包括词尾的格位和鼻音. 语音模型按标音发音, 没有标音时只能猜测元音.
 *
 * 使用 [CATT](https://github.com/abjadai/catt) 的 encoder-only 模型: 每个字母对应一个标音类别.
 * 文字中已有的标音保留不变.
 */
internal class ArabicDiacritizer(
    private val environment: OrtEnvironment,
    private val encoder: OrtSession,
    private val decoder: OrtSession,
) : AutoCloseable {
    fun diacritize(text: String): String {
        val marked = MarkedText.parse(text)
        val input = marked.modelInput()
        if (input.letters.isEmpty() || input.letters.size > MAX_LETTERS) return text
        return marked.withMarks(input.positions.zip(predict(input.letters)).toMap())
    }

    /** @return 每个输入字母的标音. */
    private fun predict(letters: LongArray): List<String> {
        val length = letters.size
        return OnnxTensor.createTensor(environment, LongBuffer.wrap(letters), longArrayOf(1, length.toLong()))
            .use { source ->
                OnnxTensor.createTensor(environment, arrayOf(arrayOf(Array(length) { BooleanArray(length) { true } })))
                    .use { mask ->
                        encoder.run(mapOf("src" to source, "src_mask" to mask)).use { encoded ->
                            decoder.run(mapOf("enc_src" to encoded[0] as OnnxTensor)).use { decoded ->
                                val scores = (decoded[0] as OnnxTensor).floats()
                                val classes = scores.size / length
                                List(length) { i ->
                                    MARKS[(0 until classes).maxBy { scores[i * classes + it] }]
                                }
                            }
                        }
                    }
            }
    }

    override fun close() {
        encoder.close()
        decoder.close()
    }

    /**
     * @property units 每个字符和它后面的标音.
     */
    internal class MarkedText private constructor(private val units: List<Pair<Char, String>>) {
        /**
         * @property letters 模型的输入, 词之间用一个空格隔开.
         * @property positions [letters] 中每一项在 [units] 中的位置.
         */
        class ModelInput(val letters: LongArray, val positions: List<Int>)

        fun modelInput(): ModelInput {
            val letters = mutableListOf<Long>()
            val positions = mutableListOf<Int>()
            var lastSeparator = -1
            units.forEachIndexed { index, (char, _) ->
                val letter = LETTERS[char]
                if (letter == null) {
                    lastSeparator = index
                } else {
                    if (letters.isNotEmpty() && lastSeparator > positions.last()) {
                        letters += SPACE
                        positions += lastSeparator
                    }
                    letters += letter
                    positions += index
                }
            }
            return ModelInput(letters.toLongArray(), positions)
        }

        fun withMarks(predictions: Map<Int, String>): String = buildString {
            units.forEachIndexed { index, (char, existing) ->
                append(char)
                val predicted = predictions[index].orEmpty()
                val isIncomplete = existing.isEmpty() || existing == SHADDA && predicted.startsWith(SHADDA)
                append(if (char in LETTERS && isIncomplete) predicted else existing)
            }
        }

        companion object {
            fun parse(text: String): MarkedText {
                val units = mutableListOf<Pair<Char, String>>()
                for (char in Normalizer.normalize(text, Normalizer.Form.NFC)) {
                    when {
                        char == TATWEEL -> {}
                        char in EXISTING_MARKS && units.isNotEmpty() ->
                            units[units.lastIndex] = units.last().let { (letter, marks) -> letter to marks + char }

                        else -> units += char to ""
                    }
                }
                return MarkedText(units)
            }
        }
    }

    internal companion object {
        private const val SHADDA = "\u0651"
        private const val TATWEEL = '\u0640'
        private const val EXISTING_MARKS = "\u064B\u064C\u064D\u064E\u064F\u0650\u0651\u0652\u0670"

        private const val TANWEEN_FATH = '\u064B'
        private const val SUKUN = '\u0652'
        private const val TEH_MARBUTA = 'ة'

        /** 句末的最后一个词, 以及它后面的标点. */
        private val sentenceEnd = Regex("([\\u0621-\\u064A])([\\u064B-\\u0652]+)([اى]?)(?=[\"'»”)\\]]*(?:[.!?؟…]|\\s*$))")

        /**
         * 按标准语的停顿规则改写句末的标音: 省略词尾的短元音以及 -un, -in, -an 读作长 a, ة 读作 h. 叠音保留.
         *
         * 结果只用于语音合成. 逗号不一定停顿, 所以不处理.
         */
        fun applyPauses(text: String): String = sentenceEnd.replace(text) { match ->
            val (letter, marks, alef) = match.destructured
            when {
                alef.isNotEmpty() -> letter + marks.filter { it != TANWEEN_FATH } + alef
                TANWEEN_FATH in marks && letter[0] != TEH_MARBUTA -> match.value // سماءً 读作长 a
                letter[0] == TEH_MARBUTA -> letter
                SHADDA in marks -> letter + SHADDA
                else -> letter + SUKUN
            }
        }

        /** 对白不会这么长. 计算量与长度的平方成正比. */
        private const val MAX_LETTERS = 600

        /** 模型的字母表, 以 Buckwalter 转写表示. 前三项是特殊标记. */
        private const val MODEL_ALPHABET = "\u0000\u0001\u0002 $&'*<>ADEHSTYZbdfghjklmnpqrstvwxyz|}"
        private val SPACE = MODEL_ALPHABET.indexOf(' ').toLong()
        private val LETTERS: Map<Char, Long> = buildMap {
            fun putAll(first: Char, transliteration: String) = transliteration.forEachIndexed { index, letter ->
                put(first + index, MODEL_ALPHABET.indexOf(letter).toLong())
            }
            putAll('\u0621', "'|>&<}AbptvjHxd*rzs${'$'}SDTZEg")
            putAll('\u0641', "fqklmnhwYy")
        }

        /** 模型的输出类别: 特殊标记, 无标音, 叠音符与元音的组合, 单独的标音. */
        private val MARKS = listOf(
            "", "", "", "",
            "\u0651\u064F", "\u0651\u064C", "\u0651\u064E", "\u0651\u064B", "\u0651\u0650", "\u0651\u064D",
            "\u064B", "\u064D", "\u064C", "\u064E", "\u0650", "\u0652", "\u064F", "\u0651",
        )

        /**
         * @param file [DubbingModels.ARABIC_DIACRITIZER]
         */
        fun load(environment: OrtEnvironment, file: File, threads: Int): ArabicDiacritizer {
            fun open(zip: ZipFile, name: String): OrtSession {
                val entry = zip.entries().asSequence().first { it.name.substringAfterLast('/') == name }
                val model = zip.getInputStream(entry).use { it.readBytes() }
                return OrtSession.SessionOptions().use {
                    it.setIntraOpNumThreads(threads)
                    it.setCPUArenaAllocator(false)
                    environment.createSession(model, it)
                }
            }
            return ZipFile(file).use { zip ->
                val encoder = open(zip, "encoder.onnx")
                val decoder = try {
                    open(zip, "decoder.onnx")
                } catch (e: Throwable) {
                    encoder.close()
                    throw e
                }
                ArabicDiacritizer(environment, encoder, decoder)
            }
        }
    }
}
