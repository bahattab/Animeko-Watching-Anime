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
import kotlin.test.assertTrue

class LiveDubbingGroupTest {
    private var settings by mutableStateOf(LiveDubbingSettings.Default)
    private var modelState by mutableStateOf<DubbingModelState>(DubbingModelState.NotDownloaded)
    private var status by mutableStateOf<LiveDubbingStatus>(LiveDubbingStatus.Idle)
    private val actions = mutableListOf<String>()

    private fun AniComposeUiTest.show() {
        setContent {
            translationFailed = stringResource(Lang.settings_live_dubbing_status_translation_failed)
            ProvideCompositionLocalsForPreview {
                SettingsTab {
                    LiveDubbingGroup(
                        settings, { settings = it }, modelState, status,
                        modelBytes = 559_000_000,
                        onDownload = { actions += "download" },
                        onCancelDownload = { actions += "cancel" },
                        onDeleteModels = { actions += "delete" },
                    )
                }
            }
        }
    }

    private var translationFailed = ""

    @Test
    fun `models must be downloaded before dubbing can be turned on`() = runAniComposeUiTest {
        show()
        onNodeWithTag(LiveDubbingGroupTestTags.SWITCH).assertDoesNotExist()
        onNodeWithTag(LiveDubbingGroupTestTags.DOWNLOAD).performClick()

        modelState = DubbingModelState.Downloading(100_000_000, 559_000_000)
        waitForIdle()
        onNodeWithTag(LiveDubbingGroupTestTags.CANCEL).performClick()
        assertEquals(listOf("download", "cancel"), actions)

        modelState = DubbingModelState.Ready
        waitForIdle()
        onNodeWithTag(LiveDubbingGroupTestTags.SWITCH).performClick()
        waitForIdle()
        assertTrue(settings.enabled)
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
