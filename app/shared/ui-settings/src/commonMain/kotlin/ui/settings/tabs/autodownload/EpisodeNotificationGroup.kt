/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.autodownload

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.autodownload.event.EpisodeNotificationPresenter
import me.him188.ani.app.platform.LocalContext
import me.him188.ani.app.platform.PermissionManager
import me.him188.ani.app.ui.foundation.animation.AniAnimatedVisibility
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_episode_notification
import me.him188.ani.app.ui.lang.settings_episode_notification_blocked
import me.him188.ani.app.ui.lang.settings_episode_notification_blocked_description
import me.him188.ani.app.ui.lang.settings_episode_notification_downloaded
import me.him188.ani.app.ui.lang.settings_episode_notification_downloaded_description
import me.him188.ani.app.ui.lang.settings_episode_notification_new
import me.him188.ani.app.ui.lang.settings_episode_notification_new_description
import me.him188.ani.app.ui.lang.settings_episode_notification_open_settings
import me.him188.ani.app.ui.settings.framework.components.RowButtonItem
import me.him188.ani.app.ui.settings.framework.components.SettingsScope
import me.him188.ani.app.ui.settings.framework.components.SwitchItem
import me.him188.ani.app.ui.settings.framework.components.TextItem
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatformTools

internal object EpisodeNotificationGroupTestTags {
    const val NEW_EPISODES = "episodeNotificationNewEpisodes"
    const val DOWNLOADED = "episodeNotificationDownloaded"
    const val OPEN_SYSTEM_SETTINGS = "episodeNotificationOpenSystemSettings"
}

/**
 * 本机的剧集通知. 当前平台不支持时不显示.
 */
@Composable
internal fun SettingsScope.EpisodeNotificationGroup() {
    val koin = remember { KoinPlatformTools.defaultContext().getOrNull() } ?: return
    if (koin.getOrNull<EpisodeNotificationPresenter>() == null) return
    val repository = remember { koin.get<SettingsRepository>().episodeNotificationSettings }
    val permissionManager = remember { koin.get<PermissionManager>() }
    val settings by repository.flow.collectAsStateWithLifecycle(null)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isPermissionGranted by remember { mutableStateOf(permissionManager.checkNotificationPermission(context)) }
    LifecycleResumeEffect(context) {
        // 用户可能刚从系统设置返回
        isPermissionGranted = permissionManager.checkNotificationPermission(context)
        onPauseOrDispose { }
    }
    EpisodeNotificationGroup(
        settings = settings ?: return,
        onUpdate = { update -> scope.launch { repository.update(update) } },
        isPermissionGranted = isPermissionGranted,
        onRequestPermission = {
            scope.launch {
                permissionManager.requestNotificationPermission(context)
                isPermissionGranted = permissionManager.checkNotificationPermission(context)
            }
        },
        onOpenSystemSettings = { permissionManager.openSystemNotificationSettings(context) },
    )
}

@Composable
internal fun SettingsScope.EpisodeNotificationGroup(
    settings: EpisodeNotificationSettings,
    onUpdate: (EpisodeNotificationSettings.() -> EpisodeNotificationSettings) -> Unit,
    isPermissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
) {
    fun onSwitch(enabled: Boolean, update: EpisodeNotificationSettings.() -> EpisodeNotificationSettings) {
        onUpdate(update)
        if (enabled && !isPermissionGranted) onRequestPermission()
    }
    Group(title = { Text(stringResource(Lang.settings_episode_notification)) }) {
        SwitchItem(
            checked = settings.newEpisodes,
            onCheckedChange = { onSwitch(it) { copy(newEpisodes = it) } },
            modifier = Modifier.testTag(EpisodeNotificationGroupTestTags.NEW_EPISODES),
            title = { Text(stringResource(Lang.settings_episode_notification_new)) },
            description = { Text(stringResource(Lang.settings_episode_notification_new_description)) },
        )
        SwitchItem(
            checked = settings.downloadCompleted,
            onCheckedChange = { onSwitch(it) { copy(downloadCompleted = it) } },
            modifier = Modifier.testTag(EpisodeNotificationGroupTestTags.DOWNLOADED),
            title = { Text(stringResource(Lang.settings_episode_notification_downloaded)) },
            description = { Text(stringResource(Lang.settings_episode_notification_downloaded_description)) },
        )
        AniAnimatedVisibility(!isPermissionGranted && (settings.newEpisodes || settings.downloadCompleted)) {
            SubGroup {
                TextItem(
                    description = { Text(stringResource(Lang.settings_episode_notification_blocked_description)) },
                ) {
                    Text(stringResource(Lang.settings_episode_notification_blocked))
                }
                RowButtonItem(
                    onClick = onOpenSystemSettings,
                    modifier = Modifier.testTag(EpisodeNotificationGroupTestTags.OPEN_SYSTEM_SETTINGS),
                ) {
                    Text(stringResource(Lang.settings_episode_notification_open_settings))
                }
            }
        }
    }
}
