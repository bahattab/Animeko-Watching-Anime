/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.him188.ani.app.data.models.preference.DubbingApiProvider
import me.him188.ani.app.data.models.preference.DubbingApiSettings
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.DubbingTranslation
import me.him188.ani.app.data.models.preference.DubbingVoice
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingFailure
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingService
import me.him188.ani.app.domain.dubbing.LiveDubbingStatus
import me.him188.ani.app.domain.dubbing.TranslationSample
import me.him188.ani.app.ui.foundation.animation.AniAnimatedVisibility
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_live_dubbing
import me.him188.ani.app.ui.lang.settings_live_dubbing_api_key
import me.him188.ani.app.ui.lang.settings_live_dubbing_api_key_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_api_model
import me.him188.ani.app.ui.lang.settings_live_dubbing_api_model_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_api_provider
import me.him188.ani.app.ui.lang.settings_live_dubbing_api_provider_custom
import me.him188.ani.app.ui.lang.settings_live_dubbing_api_url
import me.him188.ani.app.ui.lang.settings_live_dubbing_api_url_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_auto_enable
import me.him188.ani.app.ui.lang.settings_live_dubbing_cancel_download
import me.him188.ani.app.ui.lang.settings_live_dubbing_delete
import me.him188.ani.app.ui.lang.settings_live_dubbing_delete_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_download
import me.him188.ani.app.ui.lang.settings_live_dubbing_download_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_download_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_downloading
import me.him188.ani.app.ui.lang.settings_live_dubbing_enable
import me.him188.ani.app.ui.lang.settings_live_dubbing_language
import me.him188.ani.app.ui.lang.settings_live_dubbing_language_arabic
import me.him188.ani.app.ui.lang.settings_live_dubbing_language_english
import me.him188.ani.app.ui.lang.settings_live_dubbing_original_volume
import me.him188.ani.app.ui.lang.settings_live_dubbing_retry
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_active
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_api_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_engine_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_media_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_output_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_preparing
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_too_slow
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_translation_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_api
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_api_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_downloading
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_downloading_note
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_on_device
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_on_device_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_online
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_online_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_try
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_try_description
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_try_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_translation_trying
import me.him188.ani.app.ui.lang.settings_live_dubbing_use_mobile_data
import me.him188.ani.app.ui.lang.settings_live_dubbing_voice
import me.him188.ani.app.ui.lang.settings_live_dubbing_voice_female
import me.him188.ani.app.ui.lang.settings_live_dubbing_voice_male
import me.him188.ani.app.ui.lang.settings_live_dubbing_waiting_wifi
import me.him188.ani.app.ui.lang.settings_live_dubbing_waiting_wifi_description
import me.him188.ani.app.ui.settings.framework.components.DropdownItem
import me.him188.ani.app.ui.settings.framework.components.RowButtonItem
import me.him188.ani.app.ui.settings.framework.components.SettingsScope
import me.him188.ani.app.ui.settings.framework.components.SliderItem
import me.him188.ani.app.ui.settings.framework.components.SwitchItem
import me.him188.ani.app.ui.settings.framework.components.TextFieldItem
import me.him188.ani.app.ui.settings.framework.components.TextItem
import me.him188.ani.datasources.api.topic.FileSize.Companion.bytes
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatformTools
import kotlin.math.roundToInt
import kotlin.time.DurationUnit

/**
 * 即时配音的设置. 当前平台不支持时不显示.
 */
