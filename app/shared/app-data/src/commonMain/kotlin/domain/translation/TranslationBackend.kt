/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.translation

import io.ktor.client.call.body
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.parameters
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import me.him188.ani.app.data.models.preference.TranslationSettings
import me.him188.ani.utils.ktor.ScopedHttpClient

/**
 * 翻译服务的接口. 失败时抛出异常.
 */
interface TranslationBackend {
    /**
     * @param sourceLanguage 原文语言, `null` 表示由服务检测
     * @return 与 [texts] 数量和顺序相同的译文
     */
    suspend fun translate(texts: List<String>, sourceLanguage: String?, targetLanguage: String): List<String>
}

/**
 * 用户在 [settings] 中选择的翻译服务.
 */
fun createTranslationBackend(settings: TranslationSettings, client: ScopedHttpClient): TranslationBackend =
    if (settings.serverUrl.isBlank()) GoogleTranslationBackend(client)
    else LibreTranslateBackend(client, settings.serverUrl, settings.serverApiKey)

/**
 * Google 翻译的公开网页接口, 不需要密钥. 它没有服务保证, 请求过多时会拒绝服务.
 *
 * 接口一次只接受一段文本并保留换行, 所以多条文本按行拼接, 再按行数拆开.
 */
class GoogleTranslationBackend(
    private val client: ScopedHttpClient,
    private val endpoint: String = "https://translate.googleapis.com/translate_a/single",
) : TranslationBackend {
    override suspend fun translate(
        texts: List<String>,
        sourceLanguage: String?,
        targetLanguage: String,
    ): List<String> {
        val translated = request(texts.joinToString("\n"), sourceLanguage, targetLanguage)
        if (texts.size == 1) return listOf(translated)

        val lines = translated.split('\n')
        val lineCounts = texts.map { text -> text.count { it == '\n' } + 1 }
        if (lines.size != lineCounts.sum()) {
            // 换行没有原样保留, 无法对应到每条原文
            return texts.map { request(it, sourceLanguage, targetLanguage) }
        }
        var start = 0
        return lineCounts.map { count ->
            lines.subList(start, start + count).joinToString("\n").also { start += count }
        }
    }

    private suspend fun request(text: String, sourceLanguage: String?, targetLanguage: String): String {
        val body = client.use {
            submitForm(
                endpoint,
                parameters {
                    append("client", "gtx")
                    append("sl", if (sourceLanguage == "zh") "zh-CN" else sourceLanguage ?: "auto")
                    append("tl", targetLanguage)
                    append("dt", "t")
                    append("q", text)
                },
            ).bodyAsText()
        }
        // [[["译文", "原文", ...], ...], ...]
        return Json.parseToJsonElement(body).jsonArray[0].jsonArray.joinToString("") { segment ->
            (segment as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
        }
    }
}

/**
 * 兼容 [LibreTranslate](https://docs.libretranslate.com/) 接口的服务器.
 */
class LibreTranslateBackend(
    private val client: ScopedHttpClient,
    serverUrl: String,
    private val apiKey: String,
) : TranslationBackend {
    private val endpoint = serverUrl.trim().trimEnd('/').removeSuffix("/translate") + "/translate"

    override suspend fun translate(
        texts: List<String>,
        sourceLanguage: String?,
        targetLanguage: String,
    ): List<String> {
        // 各服务器的中文语言代码不同, 所以总是由服务器检测
        val response = client.use {
            post(endpoint) {
                contentType(ContentType.Application.Json)
                setBody(Request(texts, target = targetLanguage, apiKey = apiKey.ifBlank { null }))
            }.body<Response>()
        }
        check(response.translatedText.size == texts.size) {
            "Expected ${texts.size} translations but received ${response.translatedText.size}"
        }
        return response.translatedText
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Serializable
    private class Request(
        val q: List<String>,
        @EncodeDefault val source: String = "auto",
        val target: String,
        @EncodeDefault val format: String = "text",
        @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("api_key") val apiKey: String? = null,
    )

    @Serializable
    private class Response(val translatedText: List<String>)
}
