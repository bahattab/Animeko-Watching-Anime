/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.media.torrent.peer

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import me.him188.ani.app.data.models.preference.TorrentPeerConfig
import me.him188.ani.app.domain.torrent.peer.PeerFilterSubscription
import me.him188.ani.app.ui.foundation.animation.AniAnimatedVisibility
import me.him188.ani.app.ui.foundation.animation.LocalAniMotionScheme
import me.him188.ani.app.ui.foundation.rememberBackgroundScope
import me.him188.ani.app.ui.foundation.text.ProvideTextStyleContentColor
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_peer_autosave_hint
import me.him188.ani.app.ui.lang.settings_peer_blacklist
import me.him188.ani.app.ui.lang.settings_peer_blacklist_description
import me.him188.ani.app.ui.lang.settings_peer_blacklist_settings
import me.him188.ani.app.ui.lang.settings_peer_blacklist_settings_description
import me.him188.ani.app.ui.lang.settings_peer_filter_client
import me.him188.ani.app.ui.lang.settings_peer_filter_client_help
import me.him188.ani.app.ui.lang.settings_peer_filter_id
import me.him188.ani.app.ui.lang.settings_peer_filter_id_help
import me.him188.ani.app.ui.lang.settings_peer_filter_invalid_id
import me.him188.ani.app.ui.lang.settings_peer_filter_invalid_id_description
import me.him188.ani.app.ui.lang.settings_peer_filter_ip
import me.him188.ani.app.ui.lang.settings_peer_filter_ip_help
import me.him188.ani.app.ui.lang.settings_peer_local_rules
import me.him188.ani.app.ui.lang.settings_peer_local_rules_description
import me.him188.ani.app.ui.lang.settings_peer_rules
import me.him188.ani.app.ui.lang.settings_peer_sub_load_error
import me.him188.ani.app.ui.lang.settings_peer_sub_not_loaded
import me.him188.ani.app.ui.lang.settings_peer_sub_stats
import me.him188.ani.app.ui.lang.settings_peer_sub_update_error
import me.him188.ani.app.ui.lang.settings_peer_subs
import me.him188.ani.app.ui.lang.settings_peer_subs_builtin
import me.him188.ani.app.ui.lang.settings_peer_subs_refresh
import me.him188.ani.app.ui.richtext.RichText
import me.him188.ani.app.ui.richtext.rememberBBCodeRichTextState
import me.him188.ani.app.ui.settings.SettingsTab
import me.him188.ani.app.ui.settings.framework.components.SwitchItem
import me.him188.ani.app.ui.settings.framework.components.TextItem
import me.him188.ani.app.ui.settings.mediasource.rss.SaveableStorage
import org.jetbrains.compose.resources.stringResource

@Composable
private fun BBCodeSupportingText(text: String, modifier: Modifier = Modifier) {
    val richTextState = rememberBBCodeRichTextState(text)
    RichText(richTextState.elements, modifier)
}

