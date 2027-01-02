/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.autodownload

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.launch
import me.him188.ani.app.data.models.preference.MediaLibraryServer
import me.him188.ani.app.data.models.preference.MediaLibraryServerType
import me.him188.ani.app.data.models.preference.MediaLibrarySettings
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.autodownload.library.MediaLibrary
import me.him188.ani.app.domain.autodownload.library.MediaLibraryDirectoryProblem
import me.him188.ani.app.domain.autodownload.library.MediaLibraryOrganizeState
import me.him188.ani.app.domain.autodownload.library.MediaServerResult
import me.him188.ani.app.domain.autodownload.library.mediaLibraryExamplePath
import me.him188.ani.app.ui.foundation.animation.AniAnimatedVisibility
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.media_library
import me.him188.ani.app.ui.lang.media_library_choose_folder
import me.him188.ani.app.ui.lang.media_library_enable
import me.him188.ani.app.ui.lang.media_library_enable_description
import me.him188.ani.app.ui.lang.media_library_example
import me.him188.ani.app.ui.lang.media_library_example_title
import me.him188.ani.app.ui.lang.media_library_folder
import me.him188.ani.app.ui.lang.media_library_folder_description
import me.him188.ani.app.ui.lang.media_library_folder_inside_downloads
import me.him188.ani.app.ui.lang.media_library_folder_invalid
import me.him188.ani.app.ui.lang.media_library_folder_not_chosen
import me.him188.ani.app.ui.lang.media_library_folder_not_found
import me.him188.ani.app.ui.lang.media_library_folder_not_writable
import me.him188.ani.app.ui.lang.media_library_nfo
import me.him188.ani.app.ui.lang.media_library_nfo_description
import me.him188.ani.app.ui.lang.media_library_organize
import me.him188.ani.app.ui.lang.media_library_organize_added
import me.him188.ani.app.ui.lang.media_library_organize_already
import me.him188.ani.app.ui.lang.media_library_organize_conflicts
import me.him188.ani.app.ui.lang.media_library_organize_failed
import me.him188.ani.app.ui.lang.media_library_organize_progress
import me.him188.ani.app.ui.lang.media_library_organize_skipped
import me.him188.ani.app.ui.lang.media_library_server
import me.him188.ani.app.ui.lang.media_library_server_address
import me.him188.ani.app.ui.lang.media_library_server_description
import me.him188.ani.app.ui.lang.media_library_server_key
import me.him188.ani.app.ui.lang.media_library_server_none
import me.him188.ani.app.ui.lang.media_library_server_ok
import me.him188.ani.app.ui.lang.media_library_server_test
import me.him188.ani.app.ui.lang.media_library_server_testing
import me.him188.ani.app.ui.lang.media_library_server_token
import me.him188.ani.app.ui.lang.media_library_server_unauthorized
import me.him188.ani.app.ui.lang.media_library_server_unexpected
import me.him188.ani.app.ui.lang.media_library_server_unreachable
import me.him188.ani.app.ui.settings.framework.components.DropdownItem
import me.him188.ani.app.ui.settings.framework.components.RowButtonItem
import me.him188.ani.app.ui.settings.framework.components.SettingsScope
import me.him188.ani.app.ui.settings.framework.components.SwitchItem
import me.him188.ani.app.ui.settings.framework.components.TextFieldItem
import me.him188.ani.app.ui.settings.framework.components.TextItem
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatformTools

/**
 * 媒体库整理的设置. 当前平台没有 [MediaLibrary] 时不显示.
 */
@Composable
internal fun SettingsScope.MediaLibraryGroup() {
    val koin = remember { KoinPlatformTools.defaultContext().getOrNull() } ?: return
    val library = remember(koin) { koin.getOrNull<MediaLibrary>() } ?: return
    val repository = remember(koin) { koin.get<SettingsRepository>().mediaLibrarySettings }
    val settings by repository.flow.collectAsStateWithLifecycle(null)
    val organizeState by library.organizeState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    MediaLibraryGroup(
        settings = settings ?: return,
        onUpdate = { update -> scope.launch { repository.update(update) } },
        organizeState = organizeState,
        onOrganize = library::organizeAll,
        checkDirectory = library::checkDirectory,
        testServer = library::testServer,
    )
}

internal object MediaLibraryGroupTestTags {
    const val SWITCH = "mediaLibrarySwitch"
    const val FOLDER = "mediaLibraryFolder"
    const val NFO = "mediaLibraryNfo"
    const val SERVER = "mediaLibraryServer"
    const val ADDRESS = "mediaLibraryAddress"
    const val API_KEY = "mediaLibraryApiKey"
    const val TEST = "mediaLibraryTest"
    const val ORGANIZE = "mediaLibraryOrganize"
}

