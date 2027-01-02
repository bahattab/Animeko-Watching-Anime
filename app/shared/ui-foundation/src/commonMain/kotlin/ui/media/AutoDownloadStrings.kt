/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.media

import androidx.compose.runtime.Composable
import me.him188.ani.app.domain.autodownload.AutoDownloadStatus
import me.him188.ani.app.domain.autodownload.AutoDownloadSubscriptionState
import me.him188.ani.app.domain.foundation.LoadError
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.auto_download_status_added
import me.him188.ani.app.ui.lang.auto_download_status_checking
import me.him188.ani.app.ui.lang.auto_download_status_failed
import me.him188.ani.app.ui.lang.auto_download_status_failed_reason
import me.him188.ani.app.ui.lang.auto_download_status_paused
import me.him188.ani.app.ui.lang.auto_download_status_up_to_date
import me.him188.ani.app.ui.lang.auto_download_status_waiting_release
import me.him188.ani.app.ui.lang.auto_download_status_waiting_wifi
import me.him188.ani.app.ui.search.renderLoadErrorMessage
import org.jetbrains.compose.resources.stringResource

/** 自动下载订阅的状态. 订阅暂停时只说明已暂停. */
@Composable
fun renderAutoDownloadStatus(state: AutoDownloadSubscriptionState): String =
    if (state.subscription.enabled) renderAutoDownloadStatus(state.status)
    else stringResource(Lang.auto_download_status_paused)

@Composable
fun renderAutoDownloadStatus(status: AutoDownloadStatus): String = when (status) {
    AutoDownloadStatus.UpToDate -> stringResource(Lang.auto_download_status_up_to_date)
    AutoDownloadStatus.Checking -> stringResource(Lang.auto_download_status_checking)
    is AutoDownloadStatus.Added -> stringResource(Lang.auto_download_status_added, status.episodeCount)
    is AutoDownloadStatus.WaitingForRelease ->
        stringResource(Lang.auto_download_status_waiting_release, status.episodeCount)

    AutoDownloadStatus.WaitingForUnmeteredNetwork -> stringResource(Lang.auto_download_status_waiting_wifi)
    is AutoDownloadStatus.Failed -> when (val error = status.error) {
        // 异常信息对用户没有帮助
        is LoadError.UnknownError -> stringResource(Lang.auto_download_status_failed)
        else -> stringResource(Lang.auto_download_status_failed_reason, renderLoadErrorMessage(error))
    }
}