@Composable
fun SettingsScope.LiveDubbingGroup(
    settings: LiveDubbingSettings,
    onUpdate: (LiveDubbingSettings) -> Unit,
) {
    val service = remember {
        KoinPlatformTools.defaultContext().getOrNull()?.getOrNull<LiveDubbingService>()
    } ?: return
    val modelState by service.models.state.collectAsStateWithLifecycle()
    val isWaitingForWifi by service.autoDownloader.isWaitingForWifi.collectAsStateWithLifecycle()
    val status by service.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val onDevice = service.onDeviceTranslation
    val translationModelState = onDevice?.models?.state?.collectAsStateWithLifecycle()
    val isTranslationWaitingForWifi = onDevice?.autoDownloader?.isWaitingForWifi?.collectAsStateWithLifecycle()
    LiveDubbingGroup(
        settings, onUpdate, modelState, isWaitingForWifi, status,
        modelBytes = service.models.totalSize,
        onRetryDownload = service.autoDownloader::retry,
        onUseMeteredNetwork = service.autoDownloader::useMeteredNetwork,
        onDeleteModels = { scope.launch { service.deleteModels() } },
        translation = service.translationOf(settings),
        onDeviceModel = onDevice?.let {
            OnDeviceTranslationModelPresentation(
                translationModelState!!.value, isTranslationWaitingForWifi!!.value, it.models.totalSize,
                onRetryDownload = it.autoDownloader::retry,
                onUseMeteredNetwork = it.autoDownloader::useMeteredNetwork,
            )
        },
        onTry = service::translateSample,
    )
}

internal class OnDeviceTranslationModelPresentation(
    val state: DubbingModelState,
    val isWaitingForWifi: Boolean,
    val totalBytes: Long,
    val onRetryDownload: () -> Unit,
    val onUseMeteredNetwork: () -> Unit,
)

internal object LiveDubbingGroupTestTags {
    const val SETUP = "liveDubbingSetup"
    const val SWITCH = "liveDubbingSwitch"
    const val RETRY = "liveDubbingRetry"
    const val USE_METERED = "liveDubbingUseMetered"
    const val CANCEL = "liveDubbingCancel"
    const val DELETE = "liveDubbingDelete"
    const val TRANSLATION = "liveDubbingTranslation"
    const val TRY = "liveDubbingTry"
    const val TRY_RESULT = "liveDubbingTryResult"
    const val API_KEY = "liveDubbingApiKey"
}

@Composable
internal fun SettingsScope.LiveDubbingGroup(
    settings: LiveDubbingSettings,
    onUpdate: (LiveDubbingSettings) -> Unit,
    modelState: DubbingModelState,
    isWaitingForWifi: Boolean,
    status: LiveDubbingStatus,
    modelBytes: Long,
    onRetryDownload: () -> Unit,
    onUseMeteredNetwork: () -> Unit,
    onDeleteModels: () -> Unit,
    translation: DubbingTranslation,
    onDeviceModel: OnDeviceTranslationModelPresentation?,
    onTry: suspend (LiveDubbingSettings) -> TranslationSample,
) {
    Group(title = { Text(stringResource(Lang.settings_live_dubbing)) }, useThinHeader = true) {
        when {
            modelState == DubbingModelState.Ready -> SwitchItem(
                checked = settings.enabled,
                onCheckedChange = { onUpdate(settings.copy(enabled = it)) },
                modifier = Modifier.testTag(LiveDubbingGroupTestTags.SWITCH),
                title = { Text(stringResource(Lang.settings_live_dubbing_enable)) },
                description = {
                    Text(renderStatus(status) ?: stringResource(Lang.settings_live_dubbing_description))
                },
            )

            settings.enabled -> DownloadItems(
                modelState, isWaitingForWifi, modelBytes,
                title = stringResource(Lang.settings_live_dubbing_downloading),
                note = stringResource(Lang.settings_live_dubbing_auto_enable),
                onRetryDownload, onUseMeteredNetwork,
                onCancel = { onUpdate(settings.copy(enabled = false)) },
            )

            modelState != DubbingModelState.Checking -> RowButtonItem(
                // 打开后自动下载模型, 下载完后开始配音
                onClick = { onUpdate(settings.copy(enabled = true)) },
                modifier = Modifier.testTag(LiveDubbingGroupTestTags.SETUP),
                description = { Text(stringResource(Lang.settings_live_dubbing_download_description)) },
            ) {
                val translationBytes = onDeviceModel
                    ?.takeIf { translation == DubbingTranslation.ON_DEVICE && it.state != DubbingModelState.Ready }
                    ?.totalBytes ?: 0L
                Text(stringResource(Lang.settings_live_dubbing_download, (modelBytes + translationBytes).bytes.toString()))
            }
        }
        TranslationItems(settings, onUpdate, translation, onDeviceModel, onTry)
        AniAnimatedVisibility(settings.enabled) {
            OptionItems(settings, onUpdate)
        }
        AniAnimatedVisibility(!settings.enabled && modelState == DubbingModelState.Ready) {
            RowButtonItem(
                onClick = onDeleteModels,
                modifier = Modifier.testTag(LiveDubbingGroupTestTags.DELETE),
                description = { Text(stringResource(Lang.settings_live_dubbing_delete_description)) },
            ) {
                Text(stringResource(Lang.settings_live_dubbing_delete))
            }
        }
    }
}

