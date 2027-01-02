/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.autodownload

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.data.models.preference.RemoteNotificationChannel
import me.him188.ani.app.data.models.preference.RemoteNotificationChannelType
import me.him188.ani.app.data.repository.user.Settings
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.autodownload.remote.RemoteNotificationResult
import me.him188.ani.app.domain.autodownload.remote.RemoteNotificationSender
import me.him188.ani.app.domain.usecase.GlobalKoin
import me.him188.ani.app.ui.foundation.AbstractViewModel
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.remote_notification_add
import me.him188.ani.app.ui.lang.remote_notification_bark_key
import me.him188.ani.app.ui.lang.remote_notification_bark_key_hint
import me.him188.ani.app.ui.lang.remote_notification_delete
import me.him188.ani.app.ui.lang.remote_notification_description
import me.him188.ani.app.ui.lang.remote_notification_discord_url
import me.him188.ani.app.ui.lang.remote_notification_discord_url_hint
import me.him188.ani.app.ui.lang.remote_notification_error_credentials
import me.him188.ani.app.ui.lang.remote_notification_error_other
import me.him188.ani.app.ui.lang.remote_notification_error_rejected
import me.him188.ani.app.ui.lang.remote_notification_error_unreachable
import me.him188.ani.app.ui.lang.remote_notification_gotify_server
import me.him188.ani.app.ui.lang.remote_notification_gotify_server_hint
import me.him188.ani.app.ui.lang.remote_notification_gotify_token
import me.him188.ani.app.ui.lang.remote_notification_gotify_token_hint
import me.him188.ani.app.ui.lang.remote_notification_group
import me.him188.ani.app.ui.lang.remote_notification_hide_secret
import me.him188.ani.app.ui.lang.remote_notification_invalid_topic
import me.him188.ani.app.ui.lang.remote_notification_invalid_url
import me.him188.ani.app.ui.lang.remote_notification_ntfy_token
import me.him188.ani.app.ui.lang.remote_notification_ntfy_token_hint
import me.him188.ani.app.ui.lang.remote_notification_ntfy_topic
import me.him188.ani.app.ui.lang.remote_notification_ntfy_topic_hint
import me.him188.ani.app.ui.lang.remote_notification_pushover_token
import me.him188.ani.app.ui.lang.remote_notification_pushover_token_hint
import me.him188.ani.app.ui.lang.remote_notification_pushover_user
import me.him188.ani.app.ui.lang.remote_notification_pushover_user_hint
import me.him188.ani.app.ui.lang.remote_notification_save
import me.him188.ani.app.ui.lang.remote_notification_server_optional
import me.him188.ani.app.ui.lang.remote_notification_server_optional_hint
import me.him188.ani.app.ui.lang.remote_notification_show_secret
import me.him188.ani.app.ui.lang.remote_notification_telegram_chat
import me.him188.ani.app.ui.lang.remote_notification_telegram_chat_hint
import me.him188.ani.app.ui.lang.remote_notification_telegram_token
import me.him188.ani.app.ui.lang.remote_notification_telegram_token_hint
import me.him188.ani.app.ui.lang.remote_notification_test
import me.him188.ani.app.ui.lang.remote_notification_test_success
import me.him188.ani.app.ui.lang.remote_notification_type_webhook
import me.him188.ani.app.ui.lang.remote_notification_webhook_url
import me.him188.ani.app.ui.lang.remote_notification_webhook_url_hint
import me.him188.ani.app.ui.lang.settings_danmaku_cancel
import me.him188.ani.app.ui.settings.framework.components.SettingsScope
import me.him188.ani.app.ui.settings.framework.components.SwitchItem
import me.him188.ani.app.ui.settings.framework.components.TextItem
import me.him188.ani.app.ui.settings.tabs.autodownload.RemoteNotificationField.TARGET
import me.him188.ani.app.ui.settings.tabs.autodownload.RemoteNotificationField.TOKEN
import me.him188.ani.app.ui.settings.tabs.autodownload.RemoteNotificationField.URL
import me.him188.ani.utils.platform.Uuid
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * 远程通知渠道的列表和正在编辑的渠道.
 *
 * 编辑中的内容包含凭据, 所以保存在这里而不是 `rememberSaveable`, 后者会被系统写入磁盘.
 */