@Composable
internal fun SettingsScope.MediaLibraryGroup(
    settings: MediaLibrarySettings,
    onUpdate: (MediaLibrarySettings.() -> MediaLibrarySettings) -> Unit,
    organizeState: MediaLibraryOrganizeState,
    onOrganize: () -> Unit,
    checkDirectory: suspend (String) -> MediaLibraryDirectoryProblem?,
    testServer: suspend (MediaLibraryServer) -> MediaServerResult,
) {
    Group(title = { Text(stringResource(Lang.media_library)) }, useThinHeader = true) {
        SwitchItem(
            checked = settings.enabled,
            onCheckedChange = { onUpdate { copy(enabled = it) } },
            modifier = Modifier.testTag(MediaLibraryGroupTestTags.SWITCH),
            title = { Text(stringResource(Lang.media_library_enable)) },
            description = { Text(stringResource(Lang.media_library_enable_description)) },
        )
        AniAnimatedVisibility(settings.enabled) {
            Column {
                DirectoryItems(settings.directory, { onUpdate { copy(directory = it) } }, checkDirectory)
                SwitchItem(
                    checked = settings.writeNfo,
                    onCheckedChange = { onUpdate { copy(writeNfo = it) } },
                    modifier = Modifier.testTag(MediaLibraryGroupTestTags.NFO),
                    title = { Text(stringResource(Lang.media_library_nfo)) },
                    description = { Text(stringResource(Lang.media_library_nfo_description)) },
                )
                ServerItems(settings.server, { onUpdate { copy(server = it) } }, testServer)
                OrganizeItem(organizeState, enabled = settings.directory.isNotEmpty(), onOrganize)
            }
        }
    }
}

@Composable
private fun SettingsScope.DirectoryItems(
    directory: String,
    onChange: (String) -> Unit,
    checkDirectory: suspend (String) -> MediaLibraryDirectoryProblem?,
) {
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<MediaLibraryDirectoryProblem?>(null) }
    LaunchedEffect(directory) {
        problem = if (directory.isEmpty()) null else checkDirectory(directory)
    }
    TextFieldItem(
        value = directory,
        title = { Text(stringResource(Lang.media_library_folder)) },
        modifier = Modifier.testTag(MediaLibraryGroupTestTags.FOLDER),
        placeholder = { Text(stringResource(Lang.media_library_folder_not_chosen)) },
        exposedItem = { Text(it.leftToRight()) },
        textFieldDescription = { Text(stringResource(Lang.media_library_folder_description)) },
        sanitizeValue = { it.trim() },
        isErrorProvider = { it.isEmpty() },
        onValueChangeCompleted = { path ->
            scope.launch {
                problem = checkDirectory(path)
                if (problem == null) onChange(path)
            }
        },
        extra = { editingValue ->
            val picker = rememberDirectoryPickerLauncher { chosen ->
                if (chosen != null) editingValue.value = chosen.path
            }
            OutlinedButton({ picker.launch() }) {
                Text(stringResource(Lang.media_library_choose_folder))
            }
        },
    )
    problem?.let {
        TextItem { Text(renderDirectoryProblem(it), color = MaterialTheme.colorScheme.error) }
    }
    if (directory.isNotEmpty()) {
        val title = stringResource(Lang.media_library_example_title)
        TextItem(
            description = { Text(mediaLibraryExamplePath(directory, title, year = 2023).leftToRight()) },
        ) {
            Text(stringResource(Lang.media_library_example))
        }
    }
}

