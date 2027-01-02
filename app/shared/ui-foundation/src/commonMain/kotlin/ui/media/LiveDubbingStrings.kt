package me.him188.ani.app.ui.media

import androidx.compose.runtime.Composable
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingFailure
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingStatus
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_live_dubbing_download_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_language_arabic
import me.him188.ani.app.ui.lang.settings_live_dubbing_language_english
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_active
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_api_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_engine_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_media_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_output_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_preparing
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_too_slow
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_translation_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_waiting_wifi
import me.him188.ani.app.ui.lang.settings_live_dubbing_waiting_wifi_description
import me.him188.ani.app.ui.lang.subject_episode_dubbing_downloading
import me.him188.ani.app.ui.lang.subject_episode_dubbing_hint
import me.him188.ani.datasources.api.topic.FileSize.Companion.bytes
import org.jetbrains.compose.resources.stringResource

@Composable
fun renderDubbingLanguage(language: DubbingLanguage): String = when (language) {
    DubbingLanguage.ARABIC -> stringResource(Lang.settings_live_dubbing_language_arabic)
    DubbingLanguage.ENGLISH -> stringResource(Lang.settings_live_dubbing_language_english)
}

/** @return 没有在配音时为 `null`. */
@Composable
fun renderLiveDubbingStatus(status: LiveDubbingStatus): String? = when (status) {
    LiveDubbingStatus.Idle -> null
    LiveDubbingStatus.Preparing -> stringResource(Lang.settings_live_dubbing_status_preparing)
    is LiveDubbingStatus.Active ->
        if (status.isTooSlow) stringResource(Lang.settings_live_dubbing_status_too_slow)
        else stringResource(Lang.settings_live_dubbing_status_active)

    is LiveDubbingStatus.Failed -> when (status.failure) {
        DubbingFailure.MEDIA -> stringResource(Lang.settings_live_dubbing_status_media_failed)
        DubbingFailure.TRANSLATION -> stringResource(Lang.settings_live_dubbing_status_translation_failed)
        DubbingFailure.API -> stringResource(Lang.settings_live_dubbing_status_api_failed)
        DubbingFailure.ENGINE -> stringResource(Lang.settings_live_dubbing_status_engine_failed)
        DubbingFailure.OUTPUT -> stringResource(Lang.settings_live_dubbing_status_output_failed)
    }
}

/**
 * 播放页上语言按钮下方的说明: 首次使用的提示、模型下载进度或配音状态. 没有需要说明的内容时为 `null`.
 */
@Composable
fun renderLiveDubbingMessage(
    isEnabled: Boolean,
    modelState: DubbingModelState,
    isWaitingForWifi: Boolean,
    status: LiveDubbingStatus,
    modelBytes: Long,
): String? = when {
    modelState == DubbingModelState.Ready -> if (isEnabled) renderLiveDubbingStatus(status) else null
    !isEnabled -> stringResource(Lang.subject_episode_dubbing_hint, modelBytes.bytes.toString())
    isWaitingForWifi -> stringResource(Lang.settings_live_dubbing_waiting_wifi) + "\n" +
            stringResource(Lang.settings_live_dubbing_waiting_wifi_description)

    modelState == DubbingModelState.Failed -> stringResource(Lang.settings_live_dubbing_download_failed)
    else -> stringResource(
        Lang.subject_episode_dubbing_downloading,
        ((modelState as? DubbingModelState.Downloading)?.downloadedBytes ?: 0L).bytes.toString(),
        modelBytes.bytes.toString(),
    )
}

/** 点击语言按钮: 用该语言配音; 正在使用该语言时关闭配音. */
fun LiveDubbingSettings.toggleLanguage(language: DubbingLanguage): LiveDubbingSettings =
    if (enabled && this.language == language) copy(enabled = false) else copy(enabled = true, language = language)