@Stable
internal class RemoteNotificationViewModel(
    private val settings: Settings<EpisodeNotificationSettings>,
    private val sendTest: suspend (RemoteNotificationChannel) -> RemoteNotificationResult,
) : AbstractViewModel() {
    val channels: Flow<List<RemoteNotificationChannel>> = settings.flow.map { it.remoteChannels }

    var editing by mutableStateOf<RemoteNotificationChannel?>(null)
        private set
    var isNew by mutableStateOf(false)
        private set
    var isTesting by mutableStateOf(false)
        private set
    var testResult by mutableStateOf<RemoteNotificationResult?>(null)
        private set
    private var testJob: Job? = null

    fun add(type: RemoteNotificationChannelType) {
        resetTest()
        editing = RemoteNotificationChannel(id = Uuid.randomString(), type = type)
        isNew = true
    }

    fun edit(channel: RemoteNotificationChannel) {
        resetTest()
        editing = channel
        isNew = false
    }

    fun updateEditing(channel: RemoteNotificationChannel) {
        resetTest()
        editing = channel
    }

    fun closeEditor() {
        resetTest()
        editing = null
    }

    fun save(channel: RemoteNotificationChannel) = updateChannels { channels ->
        if (channels.any { it.id == channel.id }) {
            channels.map { if (it.id == channel.id) channel else it }
        } else {
            channels + channel
        }
    }

    fun delete(channel: RemoteNotificationChannel) = updateChannels { channels ->
        channels.filter { it.id != channel.id }
    }

    fun test(channel: RemoteNotificationChannel) {
        resetTest()
        isTesting = true
        testJob = viewModelScope.launch {
            testResult = sendTest(channel)
            isTesting = false
        }
    }

    private fun resetTest() {
        testJob?.cancel()
        isTesting = false
        testResult = null
    }

    private fun updateChannels(block: (List<RemoteNotificationChannel>) -> List<RemoteNotificationChannel>) {
        viewModelScope.launch {
            settings.update { copy(remoteChannels = block(remoteChannels)) }
        }
    }
}

internal object RemoteNotificationTestTags {
    const val ADD = "RemoteNotificationAdd"
    const val TEST = "RemoteNotificationTest"
    const val TEST_RESULT = "RemoteNotificationTestResult"
    const val SAVE = "RemoteNotificationSave"
    const val DELETE = "RemoteNotificationDelete"
    fun type(type: RemoteNotificationChannelType) = "RemoteNotificationType-$type"
    fun channel(id: String) = "RemoteNotificationChannel-$id"
    fun field(field: RemoteNotificationField) = "RemoteNotificationField-$field"
}

internal enum class RemoteNotificationField { URL, TOKEN, TARGET }

/**
 * 编辑 [field] 的输入框.
 * @param secret 是否遮盖内容
 */
private class FieldSpec(
    val field: RemoteNotificationField,
    val label: StringResource,
    val hint: StringResource,
    val secret: Boolean = false,
    val optional: Boolean = false,
    val placeholder: String? = null,
)

private val RemoteNotificationChannelType.fields: List<FieldSpec>
    get() = when (this) {
        RemoteNotificationChannelType.TELEGRAM -> listOf(
            FieldSpec(TOKEN, Lang.remote_notification_telegram_token, Lang.remote_notification_telegram_token_hint, secret = true),
            FieldSpec(TARGET, Lang.remote_notification_telegram_chat, Lang.remote_notification_telegram_chat_hint),
        )

        RemoteNotificationChannelType.DISCORD -> listOf(
            FieldSpec(URL, Lang.remote_notification_discord_url, Lang.remote_notification_discord_url_hint, secret = true),
        )

        RemoteNotificationChannelType.NTFY -> listOf(
            FieldSpec(TARGET, Lang.remote_notification_ntfy_topic, Lang.remote_notification_ntfy_topic_hint),
            optionalServer(RemoteNotificationSender.DEFAULT_NTFY_SERVER),
            FieldSpec(
                TOKEN, Lang.remote_notification_ntfy_token, Lang.remote_notification_ntfy_token_hint,
                secret = true, optional = true,
            ),
        )

        RemoteNotificationChannelType.GOTIFY -> listOf(
            FieldSpec(URL, Lang.remote_notification_gotify_server, Lang.remote_notification_gotify_server_hint),
            FieldSpec(TOKEN, Lang.remote_notification_gotify_token, Lang.remote_notification_gotify_token_hint, secret = true),
        )

        RemoteNotificationChannelType.PUSHOVER -> listOf(
            FieldSpec(TARGET, Lang.remote_notification_pushover_user, Lang.remote_notification_pushover_user_hint, secret = true),
            FieldSpec(TOKEN, Lang.remote_notification_pushover_token, Lang.remote_notification_pushover_token_hint, secret = true),
        )

        RemoteNotificationChannelType.BARK -> listOf(
            FieldSpec(TOKEN, Lang.remote_notification_bark_key, Lang.remote_notification_bark_key_hint, secret = true),
            optionalServer(RemoteNotificationSender.DEFAULT_BARK_SERVER),
        )

        RemoteNotificationChannelType.WEBHOOK -> listOf(
            FieldSpec(URL, Lang.remote_notification_webhook_url, Lang.remote_notification_webhook_url_hint, secret = true),
        )
    }

