/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */
package me.him188.ani.app.ui.subject.details.autodownload

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import me.him188.ani.app.data.models.subject.SubjectInfo
import me.him188.ani.app.data.repository.autobangumi.AutoBangumiRelease
import me.him188.ani.app.data.repository.autobangumi.AutoBangumiSubscribeResult
import me.him188.ani.app.domain.foundation.LoadError
import me.him188.ani.app.domain.media.download.MediaDownloadManager
import me.him188.ani.app.domain.usecase.GlobalKoin
import me.him188.ani.app.ui.foundation.layout.desktopTitleBar
import me.him188.ani.app.ui.foundation.layout.desktopTitleBarPadding
import me.him188.ani.app.ui.foundation.layout.plus
import me.him188.ani.app.ui.foundation.text.Text
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.auto_download_back
import me.him188.ani.app.ui.lang.auto_download_use_server
import me.him188.ani.app.ui.lang.subject_auto_download
import me.him188.ani.app.ui.lang.subject_auto_download_added
import me.him188.ani.app.ui.lang.subject_auto_download_added_no_episodes
import me.him188.ani.app.ui.lang.subject_auto_download_connect
import me.him188.ani.app.ui.lang.subject_auto_download_error_network
import me.him188.ani.app.ui.lang.subject_auto_download_error_server
import me.him188.ani.app.ui.lang.subject_auto_download_error_token
import me.him188.ani.app.ui.lang.subject_auto_download_error_unexpected
import me.him188.ani.app.ui.lang.subject_auto_download_keywords
import me.him188.ani.app.ui.lang.subject_auto_download_no_results
import me.him188.ani.app.ui.lang.subject_auto_download_search
import me.him188.ani.app.ui.lang.subject_auto_download_season
import me.him188.ani.app.ui.lang.subject_auto_download_server
import me.him188.ani.app.ui.lang.subject_auto_download_server_settings
import me.him188.ani.app.ui.lang.subject_auto_download_setup
import me.him188.ani.app.ui.lang.subject_auto_download_subscribe
import me.him188.ani.app.ui.lang.subject_auto_download_token
import me.him188.ani.app.ui.lang.subject_auto_download_token_hint
import org.jetbrains.compose.resources.stringResource

object AutoDownloadTestTags {
    const val SERVER = "AutoDownloadServer"
    const val TOKEN = "AutoDownloadToken"
    const val BACK = "AutoDownloadBack"
    const val USE_SERVER = "AutoDownloadUseServer"
    const val ENABLE = "AutoDownloadEnable"
    const val STATUS = "AutoDownloadStatus"
    const val ALLIANCE = "AutoDownloadAlliance"
    const val RESOLUTION = "AutoDownloadResolution"
    const val SUBTITLE_LANGUAGE = "AutoDownloadSubtitleLanguage"
    const val AIRED = "AutoDownloadAired"
}

/**
 * 条目的自动下载设置. 平台支持时由应用自己下载, 也可以改用用户的 Auto-Bangumi 服务器; 否则只有服务器.
 */
@Composable
fun AutoDownloadSheet(info: SubjectInfo, onDismissRequest: () -> Unit) {
    val service = remember { getAutoDownloadServiceOrNull() }
    val subscriptionViewModel = service?.let {
        viewModel(key = "auto-download-subscription-${info.subjectId}") {
            AutoDownloadSubscriptionViewModel(
                info.subjectId, info.displayName, it,
                GlobalKoin.getOrNull<MediaDownloadManager>()?.downloadsForSubject(info.subjectId)?.map { downloads ->
                    downloads.map { it.cache.origin.properties.alliance }.filter { it.isNotBlank() }.distinct()
                } ?: flowOf(emptyList()),
            )
        }
    }
    ModalBottomSheet(
        onDismissRequest,
        modifier = Modifier.desktopTitleBarPadding().statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        contentWindowInsets = {
            BottomSheetDefaults.windowInsets
                .add(WindowInsets.desktopTitleBar())
                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        },
    ) {
        AutoDownloadSheetContent(
            subscriptionViewModel,
            serverViewModel = {
                viewModel(key = "auto-download-${info.subjectId}") {
                    AutoDownloadViewModel(info.allNames, GlobalKoin.get())
                }
            },
        )
    }
}

/**
 * @param subscriptionViewModel 平台不支持由应用自己下载时为 `null`, 此时直接显示服务器模式
 * @param serverViewModel 打开服务器模式时才创建, 因为它会立即连接服务器
 */
@Composable
internal fun AutoDownloadSheetContent(
    subscriptionViewModel: AutoDownloadSubscriptionViewModel?,
    serverViewModel: @Composable () -> AutoDownloadViewModel,
) {
    var showServer by rememberSaveable { mutableStateOf(false) }
    if (subscriptionViewModel == null) {
        AutoDownloadContent(serverViewModel())
    } else if (showServer) {
        AutoDownloadContent(serverViewModel(), onBack = { showServer = false })
    } else {
        AutoDownloadSubscriptionContent(subscriptionViewModel, onUseServer = { showServer = true })
    }
}

