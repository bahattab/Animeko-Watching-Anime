/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * 用户打开即时配音后, 自动下载缺少的模型. 下载完成后配音随即可用, 不需要其他操作.
 *
 * 在按流量计费的网络上暂停, 换到 Wi-Fi 后从中断的地方继续, 除非用户允许使用流量. 用户关闭配音时停止下载.
 *
 * @param isWanted 用户是否打开了即时配音.
 * @param isMeteredNetwork 当前网络是否按流量计费.
 */
class DubbingModelAutoDownloader(
    private val models: DubbingModelManager,
    isWanted: Flow<Boolean>,
    isMeteredNetwork: Flow<Boolean>,
    scope: CoroutineScope,
) {
    /** 用户允许本次下载使用流量. */
    private val allowsMetered = MutableStateFlow(false)

    /** 每次用户要求重试时增加. */
    private val retries = MutableStateFlow(0)

    /** 正在等待不按流量计费的网络. */
    val isWaitingForWifi: StateFlow<Boolean> =
        combine(isWanted, isMeteredNetwork, allowsMetered, models.state) { wanted, metered, allowed, state ->
            wanted && metered && !allowed && state != DubbingModelState.Ready
        }.stateIn(scope, SharingStarted.Eagerly, false)

    init {
        scope.launch {
            combine(isWanted, isMeteredNetwork, allowsMetered, retries) { wanted, metered, allowed, retry ->
                Request(isWanted = wanted, canDownload = wanted && (!metered || allowed), retry)
            }.distinctUntilChanged().collectLatest { request ->
                if (request.canDownload) {
                    download()
                } else {
                    models.cancelDownload()
                    if (!request.isWanted) allowsMetered.value = false
                }
            }
        }
    }

    /** 立即下载, 即使会消耗流量. */
    fun useMeteredNetwork() {
        allowsMetered.value = true
    }

    /** 下载失败后立即重试. */
    fun retry() {
        retries.update { it + 1 }
    }

    private suspend fun download() {
        var storedBytes = models.storedBytes()
        var failures = 0
        while (true) {
            models.startDownload()
            models.awaitDownload()
            if (models.state.value == DubbingModelState.Ready) return
            // 网络时断时续但有进展时一直重试
            val newStoredBytes = models.storedBytes()
            failures = if (newStoredBytes > storedBytes) 1 else failures + 1
            storedBytes = newStoredBytes
            if (failures == MAX_FAILURES) return
            delay(RETRY_DELAY * failures)
        }
    }

    private data class Request(val isWanted: Boolean, val canDownload: Boolean, val retry: Int)

    private companion object {
        /** 连续多少次没有进展后停止. 内容始终不对时每次都要重新下载, 不能一直重试. */
        const val MAX_FAILURES = 4
        val RETRY_DELAY = 15.seconds
    }
}
