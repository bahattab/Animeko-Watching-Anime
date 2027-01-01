/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.subject.episode.video

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveDubbingButtonTest {
    @Test
    fun `starts the setup once and toggles when the models are ready`() = runAniComposeUiTest {
        var isEnabled by mutableStateOf(false)
        var modelState by mutableStateOf<DubbingModelState>(DubbingModelState.NotDownloaded)
        val changes = mutableListOf<Boolean>()
        setContent {
            ProvideCompositionLocalsForPreview {
                LiveDubbingButton(
                    isEnabled, modelState, isWaitingForWifi = false, modelBytes = 559_000_000,
                    onSetEnabled = { isEnabled = it; changes += it },
                )
            }
        }
        onNodeWithTag(TAG_LIVE_DUBBING).performClick()
        modelState = DubbingModelState.Downloading(1, 559_000_000)
        waitForIdle()
        onNodeWithTag(TAG_LIVE_DUBBING).performClick()
        assertEquals(listOf(true), changes)

        modelState = DubbingModelState.Ready
        waitForIdle()
        onNodeWithTag(TAG_LIVE_DUBBING).performClick()
        assertEquals(listOf(true, false), changes)
    }
}
