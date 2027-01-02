/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.subject.details.autodownload

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.domain.autodownload.AutoDownloadService
import me.him188.ani.app.domain.autodownload.AutoDownloadSubscriptionState
import me.him188.ani.app.ui.foundation.AbstractViewModel
import me.him188.ani.utils.platform.currentTimeMillis
import org.koin.mp.KoinPlatformTools

/** 当前平台不支持自动下载时为 `null`. */
internal fun getAutoDownloadServiceOrNull(): AutoDownloadService? =
    KoinPlatformTools.defaultContext().getOrNull()?.getOrNull()

/** 该条目是否正在自动下载新剧集. */
@Composable
internal fun rememberIsAutoDownloadOn(subjectId: Int): Boolean {
    val flow = remember(subjectId) {
        getAutoDownloadServiceOrNull()?.subscription(subjectId)?.map { it?.subscription?.enabled == true }
            ?: flowOf(false)
    }
    val isOn by flow.collectAsStateWithLifecycle(false)
    return isOn
}

/**
 * 一个条目的自动下载订阅. 每次修改立即保存.
 *
 * @param knownAlliances 该条目已有下载的字幕组, 供快捷选择
 */
@Stable
class AutoDownloadSubscriptionViewModel(
    private val subjectId: Int,
    private val subjectName: String,
    private val service: AutoDownloadService,
    knownAlliances: Flow<List<String>> = flowOf(emptyList()),
) : AbstractViewModel() {
    /** 读取到订阅之前为 `false`. */
    var isLoaded by mutableStateOf(false)
        private set
    var state by mutableStateOf<AutoDownloadSubscriptionState?>(null)
        private set
    val isOn: Boolean get() = state?.subscription?.enabled == true

    /** 字幕组输入框的内容, [commitAlliance] 时保存. */
    var alliance by mutableStateOf("")
    var knownAlliances by mutableStateOf(emptyList<String>())
        private set

    /** 取消订阅后再打开时恢复之前的偏好. */
    private var lastSubscription: AutoDownloadSubscription? = null
    private val updateLock = Mutex()

    init {
        viewModelScope.launch {
            service.subscription(subjectId).collect { new ->
                // 状态变化时保留正在输入的内容
                val saved = new?.subscription
                if (saved != null && saved.alliance != lastSubscription?.alliance) alliance = saved.alliance.orEmpty()
                if (saved != null) lastSubscription = saved
                state = new
                isLoaded = true
            }
        }
        viewModelScope.launch {
            knownAlliances.collect { this@AutoDownloadSubscriptionViewModel.knownAlliances = it }
        }
    }

    fun setOn(on: Boolean) {
        viewModelScope.launch {
            updateLock.withLock {
                if (!on) {
                    service.unsubscribe(subjectId)
                    return@withLock
                }
                val current = service.subscription(subjectId).first()?.subscription
                service.subscribe(
                    current?.copy(enabled = true)
                        ?: (lastSubscription ?: AutoDownloadSubscription(subjectId, subjectName))
                            .copy(enabled = true, subscribedAt = currentTimeMillis()),
                )
            }
        }
    }

    /** 修改已有的订阅, 没有变化时不触发检查. */
    fun update(change: AutoDownloadSubscription.() -> AutoDownloadSubscription) {
        viewModelScope.launch {
            updateLock.withLock {
                val current = service.subscription(subjectId).first()?.subscription ?: return@withLock
                val new = current.change()
                if (new != current) service.subscribe(new)
            }
        }
    }

    fun selectAlliance(name: String) {
        alliance = name
        commitAlliance()
    }

    fun commitAlliance() {
        val new = alliance.trim().ifEmpty { null }
        update { copy(alliance = new) }
    }

    fun checkNow() {
        viewModelScope.launch { service.checkNow(subjectId) }
    }
}
