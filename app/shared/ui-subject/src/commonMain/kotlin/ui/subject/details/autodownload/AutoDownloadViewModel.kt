/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */
package me.him188.ani.app.ui.subject.details.autodownload

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.him188.ani.app.data.models.preference.AutoBangumiConfig
import me.him188.ani.app.data.repository.RepositoryException
import me.him188.ani.app.data.repository.autobangumi.AutoBangumiRelease
import me.him188.ani.app.data.repository.autobangumi.AutoBangumiRepository
import me.him188.ani.app.data.repository.autobangumi.AutoBangumiSubscribeResult
import me.him188.ani.app.domain.foundation.LoadError
import me.him188.ani.app.ui.foundation.AbstractViewModel

sealed class SubscribeState {
    data object Running : SubscribeState()
    data class Done(val result: AutoBangumiSubscribeResult) : SubscribeState()
}

/**
 * @param names names of the subject, the first one is searched initially
 */
@Stable
class AutoDownloadViewModel(
    val names: List<String>,
    private val repository: AutoBangumiRepository,
) : AbstractViewModel() {
    private var config by mutableStateOf<AutoBangumiConfig?>(null)

    /** `null` until the saved config is loaded. */
    var isEditingServer by mutableStateOf<Boolean?>(null)
        private set
    var serverUrl by mutableStateOf("")
    var token by mutableStateOf("")
    var isConnecting by mutableStateOf(false)
        private set

    var keywords by mutableStateOf(names.firstOrNull().orEmpty())
    var sites by mutableStateOf(emptyList<String>())
        private set
    var selectedSite by mutableStateOf("")
        private set
    var releases by mutableStateOf(emptyList<AutoBangumiRelease>())
        private set

    /** Site of [releases], which the server needs to pick the feed parser. */
    private var releasesSite = ""
    var isSearching by mutableStateOf(false)
        private set
    var hasSearched by mutableStateOf(false)
        private set
    val subscribeStates = mutableStateMapOf<AutoBangumiRelease, SubscribeState>()

    var error by mutableStateOf<LoadError?>(null)
        private set

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = repository.config.flow.first()
            serverUrl = saved.baseUrl
            token = saved.apiToken
            if (saved.isConfigured) {
                isEditingServer = false
                connect(saved)
            } else {
                isEditingServer = true
            }
        }
    }

    fun editServer() {
        searchJob?.cancel()
        error = null
        isEditingServer = true
    }

    fun saveServer() {
        val new = AutoBangumiConfig(AutoBangumiRepository.normalizeBaseUrl(serverUrl), token.trim())
        viewModelScope.launch {
            if (connect(new)) {
                // Settings.set logs the value, update does not
                repository.config.update { new }
                isEditingServer = false
            }
        }
    }

    private suspend fun connect(new: AutoBangumiConfig): Boolean {
        isConnecting = true
        error = null
        try {
            sites = repository.getSites(new)
            config = new
            if (selectedSite !in sites) selectedSite = sites.firstOrNull().orEmpty()
            search()
            return true
        } catch (e: RepositoryException) {
            error = LoadError.fromException(e)
            return false
        } finally {
            isConnecting = false
        }
    }

    fun selectSite(site: String) {
        selectedSite = site
        search()
    }

    fun searchName(name: String) {
        keywords = name
        search()
    }

    fun search() {
        searchJob?.cancel()
        val config = config
        if (config == null) {
            // the saved server could not be reached when the sheet was opened
            saveServer()
            return
        }
        val site = selectedSite
        releases = emptyList()
        releasesSite = site
        subscribeStates.clear()
        error = null
        hasSearched = false
        if (keywords.isBlank() || site.isEmpty()) {
            isSearching = false
            return
        }
        isSearching = true
        searchJob = viewModelScope.launch {
            try {
                repository.search(config, site, keywords.trim()).collect { releases += it }
            } catch (e: RepositoryException) {
                error = LoadError.fromException(e)
            }
            // not in finally: a cancelled search must not end the state of the one that replaced it
            hasSearched = true
            isSearching = false
        }
    }

    fun subscribe(release: AutoBangumiRelease) {
        val config = config ?: return
        val site = releasesSite
        if (release in subscribeStates) return
        subscribeStates[release] = SubscribeState.Running
        error = null
        viewModelScope.launch {
            try {
                subscribeStates[release] = SubscribeState.Done(repository.subscribe(config, site, release))
            } catch (e: RepositoryException) {
                subscribeStates.remove(release)
                error = LoadError.fromException(e)
            }
        }
    }
}
