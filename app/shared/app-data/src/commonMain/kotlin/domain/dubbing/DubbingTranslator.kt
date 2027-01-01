/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.domain.translation.TranslationBackend
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

/**
 * 把识别出的日语对白翻译为配音的文字. 前后的对白会影响译文, 所以实例可以记住翻译过的内容.
 */
internal interface DubbingTranslator : AutoCloseable {
    /** 一次最多翻译多少句. 越少则越早得到前面几句的译文. */
    val maxLines: Int

    /** 接下来的对白与之前翻译的不连续, 例如用户跳转了播放位置. */
    fun startNewScene() {}

    /**
     * @param lines 按顺序排列的对白, 不超过 [maxLines] 句, 不含换行.
     * @param availableMillis 距离播放到第一句还有多久. 可能为负.
     * @return 与 [lines] 数量和顺序相同的译文.
     */
    suspend fun translate(lines: List<String>, availableMillis: Long): List<String>

    /** 是否有译文来自代替它的网络翻译服务. */
    val usedFallback: Boolean get() = false

    override fun close() {}
}

internal const val DUBBING_SOURCE_LANGUAGE = "ja"

/** 用网络翻译服务逐句翻译. */
internal class OnlineDubbingTranslator(
    private val backend: TranslationBackend,
    private val language: DubbingLanguage,
) : DubbingTranslator {
    override val maxLines: Int get() = 20

    override suspend fun translate(lines: List<String>, availableMillis: Long): List<String> =
        backend.translate(lines, DUBBING_SOURCE_LANGUAGE, language.code)
}

/** 在本机运行的语言模型. */
internal interface TextGenerator : AutoCloseable {
    /** 不能并发调用. */
    suspend fun generate(prompt: String): String
}

/**
 * 用本机的翻译模型把对白译为英语, 并参考前几句的译文.
 *
 * 模型直接译为阿拉伯语时容易误解省略的主语, 还会混入方言, 所以阿拉伯语由英语再翻译一次: 先用 [online], 不可用时用同一个模型.
 *
 * 模型没有下载完, 无法运行或来不及翻译时, 用 [online] 代替.
 *
 * @param isReady 模型是否已经下载.
 * @param loadGenerator 加载模型. 第一次需要翻译时调用.
 */
internal class OnDeviceDubbingTranslator(
    private val isReady: () -> Boolean,
    private val loadGenerator: suspend () -> TextGenerator,
    private val online: TranslationBackend,
    private val language: DubbingLanguage,
) : DubbingTranslator {
    override val maxLines: Int get() = 5

    private var generator: TextGenerator? = null
    private var hasFailed = false
    override var usedFallback = false
        private set

    /** [cost] 的每个单位的耗时, 平滑后的值. */
    private var millisPerCost = INITIAL_MILLIS_PER_COST

    /** 最近翻译的原文和英语. */
    private val history = ArrayDeque<Pair<String, String>>()

    override fun startNewScene() = history.clear()

    override suspend fun translate(lines: List<String>, availableMillis: Long): List<String> {
        val estimatedMillis = cost(lines) * millisPerCost
        if (hasFailed || !isReady() || availableMillis < estimatedMillis) return translateOnline(lines)
        try {
            val model = generator ?: loadGenerator().also { generator = it }
            val (english, elapsed) = measureTimedValue {
                withTimeout(GENERATION_TIMEOUT) { translateToEnglish(model, lines) }
            }
            millisPerCost = (millisPerCost + elapsed.inWholeMilliseconds.toDouble() / cost(lines)) / 2
            lines.zip(english).forEach(history::addLast)
            while (history.size > HISTORY_LINES) history.removeFirst()
            return when (language) {
                DubbingLanguage.ENGLISH -> english
                DubbingLanguage.ARABIC -> translateToArabic(model, english)
            }
        } catch (e: TimeoutCancellationException) {
            logger.warn(e) { "On-device translation took too long" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // 运行库加载不了或内存不足时抛出的是 Error
            logger.warn(e) { "On-device translation failed, using the online service" }
            hasFailed = true
            close()
        }
        return translateOnline(lines)
    }

    /** 翻译的计算量: 原文的字数, 加上读取指令和前文的固定开销. */
    private fun cost(lines: List<String>): Int = lines.sumOf { it.length } + FIXED_COST

    private suspend fun translateOnline(lines: List<String>): List<String> {
        usedFallback = true
        return online.translate(lines, DUBBING_SOURCE_LANGUAGE, language.code)
    }

    private suspend fun translateToEnglish(model: TextGenerator, lines: List<String>): List<String> =
        model.generateLines(lines) { englishPrompt(it) }

    private suspend fun translateToArabic(model: TextGenerator, english: List<String>): List<String> = try {
        online.translate(english, "en", DubbingLanguage.ARABIC.code)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.info { "Online service is unavailable, translating into Arabic on the device: $e" }
        model.generateLines(english) { "Translate the following text into Arabic. $OUTPUT_ONLY$it" }
    }.map { text -> arabicNames.entries.fold(text) { result, (name, arabic) -> result.replace(name, arabic, ignoreCase = true) } }

    /** 模型合并或拆开了行时, 逐行翻译. */
    private suspend fun TextGenerator.generateLines(lines: List<String>, prompt: (String) -> String): List<String> {
        val output = generate(prompt(lines.joinToString("\n"))).lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (output.size == lines.size) return output
        if (lines.size == 1) return listOf(output.joinToString(" "))
        return lines.map { line ->
            generate(prompt(line)).lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        }
    }

    private fun englishPrompt(text: String): String = buildString {
        val references = glossary.filterKeys { it in text }.toList() + history
        if (references.isNotEmpty()) {
            appendLine("Reference the following translations:")
            for ((original, translation) in references) appendLine("$original translates to $translation")
            appendLine()
        }
        append("Translate the following text into English. ")
        append(OUTPUT_ONLY)
        append(text)
    }

    override fun close() {
        generator?.close()
        generator = null
    }

    internal companion object {
        private val logger = logger<OnDeviceDubbingTranslator>()

        /** 模型的说明文档给出的指令. */
        private const val OUTPUT_ONLY =
            "Note that you should **only output the translated result without any additional explanation**:\n\n"
        const val HISTORY_LINES = 4

        /** 没有测量过时的估计, 比多数设备慢, 因为还要加载模型. */
        const val INITIAL_MILLIS_PER_COST = 120.0
        const val FIXED_COST = 30

        /** 模型偶尔会不停地重复. */
        private val GENERATION_TIMEOUT = 40.seconds

        /** 模型常译错的称呼. */
        private val glossary = mapOf(
            "先輩" to "senpai",
            "お兄ちゃん" to "big brother",
            "お姉ちゃん" to "big sister",
        )
        private val arabicNames = mapOf("senpai" to "سينباي")
    }
}