/** 在用户的 Auto-Bangumi 服务器上订阅条目. */
@Composable
internal fun AutoDownloadContent(
    vm: AutoDownloadViewModel,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    LazyColumn(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = WindowInsets.navigationBars.asPaddingValues()
            .plus(PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)),
    ) {
        item("title") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onBack, Modifier.testTag(AutoDownloadTestTags.BACK)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(Lang.auto_download_back))
                    }
                }
                Text(
                    stringResource(if (onBack == null) Lang.subject_auto_download else Lang.auto_download_use_server),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (vm.isEditingServer == false) {
                    IconButton(vm::editServer) {
                        Icon(Icons.Rounded.Settings, stringResource(Lang.subject_auto_download_server_settings))
                    }
                }
            }
        }
        when (vm.isEditingServer) {
            null -> {}
            true -> item("server") { ServerForm(vm) }
            false -> {
                item("search") { SearchForm(vm) }
                items(vm.releases) { ReleaseItem(it, vm.subscribeStates[it]) { vm.subscribe(it) } }
            }
        }
        vm.error?.let { error ->
            item("error") {
                Text(renderAutoDownloadError(error), color = MaterialTheme.colorScheme.error)
            }
        }
        if (vm.isEditingServer == false && vm.hasSearched && vm.releases.isEmpty() && vm.error == null) {
            item("empty") { Text(stringResource(Lang.subject_auto_download_no_results)) }
        }
    }
}

@Composable
private fun ServerForm(vm: AutoDownloadViewModel) {
    val canConnect = vm.serverUrl.isNotBlank() && vm.token.isNotBlank() && !vm.isConnecting
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(Lang.subject_auto_download_setup))
        OutlinedTextField(
            vm.serverUrl,
            { vm.serverUrl = it },
            Modifier.fillMaxWidth().testTag(AutoDownloadTestTags.SERVER),
            label = { Text(stringResource(Lang.subject_auto_download_server)) },
            placeholder = { Text("http://192.168.1.10:7892") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        )
        OutlinedTextField(
            vm.token,
            { vm.token = it },
            Modifier.fillMaxWidth().testTag(AutoDownloadTestTags.TOKEN),
            label = { Text(stringResource(Lang.subject_auto_download_token)) },
            supportingText = { Text(stringResource(Lang.subject_auto_download_token_hint)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { if (canConnect) vm.saveServer() },
        )
        Button(vm::saveServer, Modifier.fillMaxWidth(), enabled = canConnect) {
            Text(stringResource(Lang.subject_auto_download_connect))
        }
    }
}

@Composable
private fun SearchForm(vm: AutoDownloadViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            vm.keywords,
            { vm.keywords = it },
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(Lang.subject_auto_download_keywords)) },
            trailingIcon = {
                IconButton(vm::search) {
                    Icon(Icons.Rounded.Search, stringResource(Lang.subject_auto_download_search))
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions { vm.search() },
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            vm.names.forEach { name ->
                SuggestionChip({ vm.searchName(name) }, label = { Text(name, maxLines = 1) })
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            vm.sites.forEach { site ->
                FilterChip(site == vm.selectedSite, { vm.selectSite(site) }, label = { Text(site) })
            }
        }
        if (vm.isSearching || vm.isConnecting) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ReleaseItem(release: AutoBangumiRelease, state: SubscribeState?, onSubscribe: () -> Unit) {
    val details = listOfNotNull(
        release.season?.let { stringResource(Lang.subject_auto_download_season, it) },
        release.groupName,
        release.resolution,
        release.subtitle,
    ).joinToString(" · ")
    ListItem(
        headlineContent = { Text(release.title) },
        supportingContent = {
            Column {
                Text(details)
                if (state is SubscribeState.Done) {
                    Text(
                        stringResource(
                            when (state.result) {
                                AutoBangumiSubscribeResult.DOWNLOADING -> Lang.subject_auto_download_added
                                AutoBangumiSubscribeResult.NO_EPISODES_YET -> Lang.subject_auto_download_added_no_episodes
                            },
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        trailingContent = {
            when (state) {
                null -> FilledTonalButton(onSubscribe) { Text(stringResource(Lang.subject_auto_download_subscribe)) }
                SubscribeState.Running -> CircularProgressIndicator(Modifier.size(24.dp))
                is SubscribeState.Done -> Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun renderAutoDownloadError(error: LoadError): String = stringResource(
    when (error) {
        LoadError.RequiresLogin -> Lang.subject_auto_download_error_token
        LoadError.NetworkError -> Lang.subject_auto_download_error_network
        LoadError.ServiceUnavailable -> Lang.subject_auto_download_error_server
        else -> Lang.subject_auto_download_error_unexpected
    },
)
