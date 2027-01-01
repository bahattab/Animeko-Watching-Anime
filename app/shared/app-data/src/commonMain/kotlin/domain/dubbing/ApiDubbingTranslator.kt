/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.him188.ani.app.data.models.preference.DubbingApiProvider
import me.him188.ani.app.data.models.preference.DubbingApiSettings
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.domain.translation.TranslationBackend
import me.him188.ani.utils.ktor.ScopedHttpClient
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn

/**
 * 用用户自己的 AI 服务翻译对白. Claude 使用 Messages 接口, 其他服务使用与 OpenAI 兼容的 Chat Completions 接口.
 *
 * 服务拒绝翻译某段对白或回答的格式不对时, 这段对白由 [online] 翻译. 连接不上或密钥无效时抛出 [DubbingFailure.API].
 */
internal class ApiDubbingTranslator(
    private val client: ScopedHttpClient,
    private val settings: DubbingApiSettings,
    private val online: TranslationBackend,
    private val language: DubbingLanguage,
) : DubbingTranslator {
    override val maxLines: Int get() = 8

    /** 最近翻译的原文和译文. */
    private val history = ArrayDeque<Pair<String, String>>()

    override var usedFallback = false
        private set

    override fun startNewScene() = history.clear()

    override suspend fun translate(lines: List<String>, availableMillis: Long): List<String> {
        val answer = try {
            request(userMessage(lines))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw DubbingException(DubbingFailure.API, "AI service ${settings.provider} is unavailable", e)
        }
        val translations = parseLines(answer)
        if (translations?.size != lines.size) {
            logger.warn { "AI service returned ${translations?.size} lines instead of ${lines.size}" }
            usedFallback = true
            return online.translate(lines, DUBBING_SOURCE_LANGUAGE, language.code)
        }
        lines.zip(translations).forEach(history::addLast)
        while (history.size > HISTORY_LINES) history.removeFirst()
        return translations
    }

    private suspend fun request(userMessage: String): String {
        val isClaude = settings.provider == DubbingApiProvider.CLAUDE
        val response = client.use {
            post(settings.effectiveBaseUrl + if (isClaude) "/messages" else "/chat/completions") {
                contentType(ContentType.Application.Json)
                if (isClaude) {
                    header("x-api-key", settings.apiKey.trim())
                    header("anthropic-version", "2023-06-01")
                } else if (settings.apiKey.isNotBlank()) {
                    header(HttpHeaders.Authorization, "Bearer ${settings.apiKey.trim()}")
                }
                setBody(if (isClaude) claudeBody(userMessage) else chatCompletionsBody(userMessage))
            }.bodyAsText()
        }
        val json = Json.parseToJsonElement(response).jsonObject
        return if (isClaude) {
            json.getValue("content").jsonArray.map { it.jsonObject }
                .filter { it["type"].text == "text" }
                .joinToString("") { it["text"].text.orEmpty() }
        } else {
            val message = json.getValue("choices").jsonArray.first().jsonObject["message"] as? JsonObject
            message?.get("content").text.orEmpty()
        }
    }

    private fun claudeBody(userMessage: String) = buildJsonObject {
        put("model", settings.effectiveModel)
        put("max_tokens", 16000)
        put("system", systemPrompt(language))
        // 较早的模型不支持 effort
        if (settings.effectiveModel == settings.provider.defaultModel) {
            putJsonObject("output_config") { put("effort", "low") }
        }
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                put("content", userMessage)
            }
        }
    }

    private fun chatCompletionsBody(userMessage: String) = buildJsonObject {
        put("model", settings.effectiveModel)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "system")
                put("content", systemPrompt(language))
            }
            addJsonObject {
                put("role", "user")
                put("content", userMessage)
            }
        }
    }

    private fun userMessage(lines: List<String>): String = buildJsonObject {
        putJsonArray("previous") {
            for ((original, translation) in history) addJsonObject {
                put("japanese", original)
                put("translation", translation)
            }
        }
        putJsonArray("lines") { lines.forEach { add(it) } }
    }.toString()

    private val Any?.text: String? get() = (this as? JsonPrimitive)?.contentOrNull

    internal companion object {
        private val logger = logger<ApiDubbingTranslator>()
        const val HISTORY_LINES = 8

        private fun systemPrompt(language: DubbingLanguage): String {
            val style = when (language) {
                DubbingLanguage.ARABIC ->
                    "Write eloquent Modern Standard Arabic (الفصحى), never a dialect. Write full diacritics on every " +
                            "word, including case endings and tanween (تشكيل كامل مع التنوين), also at the end of a sentence. " +
                            "Derive case endings from the grammar of the sentence, and add tanween only where the word takes " +
                            "it: never after the article, in a construct state or on diptotes. Write numbers, units and " +
                            "abbreviations as words."

                DubbingLanguage.ENGLISH -> "Write natural spoken English."
            }
            return """
                You write the dubbing script of an anime. The user sends JSON: "lines" holds consecutive lines of Japanese dialogue from speech recognition, without punctuation and with possible recognition errors; "previous" holds the lines before them with their translation.
                Translate every line so that a listener understands what the character means. Translate the meaning, not the words: resolve omitted subjects and references from context, and use expressions that native speakers use. $style
                Keep each line about as long to say as the original. Spell names the same way every time.
                Answer with a JSON array of strings only: exactly one translation for each entry of "lines", in the same order. No other text.
            """.trimIndent()
        }

        /** 取出回答中的 JSON 数组. 模型可能在前后加上说明或代码块标记. */
        internal fun parseLines(answer: String): List<String>? {
            val start = answer.indexOf('[')
            val end = answer.lastIndexOf(']')
            if (start < 0 || end < start) return null
            return try {
                (Json.parseToJsonElement(answer.substring(start, end + 1)) as JsonArray)
                    .map { (it as? JsonPrimitive)?.contentOrNull?.trim() ?: return null }
            } catch (_: SerializationException) {
                null
            }
        }
    }
}