private fun optionalServer(default: String) = FieldSpec(
    URL, Lang.remote_notification_server_optional, Lang.remote_notification_server_optional_hint,
    optional = true, placeholder = default,
)

private operator fun RemoteNotificationChannel.get(field: RemoteNotificationField): String = when (field) {
    URL -> url
    TOKEN -> token
    TARGET -> target
}

private fun RemoteNotificationChannel.with(field: RemoteNotificationField, value: String) = when (field) {
    URL -> copy(url = value)
    TOKEN -> copy(token = value)
    TARGET -> copy(target = value)
}

private val urlRegex = Regex("""https?://[^\s/?#]+\S*""", RegexOption.IGNORE_CASE)
private val ntfyTopicRegex = Regex("[-_A-Za-z0-9]{1,64}")

/**
 * 内容格式错误时返回说明. 空内容不算格式错误.
 */
private fun RemoteNotificationChannel.formatError(field: RemoteNotificationField): StringResource? {
    val value = this[field]
    return when {
        value.isEmpty() -> null
        field == URL && !urlRegex.matches(value) -> Lang.remote_notification_invalid_url
        field == TARGET && type == RemoteNotificationChannelType.NTFY && !ntfyTopicRegex.matches(value) ->
            Lang.remote_notification_invalid_topic

        else -> null
    }
}

private val RemoteNotificationChannel.isComplete: Boolean
    get() = type.fields.all { (it.optional || this[it.field].isNotEmpty()) && formatError(it.field) == null }

@Composable
private fun RemoteNotificationChannelType.displayName(): String = when (this) {
    RemoteNotificationChannelType.TELEGRAM -> "Telegram"
    RemoteNotificationChannelType.DISCORD -> "Discord"
    RemoteNotificationChannelType.NTFY -> "ntfy"
    RemoteNotificationChannelType.GOTIFY -> "Gotify"
    RemoteNotificationChannelType.PUSHOVER -> "Pushover"
    RemoteNotificationChannelType.BARK -> "Bark"
    RemoteNotificationChannelType.WEBHOOK -> stringResource(Lang.remote_notification_type_webhook)
}

/**
 * 通过 Koin 获取依赖. 测试传入自己的 [vm].
 */
@Composable
internal fun SettingsScope.RemoteNotificationGroup(
    vm: RemoteNotificationViewModel = viewModel {
        RemoteNotificationViewModel(
            GlobalKoin.get<SettingsRepository>().episodeNotificationSettings,
            sendTest = { GlobalKoin.get<RemoteNotificationSender>().sendTest(it) },
        )
    },
) {
    val channels by vm.channels.collectAsStateWithLifecycle(emptyList())
    Group(
        title = { Text(stringResource(Lang.remote_notification_group)) },
        description = { Text(stringResource(Lang.remote_notification_description)) },
    ) {
        for (channel in channels) {
            // 区分同类渠道. 遮盖的内容不显示在列表中
            val detail = channel.type.fields.firstOrNull { !it.secret && !it.optional }?.let { channel[it.field] }
            SwitchItem(
                onClick = { vm.edit(channel) },
                title = { Text(channel.type.displayName()) },
                modifier = Modifier.testTag(RemoteNotificationTestTags.channel(channel.id)),
                description = detail?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
            ) {
                Switch(channel.enabled, { vm.save(channel.copy(enabled = it)) })
            }
        }
        Box {
            var showTypes by remember { mutableStateOf(false) }
            TextItem(
                Modifier.testTag(RemoteNotificationTestTags.ADD),
                icon = { Icon(Icons.Rounded.Add, null) },
                onClick = { showTypes = true },
            ) { Text(stringResource(Lang.remote_notification_add)) }
            DropdownMenu(showTypes, { showTypes = false }) {
                for (type in RemoteNotificationChannelType.entries) {
                    DropdownMenuItem(
                        text = { Text(type.displayName()) },
                        onClick = {
                            showTypes = false
                            vm.add(type)
                        },
                        modifier = Modifier.testTag(RemoteNotificationTestTags.type(type)),
                    )
                }
            }
        }
    }
    vm.editing?.let { RemoteNotificationEditor(vm, it) }
}

