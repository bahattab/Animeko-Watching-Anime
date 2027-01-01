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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.DubbingVoice
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingFailure
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingService
import me.him188.ani.app.domain.dubbing.LiveDubbingStatus
import me.him188.ani.app.ui.foundation.animation.AniAnimatedVisibility
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_live_dubbing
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
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_engine_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_media_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_output_failed
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_preparing
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_too_slow
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_translation_failed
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
import me.him188.ani.app.ui.settings.framework.components.TextItem
import me.him188.ani.datasources.api.topic.FileSize.Companion.bytes
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatformTools
import kotlin.math.roundToInt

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
    LiveDubbingGroup(
        settings, onUpdate, modelState, isWaitingForWifi, status,
        modelBytes = service.models.totalSize,
        onRetryDownload = service.autoDownloader::retry,
        onUseMeteredNetwork = service.autoDownloader::useMeteredNetwork,
        onDeleteModels = { scope.launch { service.models.delete() } },
    )
}

internal object LiveDubbingGroupTestTags {
    const val SETUP = "liveDubbingSetup"
    const val SWITCH = "liveDubbingSwitch"
    const val RETRY = "liveDubbingRetry"
    const val USE_METERED = "liveDubbingUseMetered"
    const val CANCEL = "liveDubbingCancel"
    const val DELETE = "liveDubbingDelete"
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
                modelState, isWaitingForWifi, modelBytes, onRetryDownload, onUseMeteredNetwork,
                onCancel = { onUpdate(settings.copy(enabled = false)) },
            )

            modelState != DubbingModelState.Checking -> RowButtonItem(
                // 打开后自动下载模型, 下载完后开始配音
                onClick = { onUpdate(settings.copy(enabled = true)) },
                modifier = Modifier.testTag(LiveDubbingGroupTestTags.SETUP),
                description = { Text(stringResource(Lang.settings_live_dubbing_download_description)) },
            ) {
                Text(stringResource(Lang.settings_live_dubbing_download, modelBytes.bytes.toString()))
            }
        }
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
    onRetry: () -> Unit,
    onUseMeteredNetwork: () -> Unit,
    onCancel: () -> Unit,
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
                        Text(stringResource(Lang.settings_live_dubbing_auto_enable))
                        val downloading = modelState as? DubbingModelState.Downloading
                        Text("${(downloading?.downloadedBytes ?: 0L).bytes} / ${modelBytes.bytes}")
                        LinearProgressIndicator(
                            progress = { downloading?.progress ?: 0f },
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                },
            ) {
                Text(stringResource(Lang.settings_live_dubbing_downloading))
            }
        }
        RowButtonItem(
            onClick = onCancel,
            modifier = Modifier.testTag(LiveDubbingGroupTestTags.CANCEL),
        ) {
            Text(stringResource(Lang.settings_live_dubbing_cancel_download))
        }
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
        DubbingFailure.ENGINE -> stringResource(Lang.settings_live_dubbing_status_engine_failed)
        DubbingFailure.OUTPUT -> stringResource(Lang.settings_live_dubbing_status_output_failed)
    }
}
