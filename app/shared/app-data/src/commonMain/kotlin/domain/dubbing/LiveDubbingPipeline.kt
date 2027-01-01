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
import kotlinx.coroutines.delay
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.DubbingVoice
import me.him188.ani.utils.logging.debug
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 配音无法继续的原因. */
enum class DubbingFailure {
    /** 读不到媒体的声音. */
    MEDIA,

    /** 翻译服务不可用. */
    TRANSLATION,

    /** 语音模型无法运行, 例如内存不足. */
    ENGINE,

    /** 系统没有可用的播放设备. */
    OUTPUT,
}

internal class DubbingException(
    val failure: DubbingFailure,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * 一句配音.
 *
 * @property startMillis 原声中这句对白开始的位置, 也是配音应当开始的位置.
 * @property endMillis 原声中这句对白结束的位置.
 */
class DubbedLine(
    val startMillis: Long,
    val endMillis: Long,
    val text: String,
    val speech: SynthesizedSpeech,
)

/**
 * 从一个位置开始, 赶在播放之前生成配音: 读取声音 → 切分对白 → 识别 → 翻译 → 合成语音.
 *
 * 始终比播放位置领先约 [LOOKAHEAD_MILLIS], 到了就等待, 避免为没有看的部分耗电和下载.
 */
internal class LiveDubbingPipeline(
    private val engine: DubbingEngine,
    private val source: DubbingAudioSource,
    private val translate: suspend (List<String>) -> List<String>,
    private val language: DubbingLanguage,
    private val voice: DubbingVoice,
) {
    /**
     * @param mediaDurationMillis 媒体的总时长, 未知时为 `null`.
     * @param position 当前播放位置.
     * @param onLine 生成了一句配音. 按时间顺序调用.
     * @param onCovered 这个位置之前的对白都已经处理完.
     */
    suspend fun run(
        startMillis: Long,
        mediaDurationMillis: Long?,
        position: () -> Long,
        onLine: (DubbedLine) -> Unit,
        onCovered: (Long) -> Unit,
    ) {
        val detector = engine.createSpeechDetector(startMillis)
        var readPosition = startMillis
        var windowMillis = FIRST_WINDOW_MILLIS
        while (true) {
            while (readPosition > position() + LOOKAHEAD_MILLIS) delay(500.milliseconds)
            val isPastEnd = mediaDurationMillis != null && readPosition >= mediaDurationMillis
            val samples = if (isPastEnd) FloatArray(0) else read(readPosition, windowMillis)
            val isEnd = samples.isEmpty()
            val segments = if (isEnd) detector.finish() else detector.accept(samples)
            readPosition += samples.size * 1000L / DUBBING_SAMPLE_RATE
            dub(segments, position, onLine)
            onCovered(if (isEnd) Long.MAX_VALUE else segments.lastOrNull()?.endMillis ?: readPosition)
            if (isEnd) return
            windowMillis = WINDOW_MILLIS
        }
    }

    private suspend fun dub(segments: List<SpeechSegment>, position: () -> Long, onLine: (DubbedLine) -> Unit) {
        val recognized = segments.mapNotNull { segment ->
            if (segment.endMillis < position()) return@mapNotNull null // 已经播过去了
            val text = runEngine { engine.recognize(segment) }
            if (text.count { it.isLetterOrDigit() } < MIN_TEXT_LENGTH) null else segment to text
        }
        if (recognized.isEmpty()) return
        val translations = translateWithRetry(recognized.map { it.second })
        recognized.forEachIndexed { index, (segment, original) ->
            val text = translations[index]
            if (segment.endMillis < position() || text.none { it.isLetterOrDigit() }) return@forEachIndexed
            val originalDuration = segment.endMillis - segment.startMillis
            val untilNext = recognized.getOrNull(index + 1)?.first?.startMillis?.minus(segment.startMillis)
                ?: Long.MAX_VALUE
            val speech = runEngine {
                engine.synthesize(
                    text, language, voice,
                    // 译文往往比原文长, 可以占用对白之后的安静, 但不能压到下一句
                    maxDurationMillis = (originalDuration + MAX_OVERRUN_MILLIS).coerceAtMost(untilNext),
                )
            }
            logger.debug {
                "Dubbed ${segment.startMillis}..${segment.endMillis} in ${speech.durationMillis}ms: $original -> $text"
            }
            onLine(DubbedLine(segment.startMillis, segment.endMillis, text, speech))
        }
    }

    private suspend fun read(startMillis: Long, durationMillis: Long): FloatArray =
        retrying(DubbingFailure.MEDIA) { source.read(startMillis, durationMillis) }

    private suspend fun translateWithRetry(texts: List<String>): List<String> =
        retrying(DubbingFailure.TRANSLATION) {
            translate(texts).also { check(it.size == texts.size) { "Expected ${texts.size} translations, got ${it.size}" } }
        }

    private inline fun <T> runEngine(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // 模型的运行库加载不了或内存不足时抛出的是 Error
        throw DubbingException(DubbingFailure.ENGINE, "Speech model failed", e)
    }

    private suspend fun <T> retrying(failure: DubbingFailure, block: suspend () -> T): T {
        for (retryDelay in RETRY_DELAYS) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "Live dubbing failed at $failure, retrying in $retryDelay" }
                delay(retryDelay)
            }
        }
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: DubbingException) {
            throw e
        } catch (e: Exception) {
            throw DubbingException(failure, "Live dubbing failed", e)
        }
    }

    companion object {
        private val logger = logger<LiveDubbingPipeline>()
        internal const val LOOKAHEAD_MILLIS = 90_000L

        /** 第一段短一些, 让配音尽快开始. */
        internal const val FIRST_WINDOW_MILLIS = 12_000L
        internal const val WINDOW_MILLIS = 30_000L
        private const val MAX_OVERRUN_MILLIS = 1_500L

        /** 更短的多半是语气词, 保留原声更自然. */
        private const val MIN_TEXT_LENGTH = 2
        private val RETRY_DELAYS = listOf(2.seconds, 6.seconds)
    }
}
