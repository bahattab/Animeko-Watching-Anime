/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.autodownload

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.him188.ani.app.data.models.preference.AutoDownloadSettings
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.autodownload.AutoDownloadService
import me.him188.ani.app.domain.autodownload.AutoDownloadStatus
import me.him188.ani.app.domain.autodownload.AutoDownloadSubscriptionState
import me.him188.ani.app.navigation.LocalNavigator
import me.him188.ani.app.navigation.SubjectDetailPlaceholder
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_auto_download_check_all
import me.him188.ani.app.ui.lang.settings_auto_download_empty
import me.him188.ani.app.ui.lang.settings_auto_download_excluded
import me.him188.ani.app.ui.lang.settings_auto_download_excluded_add
import me.him188.ani.app.ui.lang.settings_auto_download_excluded_description
import me.him188.ani.app.ui.lang.settings_auto_download_interval
import me.him188.ani.app.ui.lang.settings_auto_download_metered
import me.him188.ani.app.ui.lang.settings_auto_download_metered_description
import me.him188.ani.app.ui.lang.settings_auto_download_options
import me.him188.ani.app.ui.lang.settings_auto_download_remove
import me.him188.ani.app.ui.lang.settings_auto_download_remove_confirm
import me.him188.ani.app.ui.lang.settings_auto_download_remove_description
import me.him188.ani.app.ui.lang.settings_auto_download_remove_title
import me.him188.ani.app.ui.lang.settings_auto_download_revision
import me.him188.ani.app.ui.lang.settings_auto_download_revision_description
import me.him188.ani.app.ui.lang.settings_auto_download_shows
import me.him188.ani.app.ui.lang.settings_auto_download_switch
import me.him188.ani.app.ui.lang.settings_danmaku_cancel
import me.him188.ani.app.ui.media.renderAutoDownloadStatus
import me.him188.ani.app.ui.settings.framework.components.SettingsScope
import me.him188.ani.app.ui.settings.framework.components.SliderItem
import me.him188.ani.app.ui.settings.framework.components.SwitchItem
import me.him188.ani.app.ui.settings.framework.components.TextItem
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatformTools
import kotlin.math.roundToInt

/**
 * 由应用自己下载新剧集的订阅和设置. 当前平台不支持时不显示.
 */
@Composable
internal fun SettingsScope.AutoDownloadGroup() {
    val koin = remember { KoinPlatformTools.defaultContext().getOrNull() } ?: return
    val service = remember { koin.getOrNull<AutoDownloadService>() } ?: return
    val store = remember { koin.get<SettingsRepository>().autoDownloadSettings }
    val subscriptions by service.subscriptions.collectAsStateWithLifecycle(null)
    val settings by store.flow.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    val navigator = LocalNavigator.current
    AutoDownloadGroup(
        // 加载完成前不显示, 避免闪现空列表和默认值
        subscriptions ?: return,
        settings ?: return,
        onUpdateSettings = { scope.launch { store.update(it) } },
        onUpdateSubscription = { scope.launch { service.subscribe(it) } },
        onRemove = { scope.launch { service.unsubscribe(it) } },
        onCheckAll = { scope.launch { service.checkNow() } },
        onOpenSubject = {
            navigator.navigateSubjectDetails(it.subjectId, SubjectDetailPlaceholder(it.subjectId, it.subjectName))
        },
    )
}

internal object AutoDownloadGroupTestTags {
    const val INTERVAL = "autoDownloadInterval"
    const val METERED = "autoDownloadMetered"
    const val REVISION = "autoDownloadRevision"
    const val EXCLUDED_INPUT = "autoDownloadExcludedInput"
    const val REMOVE_CONFIRM = "autoDownloadRemoveConfirm"
}

@Composable
internal fun SettingsScope.AutoDownloadGroup(
    subscriptions: List<AutoDownloadSubscriptionState>,
    settings: AutoDownloadSettings,
    onUpdateSettings: (AutoDownloadSettings.() -> AutoDownloadSettings) -> Unit,
    onUpdateSubscription: (AutoDownloadSubscription) -> Unit,
    onRemove: (subjectId: Int) -> Unit,
    onCheckAll: () -> Unit,
    onOpenSubject: (AutoDownloadSubscription) -> Unit,
) {
    var removing by remember { mutableStateOf<AutoDownloadSubscription?>(null) }
    removing?.let { subscription ->
        RemoveSubscriptionDialog(
            subscription.subjectName,
            onDismissRequest = { removing = null },
            onConfirm = {
                onRemove(subscription.subjectId)
                removing = null
            },
        )
    }

    val enabled = subscriptions.filter { it.subscription.enabled }
    Group(
        title = { Text(stringResource(Lang.settings_auto_download_shows)) },
        actions = if (enabled.isEmpty()) null else {
            {
                TextButton(onCheckAll, enabled = enabled.any { it.status != AutoDownloadStatus.Checking }) {
                    Text(stringResource(Lang.settings_auto_download_check_all))
                }
            }
        },
    ) {
        if (subscriptions.isEmpty()) {
            TextItem { Text(stringResource(Lang.settings_auto_download_empty)) }
        }
        subscriptions.forEach { state ->
            SubscriptionItem(
                state,
                onClick = { onOpenSubject(state.subscription) },
                onSetEnabled = { onUpdateSubscription(state.subscription.copy(enabled = it)) },
                onRemove = { removing = state.subscription },
            )
        }
    }
    OptionsGroup(settings, onUpdateSettings)
}