@Composable
private fun SettingsScope.ServerItems(
    server: MediaLibraryServer?,
    onChange: (MediaLibraryServer?) -> Unit,
    testServer: suspend (MediaLibraryServer) -> MediaServerResult,
) {
    DropdownItem(
        selected = { server?.type },
        values = { listOf(null) + MediaLibraryServerType.entries },
        itemText = {
            Text(
                when (it) {
                    null -> stringResource(Lang.media_library_server_none)
                    MediaLibraryServerType.JELLYFIN -> "Jellyfin"
                    MediaLibraryServerType.EMBY -> "Emby"
                    MediaLibraryServerType.PLEX -> "Plex"
                },
            )
        },
        // 地址和密钥属于原来的服务器, 不能发送给新选择的服务器
        onSelect = { type ->
            if (type != server?.type) onChange(type?.let { MediaLibraryServer(it, url = "", apiKey = "") })
        },
        modifier = Modifier.testTag(MediaLibraryGroupTestTags.SERVER),
        title = { Text(stringResource(Lang.media_library_server)) },
        description = { Text(stringResource(Lang.media_library_server_description)) },
    )
    if (server == null) return
    TextFieldItem(
        value = server.url,
        title = { Text(stringResource(Lang.media_library_server_address)) },
        modifier = Modifier.testTag(MediaLibraryGroupTestTags.ADDRESS),
        placeholder = {
            val port = if (server.type == MediaLibraryServerType.PLEX) 32400 else 8096
            Text("http://192.168.1.10:$port".leftToRight())
        },
        exposedItem = { Text(it.leftToRight()) },
        sanitizeValue = { it.trim() },
        onValueChangeCompleted = { onChange(server.copy(url = it)) },
    )
    TextFieldItem(
        value = server.apiKey,
        title = {
            Text(
                if (server.type == MediaLibraryServerType.PLEX) stringResource(Lang.media_library_server_token)
                else stringResource(Lang.media_library_server_key),
            )
        },
        modifier = Modifier.testTag(MediaLibraryGroupTestTags.API_KEY),
        sanitizeValue = { it.trim() },
        onValueChangeCompleted = { onChange(server.copy(apiKey = it)) },
        exposedItem = { if (it.isNotEmpty()) Text("••••••") },
        visualTransformation = PasswordVisualTransformation(),
        showVisibilityToggle = true,
    )

    val scope = rememberCoroutineScope()
    var isTesting by remember(server) { mutableStateOf(false) }
    var result by remember(server) { mutableStateOf<MediaServerResult?>(null) }
    RowButtonItem(
        onClick = {
            isTesting = true
            result = null
            scope.launch {
                result = testServer(server)
                isTesting = false
            }
        },
        modifier = Modifier.testTag(MediaLibraryGroupTestTags.TEST),
        enabled = !isTesting && server.url.isNotEmpty() && server.apiKey.isNotEmpty(),
        description = when {
            isTesting -> {
                { Text(stringResource(Lang.media_library_server_testing)) }
            }

            else -> result?.let { { Text(renderServerResult(it)) } }
        },
    ) {
        Text(stringResource(Lang.media_library_server_test))
    }
}

@Composable
private fun SettingsScope.OrganizeItem(
    state: MediaLibraryOrganizeState,
    enabled: Boolean,
    onOrganize: () -> Unit,
) {
    RowButtonItem(
        onClick = onOrganize,
        modifier = Modifier.testTag(MediaLibraryGroupTestTags.ORGANIZE),
        enabled = enabled && state !is MediaLibraryOrganizeState.Running,
        description = when (state) {
            MediaLibraryOrganizeState.Idle -> null
            is MediaLibraryOrganizeState.Running -> {
                {
                    Column {
                        Text(stringResource(Lang.media_library_organize_progress, state.done, state.total))
                        LinearProgressIndicator(
                            progress = { if (state.total == 0) 0f else state.done.toFloat() / state.total },
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                }
            }

            is MediaLibraryOrganizeState.DirectoryUnavailable -> {
                { Text(renderDirectoryProblem(state.problem)) }
            }

            is MediaLibraryOrganizeState.Finished -> {
                {
                    val result = state.result
                    Column {
                        Text(stringResource(Lang.media_library_organize_added, result.added))
                        Text(stringResource(Lang.media_library_organize_already, result.alreadyThere))
                        Text(stringResource(Lang.media_library_organize_conflicts, result.conflicts))
                        Text(stringResource(Lang.media_library_organize_failed, result.failed))
                        if (result.skipped > 0) Text(stringResource(Lang.media_library_organize_skipped, result.skipped))
                    }
                }
            }
        },
    ) {
        Text(stringResource(Lang.media_library_organize))
    }
}

@Composable
private fun renderDirectoryProblem(problem: MediaLibraryDirectoryProblem): String = when (problem) {
    MediaLibraryDirectoryProblem.INVALID -> stringResource(Lang.media_library_folder_invalid)
    MediaLibraryDirectoryProblem.NOT_FOUND -> stringResource(Lang.media_library_folder_not_found)
    MediaLibraryDirectoryProblem.NOT_WRITABLE -> stringResource(Lang.media_library_folder_not_writable)
    MediaLibraryDirectoryProblem.INSIDE_DOWNLOADS -> stringResource(Lang.media_library_folder_inside_downloads)
}

@Composable
private fun renderServerResult(result: MediaServerResult): String = when (result) {
    MediaServerResult.Success -> stringResource(Lang.media_library_server_ok)
    MediaServerResult.Unauthorized -> stringResource(Lang.media_library_server_unauthorized)
    MediaServerResult.Unreachable -> stringResource(Lang.media_library_server_unreachable)
    is MediaServerResult.UnexpectedStatus -> stringResource(Lang.media_library_server_unexpected, result.code)
}

/**
 * 路径和地址在从右到左的界面里仍按从左到右显示.
 */
private fun String.leftToRight() = "\u2066$this\u2069"
