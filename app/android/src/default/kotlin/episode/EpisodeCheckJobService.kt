/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.android.episode

import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.autodownload.EpisodeAutomation
import me.him188.ani.app.domain.autodownload.event.EpisodeBackgroundCheck
import me.him188.ani.app.domain.autodownload.event.EpisodeBackgroundCheckPlan
import me.him188.ani.app.domain.autodownload.event.planEpisodeBackgroundCheck
import me.him188.ani.utils.logging.error
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import org.koin.android.ext.android.getKoin

/**
 * 系统定期唤醒应用执行一次 [EpisodeBackgroundCheck]. 由 [EpisodeCheckJobScheduler] 安排.
 *
 * 运行在主进程, 因此 [EpisodeAutomation] 已经随应用启动. 系统提前结束任务时取消检查, 下一个周期重新执行.
 */
class EpisodeCheckJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job = scope.launch {
            try {
                getKoin().get<EpisodeBackgroundCheck>().run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger<EpisodeCheckJobService>().error(e) { "Background episode check failed" }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * 按设置安排或取消 [EpisodeCheckJobService]. 安排的任务在重启设备后保留.
 */
class EpisodeCheckJobScheduler(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val processLifecycle: Lifecycle,
) : EpisodeAutomation {
    private val logger = logger<EpisodeCheckJobScheduler>()
    private val jobScheduler = context.getSystemService<JobScheduler>()!!
    private val notificationManager = context.getSystemService<NotificationManager>()!!

    override suspend fun run() {
        combine(
            settingsRepository.autoDownloadSettings.flow,
            settingsRepository.episodeNotificationSettings.flow,
            processLifecycle.currentStateFlow, // 用户可能在应用外修改通知权限
        ) { autoDownload, notification, _ ->
            planEpisodeBackgroundCheck(autoDownload, notification, notificationManager.areNotificationsEnabled())
        }.distinctUntilChanged().collect(::apply)
    }

    private fun apply(plan: EpisodeBackgroundCheckPlan?) {
        val pending = jobScheduler.getPendingJob(JOB_ID)
        if (plan == null) {
            if (pending != null) {
                jobScheduler.cancel(JOB_ID)
                logger.info { "Background episode check cancelled" }
            }
            return
        }
        val jobInfo = JobInfo.Builder(JOB_ID, ComponentName(context, EpisodeCheckJobService::class.java))
            .setPeriodic(plan.interval.inWholeMilliseconds)
            .setRequiredNetworkType(
                if (plan.requiresUnmeteredNetwork) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY,
            )
            .setPersisted(true)
            .build()
        // 重新安排会重置周期, 并停止正在执行的任务
        @Suppress("DEPRECATION")
        if (pending?.intervalMillis == jobInfo.intervalMillis && pending.networkType == jobInfo.networkType) return
        jobScheduler.schedule(jobInfo)
        logger.info { "Background episode check scheduled: $plan" }
    }

    private companion object {
        const val JOB_ID = 1
    }
}