@Composable
private fun SettingsScope.SubscriptionItem(
    state: AutoDownloadSubscriptionState,
    onClick: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val name = state.subscription.subjectName
    Item(
        headlineContent = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.clickable(onClick = onClick),
        supportingContent = {
            val isFailed = state.subscription.enabled && state.status is AutoDownloadStatus.Failed
            Text(
                renderAutoDownloadStatus(state),
                color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val switchDescription = stringResource(Lang.settings_auto_download_switch, name)
                Switch(
                    state.subscription.enabled, onSetEnabled,
                    Modifier.semantics { contentDescription = switchDescription },
                )
                IconButton(onRemove) {
                    Icon(Icons.Rounded.Delete, stringResource(Lang.settings_auto_download_remove, name))
                }
            }
        },
    )
}

@Composable
private fun RemoveSubscriptionDialog(name: String, onDismissRequest: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest,
        confirmButton = {
            TextButton(onConfirm, Modifier.testTag(AutoDownloadGroupTestTags.REMOVE_CONFIRM)) {
                Text(
                    stringResource(Lang.settings_auto_download_remove_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = { TextButton(onDismissRequest) { Text(stringResource(Lang.settings_danmaku_cancel)) } },
        title = { Text(stringResource(Lang.settings_auto_download_remove_title)) },
        text = { Text(stringResource(Lang.settings_auto_download_remove_description, name)) },
    )
}

@Composable
private fun SettingsScope.OptionsGroup(
    settings: AutoDownloadSettings,
    onUpdate: (AutoDownloadSettings.() -> AutoDownloadSettings) -> Unit,
) {
    Group(title = { Text(stringResource(Lang.settings_auto_download_options)) }) {
        var hours by remember(settings.checkIntervalHours) {
            mutableFloatStateOf(settings.checkIntervalHours.toFloat())
        }
        SliderItem(
            value = hours,
            onValueChange = { hours = it },
            title = { Text(stringResource(Lang.settings_auto_download_interval)) },
            modifier = Modifier.testTag(AutoDownloadGroupTestTags.INTERVAL),
            valueRange = 1f..24f,
            steps = 22,
            onValueChangeFinished = {
                val new = hours.roundToInt()
                onUpdate { copy(checkIntervalHours = new) }
            },
            valueLabel = { Text(hours.roundToInt().toString()) },
        )
        SwitchItem(
            settings.allowMeteredNetwork,
            { onUpdate { copy(allowMeteredNetwork = it) } },
            title = { Text(stringResource(Lang.settings_auto_download_metered)) },
            modifier = Modifier.testTag(AutoDownloadGroupTestTags.METERED),
            description = { Text(stringResource(Lang.settings_auto_download_metered_description)) },
        )
        SwitchItem(
            settings.replaceWithRevision,
            { onUpdate { copy(replaceWithRevision = it) } },
            title = { Text(stringResource(Lang.settings_auto_download_revision)) },
            modifier = Modifier.testTag(AutoDownloadGroupTestTags.REVISION),
            description = { Text(stringResource(Lang.settings_auto_download_revision_description)) },
        )
        ExcludedKeywordsItem(
            settings.excludedKeywords,
            onAdd = { word ->
                onUpdate {
                    if (excludedKeywords.any { it.equals(word, ignoreCase = true) }) this
                    else copy(excludedKeywords = excludedKeywords + word)
                }
            },
            onRemove = { onUpdate { copy(excludedKeywords = excludedKeywords - it) } },
        )
    }
}

@Composable
private fun SettingsScope.ExcludedKeywordsItem(
    keywords: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    val add = {
        val word = input.trim()
        if (word.isNotEmpty()) onAdd(word)
        input = ""
    }
    Item(
        headlineContent = { Text(stringResource(Lang.settings_auto_download_excluded)) },
        supportingContent = {
            Column {
                Text(stringResource(Lang.settings_auto_download_excluded_description))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    keywords.forEach { word ->
                        InputChip(
                            selected = false,
                            onClick = { onRemove(word) },
                            label = { Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = {
                                Icon(
                                    Icons.Rounded.Close,
                                    stringResource(Lang.settings_auto_download_remove, word),
                                    Modifier.size(InputChipDefaults.IconSize),
                                )
                            },
                        )
                    }
                }
                OutlinedTextField(
                    input,
                    { input = it },
                    Modifier.fillMaxWidth().padding(top = 8.dp).testTag(AutoDownloadGroupTestTags.EXCLUDED_INPUT),
                    label = { Text(stringResource(Lang.settings_auto_download_excluded_add)) },
                    trailingIcon = {
                        IconButton(add, enabled = input.isNotBlank()) {
                            Icon(Icons.Rounded.Add, stringResource(Lang.settings_auto_download_excluded_add))
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions { add() },
                )
            }
        },
    )
}
