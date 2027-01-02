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
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import me.him188.ani.app.data.models.preference.MediaLibraryServer
import me.him188.ani.app.data.models.preference.MediaLibraryServerType
import me.him188.ani.app.data.models.preference.MediaLibrarySettings
import me.him188.ani.app.domain.autodownload.library.MediaLibraryDirectoryProblem
import me.him188.ani.app.domain.autodownload.library.MediaLibraryOrganizeResult
import me.him188.ani.app.domain.autodownload.library.MediaLibraryOrganizeState
import me.him188.ani.app.domain.autodownload.library.MediaServerResult
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.AniComposeUiTest
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.media_library_folder_not_found
import me.him188.ani.app.ui.lang.media_library_organize_added
import me.him188.ani.app.ui.lang.media_library_organize_conflicts
import me.him188.ani.app.ui.lang.media_library_organize_progress
import me.him188.ani.app.ui.lang.media_library_server_unauthorized
import me.him188.ani.app.ui.lang.settings_danmaku_confirm
import me.him188.ani.app.ui.settings.SettingsTab
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaLibraryGroupTest {
    private var settings by mutableStateOf(MediaLibrarySettings.Default)
    private var organizeState by mutableStateOf<MediaLibraryOrganizeState>(MediaLibraryOrganizeState.Idle)
    private var organizeCount = 0
    private val tested = mutableListOf<MediaLibraryServer>()

    private var confirm = ""
    private var notFound = ""
    private var unauthorized = ""
    private var progress = ""
    private var added = ""
    private var conflicts = ""

    private fun AniComposeUiTest.show() {
        setContent {
            confirm = stringResource(Lang.settings_danmaku_confirm)
            notFound = stringResource(Lang.media_library_folder_not_found)
            unauthorized = stringResource(Lang.media_library_server_unauthorized)
            progress = stringResource(Lang.media_library_organize_progress, 2, 7)
            added = stringResource(Lang.media_library_organize_added, 5)
            conflicts = stringResource(Lang.media_library_organize_conflicts, 1)
            ProvideCompositionLocalsForPreview {
                SettingsTab {
                    MediaLibraryGroup(
                        settings,
                        onUpdate = { settings = settings.it() },
                        organizeState,
                        onOrganize = { organizeCount++ },
                        checkDirectory = {
                            if (it == "/media/anime") null else MediaLibraryDirectoryProblem.NOT_FOUND
                        },
                        testServer = {
                            tested += it
                            MediaServerResult.Unauthorized
                        },
                    )
                }
            }
        }
    }

    private fun AniComposeUiTest.edit(tag: String, text: String) {
        onNodeWithTag(tag).performClick()
        waitForIdle()
        onNode(hasSetTextAction()).performTextReplacement(text)
        onNodeWithText(confirm).performClick()
        waitForIdle()
    }

    @Test
    fun `choosing a folder shows an example and allows organizing`() = runAniComposeUiTest {
        show()
        onNodeWithTag(MediaLibraryGroupTestTags.FOLDER).assertDoesNotExist()
        onNodeWithTag(MediaLibraryGroupTestTags.SWITCH).performClick()
        waitForIdle()
        assertTrue(settings.enabled)
        onNodeWithTag(MediaLibraryGroupTestTags.ORGANIZE).assertIsNotEnabled()

        edit(MediaLibraryGroupTestTags.FOLDER, "/typo")
        assertEquals("", settings.directory)
        onNodeWithText(notFound).assertExists()

        edit(MediaLibraryGroupTestTags.FOLDER, "/media/anime")
        assertEquals("/media/anime", settings.directory)
        onNodeWithText(notFound).assertDoesNotExist()
        onNode(hasText("/Season 01/", substring = true)).assertExists()
        onNodeWithTag(MediaLibraryGroupTestTags.ORGANIZE).performClick()
        assertEquals(1, organizeCount)
    }

    @Test
    fun `shows progress and the result`() = runAniComposeUiTest {
        settings = MediaLibrarySettings(enabled = true, directory = "/media/anime")
        organizeState = MediaLibraryOrganizeState.Running(2, 7)
        show()
        onNodeWithText(progress).assertExists()
        onNodeWithTag(MediaLibraryGroupTestTags.ORGANIZE).assertIsNotEnabled()

        organizeState = MediaLibraryOrganizeState.Finished(MediaLibraryOrganizeResult(added = 5, conflicts = 1))
        waitForIdle()
        onNodeWithText(added).assertExists()
        onNodeWithText(conflicts).assertExists()
        onNodeWithTag(MediaLibraryGroupTestTags.ORGANIZE).assertIsEnabled()
    }

    @Test
    fun `sets up and tests a server without showing the key`() = runAniComposeUiTest {
        settings = MediaLibrarySettings(enabled = true, directory = "/media/anime")
        show()
        onNodeWithTag(MediaLibraryGroupTestTags.TEST).assertDoesNotExist()
        settings = settings.copy(server = MediaLibraryServer(MediaLibraryServerType.JELLYFIN, "", ""))
        waitForIdle()
        onNodeWithTag(MediaLibraryGroupTestTags.TEST).assertIsNotEnabled()

        edit(MediaLibraryGroupTestTags.ADDRESS, "http://server:8096")
        edit(MediaLibraryGroupTestTags.API_KEY, "secret")
        assertEquals(MediaLibraryServer(MediaLibraryServerType.JELLYFIN, "http://server:8096", "secret"), settings.server)
        assertTrue(onAllNodesWithText("secret", substring = true).fetchSemanticsNodes().isEmpty())

        onNodeWithTag(MediaLibraryGroupTestTags.TEST).performClick()
        waitForIdle()
        assertEquals(listOf(settings.server), tested.toList<MediaLibraryServer?>())
        onNodeWithText(unauthorized).assertExists()
    }

    @Test
    fun `another server type does not receive the old key`() = runAniComposeUiTest {
        settings = MediaLibrarySettings(
            enabled = true, server = MediaLibraryServer(MediaLibraryServerType.JELLYFIN, "http://server", "secret"),
        )
        show()
        onNodeWithText("Jellyfin").performClick()
        waitForIdle()
        onNodeWithText("Plex").performClick()
        waitForIdle()
        assertEquals(MediaLibraryServer(MediaLibraryServerType.PLEX, "", ""), settings.server)
        assertNull(tested.firstOrNull())
    }
}
