/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.autodownload

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.ui.settings.SettingsTab
import kotlin.test.Test
import kotlin.test.assertEquals

class EpisodeNotificationGroupTest {
    private var settings by mutableStateOf(EpisodeNotificationSettings())
    private var isPermissionGranted by mutableStateOf(true)
    private var permissionRequests = 0
    private var openedSystemSettings = 0

    private fun ComposeUiTest.showGroup() = setContent {
        ProvideCompositionLocalsForPreview {
            SettingsTab {
                EpisodeNotificationGroup(
                    settings = settings,
                    onUpdate = { settings = settings.it() },
                    isPermissionGranted = isPermissionGranted,
                    onRequestPermission = { permissionRequests++ },
                    onOpenSystemSettings = { openedSystemSettings++ },
                )
            }
        }
    }

    private fun ComposeUiTest.switchIn(itemTag: String) =
        onNode(isToggleable() and hasAnyAncestor(hasTestTag(itemTag)), useUnmergedTree = true)

    @Test
    fun `switches are independent`() = runAniComposeUiTest {
        showGroup()
        switchIn(EpisodeNotificationGroupTestTags.NEW_EPISODES).assertIsOn()
        onNodeWithTag(EpisodeNotificationGroupTestTags.NEW_EPISODES).performClick()
        switchIn(EpisodeNotificationGroupTestTags.NEW_EPISODES).assertIsOff()
        switchIn(EpisodeNotificationGroupTestTags.DOWNLOADED).assertIsOn()
        assertEquals(EpisodeNotificationSettings(newEpisodes = false), settings)

        onNodeWithTag(EpisodeNotificationGroupTestTags.DOWNLOADED).performClick()
        switchIn(EpisodeNotificationGroupTestTags.DOWNLOADED).assertIsOff()
    }

    @Test
    fun `turning a switch on requests missing permission`() = runAniComposeUiTest {
        settings = EpisodeNotificationSettings(newEpisodes = false)
        isPermissionGranted = false
        showGroup()
        onNodeWithTag(EpisodeNotificationGroupTestTags.NEW_EPISODES).performClick()
        waitForIdle()
        assertEquals(1, permissionRequests)
        onNodeWithTag(EpisodeNotificationGroupTestTags.NEW_EPISODES).performClick()
        waitForIdle()
        assertEquals(1, permissionRequests)
    }

    @Test
    fun `system settings button is only shown when notifications are blocked`() = runAniComposeUiTest {
        showGroup()
        onNodeWithTag(EpisodeNotificationGroupTestTags.OPEN_SYSTEM_SETTINGS).assertDoesNotExist()

        isPermissionGranted = false
        onNodeWithTag(EpisodeNotificationGroupTestTags.OPEN_SYSTEM_SETTINGS).performClick()
        waitForIdle()
        assertEquals(1, openedSystemSettings)

        settings = EpisodeNotificationSettings(newEpisodes = false, downloadCompleted = false)
        waitForIdle()
        onNodeWithTag(EpisodeNotificationGroupTestTags.OPEN_SYSTEM_SETTINGS).assertDoesNotExist()
    }
}