@Composable
private fun SettingsScope.DownloadItems(
    modelState: DubbingModelState,
    isWaitingForWifi: Boolean,
    modelBytes: Long,
    title: String,
    note: String,
    onRetry: () -> Unit,
    onUseMeteredNetwork: () -> Unit,
    onCancel: (() -> Unit)?,
) {
    Column {
        when {
            isWaitingForWifi -> {
                TextItem(
                    description = { Text(stringResource(Lang.settings_live_dubbing_waiting_wifi_description)) },
                ) {
                    Text(stringResource(Lang.settings_live_dubbing_waiting_wifi))
                }
                RowButtonItem(
                    onClick = onUseMeteredNetwork,
                    modifier = Modifier.testTag(LiveDubbingGroupTestTags.USE_METERED),
                ) {
                    Text(stringResource(Lang.settings_live_dubbing_use_mobile_data))
                }
            }

            modelState == DubbingModelState.Failed -> RowButtonItem(
                onClick = onRetry,
                modifier = Modifier.testTag(LiveDubbingGroupTestTags.RETRY),
                description = { Text(stringResource(Lang.settings_live_dubbing_download_failed)) },
            ) {
                Text(stringResource(Lang.settings_live_dubbing_retry))
            }

            else -> TextItem(
                description = {
                    Column {
                        Text(note)
                        val downloading = modelState as? DubbingModelState.Downloading
                        Text("${(downloading?.downloadedBytes ?: 0L).bytes} / ${modelBytes.bytes}")
                        LinearProgressIndicator(
                            progress = { downloading?.progress ?: 0f },
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                },
            ) {
                Text(title)
            }
        }
        if (onCancel != null) {
            RowButtonItem(
                onClick = onCancel,
                modifier = Modifier.testTag(LiveDubbingGroupTestTags.CANCEL),
            ) {
                Text(stringResource(Lang.settings_live_dubbing_cancel_download))
            }
        }
    }
}

/**
 * 选择翻译方式. 每种方式都可以试译一段对白, 便于比较.
 */
@Composable
private fun SettingsScope.TranslationItems(
    settings: LiveDubbingSettings,
    onUpdate: (LiveDubbingSettings) -> Unit,
    translation: DubbingTranslation,
    onDeviceModel: OnDeviceTranslationModelPresentation?,
    onTry: suspend (LiveDubbingSettings) -> TranslationSample,
) {
    DropdownItem(
        selected = { translation },
        values = { DubbingTranslation.entries.filter { it != DubbingTranslation.ON_DEVICE || onDeviceModel != null } },
        itemText = {
            Text(
                when (it) {
                    DubbingTranslation.ON_DEVICE -> stringResource(Lang.settings_live_dubbing_translation_on_device)
                    DubbingTranslation.API -> stringResource(Lang.settings_live_dubbing_translation_api)
                    DubbingTranslation.ONLINE -> stringResource(Lang.settings_live_dubbing_translation_online)
                },
            )
        },
        onSelect = { onUpdate(settings.copy(translation = it)) },
        modifier = Modifier.testTag(LiveDubbingGroupTestTags.TRANSLATION),
        title = { Text(stringResource(Lang.settings_live_dubbing_translation)) },
        description = {
            Text(
                when (translation) {
                    DubbingTranslation.ON_DEVICE -> stringResource(
                        Lang.settings_live_dubbing_translation_on_device_description,
                        (onDeviceModel?.totalBytes ?: 0L).bytes.toString(),
                    )

                    DubbingTranslation.API -> stringResource(Lang.settings_live_dubbing_translation_api_description)
                    DubbingTranslation.ONLINE -> stringResource(Lang.settings_live_dubbing_translation_online_description)
                },
            )
        },
        selectionBelow = true,
    )
    val canTry = when (translation) {
        DubbingTranslation.ON_DEVICE -> {
            val isReady = onDeviceModel?.state == DubbingModelState.Ready
            if (onDeviceModel != null && !isReady && settings.enabled) {
                DownloadItems(
                    onDeviceModel.state, onDeviceModel.isWaitingForWifi, onDeviceModel.totalBytes,
                    title = stringResource(Lang.settings_live_dubbing_translation_downloading),
                    note = stringResource(Lang.settings_live_dubbing_translation_downloading_note),
                    onDeviceModel.onRetryDownload, onDeviceModel.onUseMeteredNetwork,
                    onCancel = null,
                )
            }
            isReady
        }

        DubbingTranslation.API -> {
            ApiItems(settings.api, onUpdate = { onUpdate(settings.copy(api = it)) })
            settings.api.isComplete
        }

        DubbingTranslation.ONLINE -> true
    }
    if (canTry) TryItem(settings, translation, onTry)
}

@Composable
private fun SettingsScope.ApiItems(api: DubbingApiSettings, onUpdate: (DubbingApiSettings) -> Unit) {
    DropdownItem(
        selected = { api.provider },
        values = { DubbingApiProvider.entries },
        itemText = {
            Text(
                when (it) {
                    DubbingApiProvider.GEMINI -> "Google Gemini"
                    DubbingApiProvider.OPENAI -> "OpenAI"
                    DubbingApiProvider.CLAUDE -> "Claude"
                    DubbingApiProvider.OPENROUTER -> "OpenRouter"
                    DubbingApiProvider.CUSTOM -> stringResource(Lang.settings_live_dubbing_api_provider_custom)
                },
            )
        },
        // 密钥和模型属于原来的服务, 不能发送给新选择的服务
        onSelect = { if (it != api.provider) onUpdate(DubbingApiSettings(provider = it)) },
        title = { Text(stringResource(Lang.settings_live_dubbing_api_provider)) },
    )
    if (api.provider == DubbingApiProvider.CUSTOM) {
        TextFieldItem(
            value = api.baseUrl,
            title = { Text(stringResource(Lang.settings_live_dubbing_api_url)) },
            description = { Text(stringResource(Lang.settings_live_dubbing_api_url_description)) },
            onValueChangeCompleted = { onUpdate(api.copy(baseUrl = it)) },
            sanitizeValue = { it.trim() },
        )
    }
    TextFieldItem(
        value = api.apiKey,
        title = { Text(stringResource(Lang.settings_live_dubbing_api_key)) },
        modifier = Modifier.testTag(LiveDubbingGroupTestTags.API_KEY),
        description = { Text(stringResource(Lang.settings_live_dubbing_api_key_description)) },
        onValueChangeCompleted = { onUpdate(api.copy(apiKey = it)) },
        sanitizeValue = { it.trim() },
        exposedItem = { if (it.isNotEmpty()) Text("••••••") },
        visualTransformation = PasswordVisualTransformation(),
        showVisibilityToggle = true,
    )
    TextFieldItem(
        value = api.model,
        title = { Text(stringResource(Lang.settings_live_dubbing_api_model)) },
        description = if (api.provider == DubbingApiProvider.CUSTOM) null else {
            { Text(stringResource(Lang.settings_live_dubbing_api_model_description)) }
        },
        placeholder = { Text(api.provider.defaultModel) },
        onValueChangeCompleted = { onUpdate(api.copy(model = it)) },
        sanitizeValue = { it.trim() },
    )
}

@Composable
private fun SettingsScope.TryItem(
    settings: LiveDubbingSettings,
    translation: DubbingTranslation,
    onTry: suspend (LiveDubbingSettings) -> TranslationSample,
) {
    val scope = rememberCoroutineScope()
    // 换了方式后, 之前的结果不再对应当前的选择
    var isTrying by remember(translation, settings.api, settings.language) { mutableStateOf(false) }
    var result by remember(translation, settings.api, settings.language) {
        mutableStateOf<Result<TranslationSample>?>(null)
    }
    RowButtonItem(
        onClick = {
            isTrying = true
            result = null
            scope.launch {
                result = runCatching { onTry(settings) }.onFailure { if (it is CancellationException) throw it }
                isTrying = false
            }
        },
        modifier = Modifier.testTag(LiveDubbingGroupTestTags.TRY),
        enabled = !isTrying,
        description = {
            val sample = result?.getOrNull()
            Text(
                when {
                    isTrying -> stringResource(Lang.settings_live_dubbing_translation_trying)
                    sample != null -> sample.original + "\n" + sample.translation + "\n" +
                            sample.elapsed.toString(DurationUnit.SECONDS, decimals = 1)

                    result != null -> stringResource(Lang.settings_live_dubbing_translation_try_failed)
                    else -> stringResource(Lang.settings_live_dubbing_translation_try_description)
                },
                Modifier.testTag(LiveDubbingGroupTestTags.TRY_RESULT),
            )
        },
    ) {
        Text(stringResource(Lang.settings_live_dubbing_translation_try))
    }
}

@Composable
private fun SettingsScope.OptionItems(
    settings: LiveDubbingSettings,
    onUpdate: (LiveDubbingSettings) -> Unit,
) {
    Column {
        DropdownItem(
            selected = { settings.language },
            values = { DubbingLanguage.entries },
            itemText = {
                Text(
                    when (it) {
                        DubbingLanguage.ARABIC -> stringResource(Lang.settings_live_dubbing_language_arabic)
                        DubbingLanguage.ENGLISH -> stringResource(Lang.settings_live_dubbing_language_english)
                    },
                )
            },
            onSelect = { onUpdate(settings.copy(language = it)) },
            title = { Text(stringResource(Lang.settings_live_dubbing_language)) },
        )
        DropdownItem(
            selected = { settings.voice },
            values = { DubbingVoice.entries },
            itemText = {
                Text(
                    when (it) {
                        DubbingVoice.FEMALE -> stringResource(Lang.settings_live_dubbing_voice_female)
                        DubbingVoice.MALE -> stringResource(Lang.settings_live_dubbing_voice_male)
                    },
                )
            },
            onSelect = { onUpdate(settings.copy(voice = it)) },
            title = { Text(stringResource(Lang.settings_live_dubbing_voice)) },
        )
        // 设置改变会重新开始配音, 所以松手后才保存
        var volume by remember(settings.originalVolume) { mutableFloatStateOf(settings.originalVolume) }
        SliderItem(
            value = volume,
            onValueChange = { volume = it },
            onValueChangeFinished = { onUpdate(settings.copy(originalVolume = volume)) },
            title = { Text(stringResource(Lang.settings_live_dubbing_original_volume)) },
            valueLabel = { Text("${(volume * 100).roundToInt()}%") },
        )
    }
}

@Composable
private fun renderStatus(status: LiveDubbingStatus): String? = when (status) {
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
