package me.him188.ani.tv.ui.episode

import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingStatus

data class TvDubbingState(
    val settings: LiveDubbingSettings = LiveDubbingSettings.Default,
    val modelState: DubbingModelState = DubbingModelState.Checking,
    val isWaitingForWifi: Boolean = false,
    val status: LiveDubbingStatus = LiveDubbingStatus.Idle,
    val modelBytes: Long = 0,
)
