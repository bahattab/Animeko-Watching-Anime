/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingFailure
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingStatus
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.AniComposeUiTest
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.settings_live_dubbing_status_translation_failed
import me.him188.ani.app.ui.settings.SettingsTab
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiveDubbingGroupTest {
    private var settings by mutableStateOf(LiveDubbingSettings.Default)
    private var modelState by mutableStateOf<DubbingModelState>(DubbingModelState.NotDownloaded)
    private var isWaitingForWifi by mutableStateOf(false)
    private var status by mutableStateOf<LiveDubbingStatus>(LiveDubbingStatus.Idle)
    private val actions = mutableListOf<String>()

    private fun AniComposeUiTest.show() {
        setContent {
            translationFailed = stringResource(Lang.settings_live_dubbing_status_translation_failed)
            ProvideCompositionLocalsForPreview {
                SettingsTab {
                    LiveDubbingGroup(
                        settings, { settings = it }, modelState, isWaitingForWifi, status,
                        modelBytes = 559_000_000,
                        onRetryDownload = { actions += "retry" },
                        onUseMeteredNetwork = { actions += "metered" },
                        onDeleteModels = { actions += "delete" },
                    )
                }
            }
        }
    }

    private var translationFailed = ""

    @Test
    fun `one tap requests dubbing and the switch appears when the models are ready`() = runAniComposeUiTest {
        show()
        onNodeWithTag(LiveDubbingGroupTestTags.SWITCH).assertDoesNotExist()
        onNodeWithTag(LiveDubbingGroupTestTags.SETUP).performClick()
        waitForIdle()
        assertTrue(settings.enabled)
        onNodeWithTag(LiveDubbingGroupTestTags.SETUP).assertDoesNotExist()

        modelState = DubbingModelState.Downloading(100_000_000, 559_000_000)
        waitForIdle()
        onNodeWithTag(LiveDubbingGroupTestTags.CANCEL).assertIsDisplayed()

        modelState = DubbingModelState.Ready
        waitForIdle()
        onNodeWithTag(LiveDubbingGroupTestTags.SWITCH).assertIsDisplayed()
        onNodeWithTag(LiveDubbingGroupTestTags.CANCEL).assertDoesNotExist()
    }

    @Test
    fun `cancelling the download turns dubbing off`() = runAniComposeUiTest {
        settings = settings.copy(enabled = true)
        modelState = DubbingModelState.Downloading(100_000_000, 559_000_000)
        show()
        onNodeWithTag(LiveDubbingGroupTestTags.CANCEL).performClick()
        waitForIdle()
        assertFalse(settings.enabled)
        onNodeWithTag(LiveDubbingGroupTestTags.SETUP).assertIsDisplayed()
    }

    @Test
    fun `offers mobile data while waiting and a retry after failing`() = runAniComposeUiTest {
        settings = settings.copy(enabled = true)
        isWaitingForWifi = true
        show()
        onNodeWithTag(LiveDubbingGroupTestTags.USE_METERED).performClick()
        isWaitingForWifi = false
        modelState = DubbingModelState.Failed
        waitForIdle()
        onNodeWithTag(LiveDubbingGroupTestTags.RETRY).performClick()
        assertEquals(listOf("metered", "retry"), actions)
    }

    @Test
    fun `shows why dubbing is not working`() = runAniComposeUiTest {
        settings = settings.copy(enabled = true)
        modelState = DubbingModelState.Ready
        status = LiveDubbingStatus.Failed(DubbingFailure.TRANSLATION)
        show()
        waitForIdle()
        onNodeWithText(translationFailed).assertIsDisplayed()
    }

    @Test
    fun `models can be deleted only when dubbing is off`() = runAniComposeUiTest {
        settings = settings.copy(enabled = true)
        modelState = DubbingModelState.Ready
        show()
        waitForIdle()
        onNodeWithTag(LiveDubbingGroupTestTags.DELETE).assertDoesNotExist()
        settings = settings.copy(enabled = false)
        waitForIdle()
        onNodeWithTag(LiveDubbingGroupTestTags.DELETE).performClick()
        assertEquals(listOf("delete"), actions)
    }
}
