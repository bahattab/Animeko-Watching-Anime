/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.autodownload.event

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import me.him188.ani.app.data.models.preference.AutoDownloadSettings
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.domain.autodownload.AutoDownloadService
import me.him188.ani.app.domain.media.cache.MediaCacheState
import me.him188.ani.app.domain.media.cache.engine.MediaCacheEngineKey
import me.him188.ani.app.platform.MeteredNetworkDetector
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * 应用不在运行时, 系统应当如何定期唤醒它.
 */
data class EpisodeBackgroundCheckPlan(
    val interval: Duration,
    val requiresUnmeteredNetwork: Boolean,
)

/**
 * 没有需要在后台检查的内容时返回 `null`.
 *
 * 检查新剧集只用很少的流量, 因此只有仅下载时才要求非计费网络; 自动下载自己遵守 [AutoDownloadSettings.allowMeteredNetwork].
 *
 * @param canNotify 系统是否允许本应用显示通知. 不允许时, 本机的新剧集提醒没有意义
 */
fun planEpisodeBackgroundCheck(
    autoDownload: AutoDownloadSettings,
    notification: EpisodeNotificationSettings,
    canNotify: Boolean,
): EpisodeBackgroundCheckPlan? {
    val hasSubscription = autoDownload.subscriptions.any { it.enabled }
    val notifiesNewEpisodes = (notification.newEpisodes && canNotify) || notification.remoteChannels.any { it.enabled }
    if (!hasSubscription && !notifiesNewEpisodes) return null
    return EpisodeBackgroundCheckPlan(
        interval = autoDownload.checkIntervalHours.coerceAtLeast(1).hours,
        requiresUnmeteredNetwork = !notifiesNewEpisodes && !autoDownload.allowMeteredNetwork,
    )
}

/**
 * 系统在后台唤醒应用时执行的一次检查: 新剧集、自动下载, 然后在系统允许的时间内让下载继续传输.
 *
 * 应用不在前台时 BT 引擎服务不启动, 添加 BT 下载会等待引擎, 本次检查在 [CHECK_TIMEOUT] 后放弃等待.
 * 应用回到前台时这次添加继续进行; 进程已经停止时, 由下一次检查重新处理.
 * 其他下载在应用进程内传输. 系统停止进程时传输中断, 已添加的记录保留, 下次启动时继续.
 */
class EpisodeBackgroundCheck(
    private val monitor: EpisodeEventMonitor,
    private val autoDownloadService: AutoDownloadService?,
    private val autoDownloadSettings: Flow<AutoDownloadSettings>,
    private val downloads: Flow<List<MonitoredDownload>>,
    private val meteredNetworkDetector: MeteredNetworkDetector,
) {
    private val logger = logger<EpisodeBackgroundCheck>()

    suspend fun run() {
        try {
            withTimeoutOrNull(CHECK_TIMEOUT) { monitor.checkAired() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Failed to check aired episodes in background" }
        }
        try {
            withTimeoutOrNull(CHECK_TIMEOUT) { autoDownloadService?.checkNow() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Failed to check auto downloads in background" }
        }
        if (autoDownloadSettings.first().allowMeteredNetwork || !meteredNetworkDetector.isMeteredNetworkFlow.first()) {
            withTimeoutOrNull(TRANSFER_TIMEOUT) {
                downloads.first { list ->
                    list.none {
                        it.engineKey != MediaCacheEngineKey.Anitorrent
                                && (it.state == null || it.state == MediaCacheState.IN_PROGRESS)
                    }
                }
            }
        }
        delay(NOTIFY_DELAY)
        logger.info { "Background check finished" }
    }

    /**
     * 各阶段之和小于系统给 JobScheduler 任务的 10 分钟.
     */
    private companion object {
        val CHECK_TIMEOUT = 2.minutes
        val TRANSFER_TIMEOUT = 4.minutes

        /**
         * 留给系统通知与远程渠道发送的时间.
         */
        val NOTIFY_DELAY = 15.seconds
    }
}
