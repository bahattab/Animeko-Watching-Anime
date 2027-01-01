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
