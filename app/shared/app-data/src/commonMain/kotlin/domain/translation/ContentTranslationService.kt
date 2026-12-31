/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.translation

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.him188.ani.app.data.models.preference.TranslationSettings
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/**
 * 把应用外部的内容 (标题, 简介, 评论, 弹幕等) 自动翻译为界面语言.
 *
 * 界面根组件用 [configure] 提供界面语言和设置, 得到的 [ContentTranslator] 同时发布到 [translator],
 * 供不在界面树中的代码使用. 译文只用于显示, 搜索和数据匹配必须使用原文.
 */
class ContentTranslationService(
    private val backgroundScope: CoroutineScope,
    private val createBackend: (TranslationSettings) -> TranslationBackend,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val _translator = MutableStateFlow<ContentTranslator?>(null)

    /** 当前的翻译器, 不需要翻译时为 `null`. */
    val translator: StateFlow<ContentTranslator?> = _translator.asStateFlow()

    private var current: Pair<TranslationSettings, String>? = null

    /**
     * @param languageTag 界面语言. 内容原文多为中文, 所以中文界面不翻译.
     */
    fun configure(settings: TranslationSettings, languageTag: String): ContentTranslator? {
        val language = languageTag.substringBefore('-').lowercase()
        val key = settings to language
        if (current == key) return _translator.value
        current = key
        _translator.value?.close()
        val translator = if (!settings.enabled || language == "zh") null
        else ContentTranslator(language, createBackend(settings), backgroundScope, timeSource)
        _translator.value = translator
        return translator
    }
}

/**
 * 把文本翻译为 [targetLanguage]. 同时出现的文本合并为一次请求, 结果缓存在内存中.
 *
 * 请求失败后, 在 [FAILURE_COOLDOWN] 内不发出请求, 调用方继续显示原文.
 */
class ContentTranslator internal constructor(
    val targetLanguage: String,
    private val backend: TranslationBackend,
    backgroundScope: CoroutineScope,
    private val timeSource: TimeSource,
) {
    private class Request(val text: String) {
        val result = CompletableDeferred<String?>()
    }

    private val lock = SynchronizedObject()
    private val cache = LinkedHashMap<String, String>()
    private val queue = Channel<Request>(Channel.UNLIMITED)
    private val requestMutex = Mutex()
    private var retryAt = timeSource.markNow()

    private val worker = backgroundScope.launch {
        while (true) {
            val first = queue.receive()
            delay(BATCH_WINDOW)
            val batch = mutableListOf(first)
            var length = first.text.length
            while (length < MAX_BATCH_LENGTH && batch.size < MAX_BATCH_SIZE) {
                val next = queue.tryReceive().getOrNull() ?: break
                batch.add(next)
                length += next.text.length
            }
            translateBatch(batch.map { it.text })
            batch.forEach { it.result.complete(getCached(it.text)) }
        }
    }

    init {
        worker.invokeOnCompletion {
            queue.close()
            while (true) (queue.tryReceive().getOrNull() ?: break).result.complete(null)
        }
    }

    internal fun close() {
        worker.cancel()
    }

    fun getCached(text: String): String? = synchronized(lock) { cache[text] }

    /** @return 译文. 不需要翻译或翻译失败时为 `null`. */
    suspend fun translate(text: String): String? {
        if (!needsTranslation(text)) return null
        getCached(text)?.let { return it }
        val request = Request(text)
        if (queue.trySend(request).isFailure) return null
        return request.result.await()
    }

    /**
     * 提前翻译大量文本, 之后用 [getCached] 读取. [translate] 的请求可以在各批之间插入.
     */
    suspend fun prefetch(texts: Collection<String>) {
        val remaining = texts.filterTo(LinkedHashSet()) { needsTranslation(it) && getCached(it) == null }
        val batch = mutableListOf<String>()
        var length = 0
        for (text in remaining) {
            batch.add(text)
            length += text.length
            if (length >= MAX_BATCH_LENGTH || batch.size >= MAX_PREFETCH_BATCH_SIZE) {
                if (!translateBatch(batch)) return
                batch.clear()
                length = 0
            }
        }
        translateBatch(batch)
    }

    /** @return 是否全部成功 */
    private suspend fun translateBatch(texts: List<String>): Boolean = requestMutex.withLock {
        val remaining = texts.distinct().filter { getCached(it) == null }
        // 整批使用同一种原文语言, 混合语言会降低检测准确度
        for ((language, group) in remaining.groupBy { detectLanguage(it) }) {
            if (!retryAt.hasPassedNow()) return false
            try {
                val results = backend.translate(group.map { it.normalized() }, language, targetLanguage)
                check(results.size == group.size)
                synchronized(lock) {
                    group.zip(results).forEach { (text, result) -> cache[text] = result.trim().ifEmpty { text } }
                    val iterator = cache.keys.iterator()
                    while (cache.size > MAX_CACHE_SIZE) {
                        iterator.next()
                        iterator.remove()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "Failed to translate content, showing the original text" }
                retryAt = timeSource.markNow() + FAILURE_COOLDOWN
                return false
            }
        }
        true
    }

    /** 是否含有界面语言的读者无法阅读的文字. 界面自身的文案和网址, 文件名不需要翻译. */
    fun needsTranslation(text: String): Boolean {
        if (text.length > MAX_TEXT_LENGTH || text.isBlank()) return false
        var hasArabic = false
        for (c in text) {
            if (!c.isLetter() || c.code < FIRST_NON_LATIN_LETTER) continue
            if (!c.isArabic()) return true
            hasArabic = true
        }
        return when {
            hasArabic -> targetLanguage != "ar"
            targetLanguage == "ar" -> text.isLatinSentence()
            else -> false
        }
    }

    private fun String.isLatinSentence(): Boolean =
        split(' ', '\n').count { word -> word.length > 1 && word.all { it.isLetter() || it in "'’,.!?" } } >= 4

    private fun Char.isArabic() = code in 0x0600..0x06FF || code in 0x0750..0x077F || code in 0xFB50..0xFDFF ||
            code in 0xFE70..0xFEFF

    private fun String.normalized() = trim().replace("\r\n", "\n").replace('\r', '\n')

    private fun detectLanguage(text: String): String? {
        var hasHan = false
        for (c in text) {
            when (c.code) {
                in 0x3041..0x30FA -> return "ja"
                in 0xAC00..0xD7A3 -> return "ko"
                in 0x4E00..0x9FFF -> hasHan = true
            }
        }
        return if (hasHan) "zh" else null
    }

    private companion object {
        private val logger = logger<ContentTranslator>()
        private val BATCH_WINDOW = 50.milliseconds
        private val FAILURE_COOLDOWN = 1.minutes
        private const val MAX_BATCH_LENGTH = 1500
        private const val MAX_BATCH_SIZE = 50
        private const val MAX_PREFETCH_BATCH_SIZE = 200
        private const val MAX_TEXT_LENGTH = 3000
        private const val MAX_CACHE_SIZE = 20000

        /** 之前的字母属于拉丁文及其扩展 */
        private const val FIRST_NON_LATIN_LETTER = 0x0370
    }
}