@Composable
private fun RemoteNotificationEditor(vm: RemoteNotificationViewModel, channel: RemoteNotificationChannel) {
    AlertDialog(
        onDismissRequest = vm::closeEditor,
        title = { Text(channel.type.displayName()) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (spec in channel.type.fields) {
                    key(spec.field) {
                        RemoteNotificationTextField(channel, spec) { vm.updateEditing(channel.with(spec.field, it.trim())) }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { vm.test(channel) },
                        modifier = Modifier.testTag(RemoteNotificationTestTags.TEST),
                        enabled = channel.isComplete && !vm.isTesting,
                    ) { Text(stringResource(Lang.remote_notification_test)) }
                    if (vm.isTesting) CircularProgressIndicator(Modifier.size(24.dp))
                }
                vm.testResult?.let { result ->
                    Text(
                        renderResult(result),
                        Modifier.testTag(RemoteNotificationTestTags.TEST_RESULT)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        color = when (result) {
                            RemoteNotificationResult.Success -> MaterialTheme.colorScheme.primary
                            is RemoteNotificationResult.Failure -> MaterialTheme.colorScheme.error
                        },
                    )
                }
                if (!vm.isNew) {
                    TextButton(
                        onClick = {
                            vm.delete(channel)
                            vm.closeEditor()
                        },
                        modifier = Modifier.testTag(RemoteNotificationTestTags.DELETE),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text(stringResource(Lang.remote_notification_delete)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    vm.save(channel)
                    vm.closeEditor()
                },
                modifier = Modifier.testTag(RemoteNotificationTestTags.SAVE),
                enabled = channel.isComplete,
            ) { Text(stringResource(Lang.remote_notification_save)) }
        },
        dismissButton = {
            TextButton(vm::closeEditor) { Text(stringResource(Lang.settings_danmaku_cancel)) }
        },
    )
}

@Composable
private fun RemoteNotificationTextField(
    channel: RemoteNotificationChannel,
    spec: FieldSpec,
    onValueChange: (String) -> Unit,
) {
    var reveal by remember { mutableStateOf(false) }
    val error = channel.formatError(spec.field)
    OutlinedTextField(
        channel[spec.field],
        onValueChange,
        Modifier.fillMaxWidth().testTag(RemoteNotificationTestTags.field(spec.field)),
        label = { Text(stringResource(spec.label)) },
        placeholder = spec.placeholder?.let { { Text(it) } },
        supportingText = { Text(stringResource(error ?: spec.hint)) },
        trailingIcon = if (spec.secret) {
            {
                IconButton({ reveal = !reveal }) {
                    Icon(
                        if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        stringResource(if (reveal) Lang.remote_notification_hide_secret else Lang.remote_notification_show_secret),
                    )
                }
            }
        } else null,
        isError = error != null,
        visualTransformation = if (spec.secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                spec.secret -> KeyboardType.Password
                spec.field == URL -> KeyboardType.Uri
                else -> KeyboardType.Ascii
            },
        ),
        singleLine = true,
    )
}

@Composable
private fun renderResult(result: RemoteNotificationResult): String = when (result) {
    RemoteNotificationResult.Success -> stringResource(Lang.remote_notification_test_success)
    RemoteNotificationResult.WrongCredentials -> stringResource(Lang.remote_notification_error_credentials)
    RemoteNotificationResult.Unreachable -> stringResource(Lang.remote_notification_error_unreachable)
    is RemoteNotificationResult.Rejected ->
        stringResource(Lang.remote_notification_error_rejected, result.statusCode.toString())

    RemoteNotificationResult.Other -> stringResource(Lang.remote_notification_error_other)
}
