/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.data.models.preference

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import kotlinx.serialization.Serializable

/**
 * 即时配音的设置. 配音由本机的语音模型生成, 见 `LiveDubbingService`.
 */
@Serializable
@Immutable
data class LiveDubbingSettings(
    val enabled: Boolean = false,
    val language: DubbingLanguage = DubbingLanguage.ARABIC,
    val voice: DubbingVoice = DubbingVoice.FEMALE,
    /**
     * 配音时原声的音量, 范围 `0..1`.
     */
    val originalVolume: Float = 0.15f,
    /**
     * 翻译对白的方式. 为 `null` 时由设备的性能决定, 见 `LiveDubbingService.translationOf`.
     */
    val translation: DubbingTranslation? = null,
    val api: DubbingApiSettings = DubbingApiSettings(),
) {
    companion object {
        @Stable
        val Default = LiveDubbingSettings()
    }
}

/**
 * @property code ISO 639-1 语言代码, 翻译服务和语音模型都使用它.
 */
@Serializable
enum class DubbingLanguage(val code: String) {
    ARABIC("ar"),
    ENGLISH("en"),
}

/**
 * 语音模型自带的合成声音.
 *
 * @property styleName 模型中的声音名称.
 */
@Serializable
enum class DubbingVoice(val styleName: String) {
    FEMALE("F1"),
    MALE("M1"),
}

@Serializable
enum class DubbingTranslation {
    /** 下载到本机的翻译模型. */
    ON_DEVICE,

    /** 用户自己的 AI 服务, 见 [DubbingApiSettings]. */
    API,

    /** 翻译设置中选择的网络翻译服务. */
    ONLINE,
}

/**
 * 用户自己的 AI 服务.
 *
 * @property baseUrl 接口地址, 不含 `/chat/completions`. 只用于 [DubbingApiProvider.CUSTOM].
 * @property model 为空时使用 [DubbingApiProvider.defaultModel].
 */
@Serializable
@Immutable
data class DubbingApiSettings(
    val provider: DubbingApiProvider = DubbingApiProvider.GEMINI,
    val baseUrl: String = "",
    val model: String = "",
    val apiKey: String = "",
) {
    val effectiveBaseUrl: String
        get() = (if (provider == DubbingApiProvider.CUSTOM) baseUrl else provider.baseUrl)
            .trim().trimEnd('/').removeSuffix("/chat/completions")
    val effectiveModel: String get() = model.trim().ifEmpty { provider.defaultModel }

    /** 是否填写了必要的内容. 自己的服务器可能不需要密钥. */
    val isComplete: Boolean
        get() = effectiveBaseUrl.isNotEmpty() && effectiveModel.isNotEmpty() &&
                (apiKey.isNotBlank() || provider == DubbingApiProvider.CUSTOM)

    /** 不包含密钥, 避免写入日志. */
    override fun toString(): String = "DubbingApiSettings(provider=$provider, baseUrl=$baseUrl, model=$model)"
}

/**
 * @property defaultModel 用户没有填写模型时使用.
 */
@Serializable
enum class DubbingApiProvider(val baseUrl: String, val defaultModel: String) {
    GEMINI("https://generativelanguage.googleapis.com/v1beta/openai", "gemini-flash-latest"),
    OPENAI("https://api.openai.com/v1", "gpt-6.1-terra"),
    CLAUDE("https://api.anthropic.com/v1", "claude-opus-5-6"),
    OPENROUTER("https://openrouter.ai/api/v1", "openrouter/auto"),

    /** 任何与 OpenAI 兼容的服务, 例如自己电脑上的 Ollama. */
    CUSTOM("", ""),
}
