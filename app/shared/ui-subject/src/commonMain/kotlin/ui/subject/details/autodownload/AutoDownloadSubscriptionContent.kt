/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.subject.details.autodownload

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.domain.autodownload.AutoDownloadStatus
import me.him188.ani.app.domain.autodownload.AutoDownloadSubscriptionState
import me.him188.ani.app.tools.formatDateTime
import me.him188.ani.app.ui.foundation.animation.AniAnimatedVisibility
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.auto_download_aired
import me.him188.ani.app.ui.lang.auto_download_any
import me.him188.ani.app.ui.lang.auto_download_check_now
import me.him188.ani.app.ui.lang.auto_download_enable
import me.him188.ani.app.ui.lang.auto_download_enable_description
import me.him188.ani.app.ui.lang.auto_download_group
import me.him188.ani.app.ui.lang.auto_download_group_hint
import me.him188.ani.app.ui.lang.auto_download_last_checked
import me.him188.ani.app.ui.lang.auto_download_resolution
import me.him188.ani.app.ui.lang.auto_download_status_paused
import me.him188.ani.app.ui.lang.auto_download_subtitle_language
import me.him188.ani.app.ui.lang.auto_download_use_server
import me.him188.ani.app.ui.lang.subject_auto_download
import me.him188.ani.app.ui.media.rememberMediaDetailsStrings
import me.him188.ani.app.ui.media.renderAutoDownloadStatus
import me.him188.ani.app.ui.media.renderResolution
import me.him188.ani.app.ui.media.renderSubtitleLanguage
import me.him188.ani.datasources.api.topic.Resolution
import me.him188.ani.datasources.api.topic.SubtitleLanguage
import org.jetbrains.compose.resources.stringResource

private val resolutionIds = listOf(Resolution.R2160P, Resolution.R1080P, Resolution.R720P, Resolution.R480P).map { it.id }
private val subtitleLanguageIds = SubtitleLanguage.matchableEntries.map { it.id }

/** 由应用自己下载新剧集的设置, 底部是使用 Auto-Bangumi 服务器的入口. */
@Composable
internal fun AutoDownloadSubscriptionContent(
    vm: AutoDownloadSubscriptionViewModel,
    onUseServer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .imePadding()
            .padding(bottom = 16.dp),
    ) {
        Text(
            stringResource(Lang.subject_auto_download),
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        val isPaused = vm.state?.subscription?.enabled == false
        SwitchRow(
            vm.isOn, vm::setOn,
            title = stringResource(Lang.auto_download_enable),
            description = stringResource(
                if (isPaused) Lang.auto_download_status_paused else Lang.auto_download_enable_description,
            ),
            enabled = vm.isLoaded,
            modifier = Modifier.testTag(AutoDownloadTestTags.ENABLE),
        )
        val state = vm.state?.takeIf { it.subscription.enabled }
        AniAnimatedVisibility(state != null) {
            Column {
                if (state != null) {
                    StatusRow(state, vm::checkNow)
                    PreferenceItems(vm, state.subscription)
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        ListItem(
            headlineContent = { Text(stringResource(Lang.auto_download_use_server)) },
            modifier = Modifier.clickable(onClick = onUseServer).testTag(AutoDownloadTestTags.USE_SERVER),
            leadingContent = { Icon(Icons.Rounded.Dns, contentDescription = null) },
            trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@Composable
private fun SwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    ListItem(
        headlineContent = { Text(title) },
        modifier = modifier.toggleable(checked, enabled, Role.Switch, onValueChange = onCheckedChange),
        supportingContent = description?.let { { Text(it) } },
        trailingContent = { Switch(checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun StatusRow(state: AutoDownloadSubscriptionState, onCheckNow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                renderAutoDownloadStatus(state),
                Modifier.testTag(AutoDownloadTestTags.STATUS),
                color = if (state.status is AutoDownloadStatus.Failed) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
            )
            state.lastCheckedAt?.let {
                Text(
                    stringResource(Lang.auto_download_last_checked, formatDateTime(it)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        TextButton(onCheckNow, enabled = state.status != AutoDownloadStatus.Checking) {
            Text(stringResource(Lang.auto_download_check_now))
        }
    }
}

@Composable
private fun PreferenceItems(vm: AutoDownloadSubscriptionViewModel, subscription: AutoDownloadSubscription) {
    val mediaStrings = rememberMediaDetailsStrings()
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AllianceField(vm)
        PreferenceChips(
            stringResource(Lang.auto_download_resolution),
            subscription.resolution, resolutionIds,
            render = { renderResolution(it) },
            onSelect = { vm.update { copy(resolution = it) } },
            Modifier.testTag(AutoDownloadTestTags.RESOLUTION),
        )
        PreferenceChips(
            stringResource(Lang.auto_download_subtitle_language),
            subscription.subtitleLanguageId, subtitleLanguageIds,
            render = { renderSubtitleLanguage(it, mediaStrings) },
            onSelect = { vm.update { copy(subtitleLanguageId = it) } },
            Modifier.testTag(AutoDownloadTestTags.SUBTITLE_LANGUAGE),
        )
    }
    SwitchRow(
        subscription.downloadAired,
        { vm.update { copy(downloadAired = it) } },
        title = stringResource(Lang.auto_download_aired),
        modifier = Modifier.testTag(AutoDownloadTestTags.AIRED),
    )
}

@Composable
private fun AllianceField(vm: AutoDownloadSubscriptionViewModel) {
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    // 关闭弹窗时输入框不会先失去焦点
    DisposableEffect(vm) {
        onDispose { if (isFocused) vm.commitAlliance() }
    }
    Column {
        OutlinedTextField(
            vm.alliance,
            { vm.alliance = it },
            Modifier.fillMaxWidth()
                .onFocusChanged {
                    if (isFocused && !it.isFocused) vm.commitAlliance()
                    isFocused = it.isFocused
                }
                .testTag(AutoDownloadTestTags.ALLIANCE),
            label = { Text(stringResource(Lang.auto_download_group)) },
            supportingText = { Text(stringResource(Lang.auto_download_group_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { focusManager.clearFocus() },
        )
        if (vm.knownAlliances.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.knownAlliances.forEach { name ->
                    SuggestionChip({ vm.selectAlliance(name) }, label = { Text(name, maxLines = 1) })
                }
            }
        }
    }
}

@Composable
private fun PreferenceChips(
    title: String,
    selected: String?,
    options: List<String>,
    render: (String) -> String,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected == null, { onSelect(null) }, label = { Text(stringResource(Lang.auto_download_any)) })
            options.forEach { option ->
                FilterChip(option == selected, { onSelect(option) }, label = { Text(render(option)) })
            }
        }
    }
}
