/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.subject.episode.video

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingService
import me.him188.ani.app.ui.foundation.widgets.LocalToaster
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_live_dubbing
import me.him188.ani.app.ui.lang.settings_live_dubbing_waiting_wifi
import me.him188.ani.app.ui.lang.settings_live_dubbing_waiting_wifi_description
import me.him188.ani.app.ui.lang.subject_episode_dubbing_downloading
import me.him188.ani.app.videoplayer.ui.PlayerTooltip
import me.him188.ani.datasources.api.topic.FileSize.Companion.bytes
import org.jetbrains.compose.resources.stringResource

/**
 * 播放器上开关即时配音的按钮. 第一次点击时自动下载模型, 下载完后开始配音.
 */
@Composable
fun LiveDubbingButton(
    service: LiveDubbingService,
    settings: LiveDubbingSettings,
    onUpdate: (LiveDubbingSettings) -> Unit,
) {
    val modelState by service.models.state.collectAsStateWithLifecycle()
    val isWaitingForWifi by service.autoDownloader.isWaitingForWifi.collectAsStateWithLifecycle()
    LiveDubbingButton(
        isEnabled = settings.enabled,
        modelState, isWaitingForWifi,
        modelBytes = service.models.totalSize,
        onSetEnabled = { onUpdate(settings.copy(enabled = it)) },
    )
}

@Composable
internal fun LiveDubbingButton(
    isEnabled: Boolean,
    modelState: DubbingModelState,
    isWaitingForWifi: Boolean,
    modelBytes: Long,
    onSetEnabled: (Boolean) -> Unit,
) {
    val toaster = LocalToaster.current
    val title = stringResource(Lang.settings_live_dubbing)
    val downloadedBytes = (modelState as? DubbingModelState.Downloading)?.downloadedBytes ?: 0L
    val message = if (isWaitingForWifi) {
        stringResource(Lang.settings_live_dubbing_waiting_wifi) + "\n" +
                stringResource(Lang.settings_live_dubbing_waiting_wifi_description)
    } else {
        stringResource(
            Lang.subject_episode_dubbing_downloading, downloadedBytes.bytes.toString(), modelBytes.bytes.toString(),
        )
    }
    PlayerTooltip(title) {
        IconButton(
            onClick = {
                if (modelState == DubbingModelState.Ready) {
                    onSetEnabled(!isEnabled)
                } else {
                    // 正在准备时再次点击只显示进度, 在设置中取消
                    if (!isEnabled) onSetEnabled(true)
                    toaster.toast(message)
                }
            },
            Modifier.testTag(TAG_LIVE_DUBBING),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.RecordVoiceOver,
                    contentDescription = title,
                    tint = if (isEnabled) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                )
                if (isEnabled && modelState is DubbingModelState.Downloading) {
                    CircularProgressIndicator(
                        progress = { modelState.progress },
                        Modifier.size(36.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

internal const val TAG_LIVE_DUBBING = "liveDubbing"