@Composable
private fun RuleEditItem(
    content: String,
    enabled: Boolean,
    supportingTextBBCode: String,
    onContentChange: (String) -> Unit,
    textFieldShape: Shape = MaterialTheme.shapes.extraSmall
) {
    val listItemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
    ListItem(
        headlineContent = {
            OutlinedTextField(
                value = content,
                enabled = enabled,
                label = { Text(stringResource(Lang.settings_peer_rules)) },
                maxLines = 8,
                onValueChange = onContentChange,
                shape = textFieldShape,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        colors = listItemColors,
        supportingContent = {
            BBCodeSupportingText(supportingTextBBCode, Modifier.padding(8.dp))
        },
    )
}

@Composable
private fun renderLastLoaded(lastLoaded: PeerFilterSubscription.LastLoaded?): String {
    val stat = lastLoaded?.ruleStat
    val error = lastLoaded?.error

    if (lastLoaded == null || (stat == null && error == null)) {
        return stringResource(Lang.settings_peer_sub_not_loaded)
    }

    val statText = stat?.let {
        stringResource(
            Lang.settings_peer_sub_stats,
            it.ipRuleCount.toString(),
            it.idRuleCount.toString(),
            it.clientRuleCount.toString(),
        )
    }
    val errorText = error?.let {
        stringResource(
            if (stat == null) Lang.settings_peer_sub_load_error else Lang.settings_peer_sub_update_error,
            it.toString(),
        )
    }
    return listOfNotNull(statText, errorText).joinToString("\n")
}

@Composable
fun PeerFilterEditPane(
    state: PeerFilterSettingsState,
    showIpBlockingItem: Boolean,
    onClickIpBlockSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val list by state.subscriptions.collectAsStateWithLifecycle()

    SettingsTab(modifier.verticalScroll(rememberScrollState())) {
        Group(
            title = { Text(stringResource(Lang.settings_peer_subs)) },
            actions = {
                val updatingSubs by state.updatingSubs.collectAsStateWithLifecycle(false)
                AnimatedContent(
                    updatingSubs,
                    transitionSpec = LocalAniMotionScheme.current.animatedContent.standard,
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    if (it) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                    } else {
                        IconButton({ state.updateSubs() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(Lang.settings_peer_subs_refresh))
                        }
                    }
                }
            },
        ) {
            val builtInSub = list.firstOrNull()
            val onCheckedChange by rememberUpdatedState { it: Boolean ->
                if (builtInSub != null) state.toggleSub(builtInSub.subscriptionId, it)
            }

            SwitchItem(
                onClick = { onCheckedChange(!(builtInSub?.enabled ?: false)) },
                title = { Text(stringResource(Lang.settings_peer_subs_builtin)) },
                description = { Text(renderLastLoaded(list.firstOrNull()?.lastLoaded)) },
            ) {
                Switch(
                    builtInSub?.enabled ?: false,
                    onCheckedChange = onCheckedChange,
                    enabled = builtInSub != null,
                )
            }
        }

        Group(
            title = { Text(stringResource(Lang.settings_peer_local_rules)) },
            description = { Text(stringResource(Lang.settings_peer_local_rules_description)) },
        ) {
            SwitchItem(
                title = { Text(stringResource(Lang.settings_peer_filter_ip)) },
                checked = state.ipFilterEnabled,
                onCheckedChange = { state.ipFilterEnabled = it },
            )
            AniAnimatedVisibility(visible = state.ipFilterEnabled) {
                RuleEditItem(
                    content = state.ipFiltersPattern,
                    enabled = true,
                    supportingTextBBCode = stringResource(Lang.settings_peer_filter_ip_help),
                    onContentChange = { state.ipFiltersPattern = it },
                )
            }

            SwitchItem(
                title = { Text(stringResource(Lang.settings_peer_filter_id)) },
                checked = state.idFilterEnabled,
                onCheckedChange = { state.idFilterEnabled = it },
            )
            AniAnimatedVisibility(visible = state.idFilterEnabled) {
                Column {
                    RuleEditItem(
                        content = state.idFiltersRegex,
                        enabled = true,
                        supportingTextBBCode = stringResource(
                            Lang.settings_peer_filter_id_help,
                            """[code]\-HP\d{4}\-[/code]""",
                        ),
                        onContentChange = { state.idFiltersRegex = it },
                    )
                    SwitchItem(
                        title = { Text(stringResource(Lang.settings_peer_filter_invalid_id)) },
                        checked = state.blockInvalidId,
                        onCheckedChange = { state.blockInvalidId = it },
                        description = {
                            BBCodeSupportingText(stringResource(Lang.settings_peer_filter_invalid_id_description))
                        },
                    )
                }
            }

            SwitchItem(
                title = { Text(stringResource(Lang.settings_peer_filter_client)) },
                checked = state.clientFilterEnabled,
                onCheckedChange = { state.clientFilterEnabled = it },
            )
            AniAnimatedVisibility(visible = state.clientFilterEnabled) {
                RuleEditItem(
                    content = state.clientFiltersRegex,
                    enabled = true,
                    supportingTextBBCode = stringResource(
                        Lang.settings_peer_filter_client_help,
                        """[code]go\.torrent(\sdev)?[/code]""",
                    ),
                    onContentChange = { state.clientFiltersRegex = it },
                )
            }

            AniAnimatedVisibility(visible = showIpBlockingItem) {
                Group(
                    title = { Text(stringResource(Lang.settings_peer_blacklist)) },
                    description = { Text(stringResource(Lang.settings_peer_blacklist_description)) },
                ) {
                    TextItem(
                        title = { Text(stringResource(Lang.settings_peer_blacklist_settings)) },
                        description = { Text(stringResource(Lang.settings_peer_blacklist_settings_description)) },
                        action = {
                            IconButton(onClickIpBlockSettings) {
                                Icon(Icons.Rounded.ArrowOutward, null)
                            }
                        },
                        onClick = onClickIpBlockSettings,
                    )
                }
            }

            TextItem {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.End,
                ) {
                    ProvideTextStyleContentColor(
                        MaterialTheme.typography.labelMedium,
                        MaterialTheme.colorScheme.outline,
                    ) {
                        Text(stringResource(Lang.settings_peer_autosave_hint))
                    }
                }
            }
        }
    }
}

@Preview
@Composable
fun PreviewPeerFilterEditPane() {
    val config = remember { mutableStateOf(TorrentPeerConfig.Default) }
    val scope = rememberBackgroundScope()
    val state = remember {
        PeerFilterSettingsState(
            MutableStateFlow(emptyList()),
            SaveableStorage(config, { config.value = it }, MutableStateFlow(false)),
            scope.backgroundScope,
            { },
            { _, _ -> },
        )
    }
    PeerFilterEditPane(
        state = state,
        showIpBlockingItem = true,
        onClickIpBlockSettings = { },
    )
}