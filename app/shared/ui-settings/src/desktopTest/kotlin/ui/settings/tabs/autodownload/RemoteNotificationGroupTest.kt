/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.autodownload

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.him188.ani.app.data.models.preference.EpisodeNotificationSettings
import me.him188.ani.app.data.models.preference.RemoteNotificationChannel
import me.him188.ani.app.data.models.preference.RemoteNotificationChannelType
import me.him188.ani.app.data.persistent.MemoryDataStore
import me.him188.ani.app.data.repository.user.PreferencesRepositoryImpl
import me.him188.ani.app.domain.autodownload.remote.RemoteNotificationResult
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.AniComposeUiTest
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.ui.settings.SettingsTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RemoteNotificationGroupTest {
    private val settings = PreferencesRepositoryImpl(MemoryDataStore(emptyPreferences())).episodeNotificationSettings
    private val tested = mutableListOf<RemoteNotificationChannel>()
    private var testResult = CompletableDeferred<RemoteNotificationResult>()
    private val telegram = RemoteNotificationChannel(
        "1", RemoteNotificationChannelType.TELEGRAM, token = "old-token", target = "42",
    )

    private fun channels() = runBlocking { settings.flow.first().remoteChannels }

    private fun AniComposeUiTest.show(vararg channels: RemoteNotificationChannel) {
        runBlocking { settings.set(EpisodeNotificationSettings(newEpisodes = false, remoteChannels = channels.toList())) }
        val vm = RemoteNotificationViewModel(settings) {
            tested += it
            testResult.await()
        }
        setContent {
            ProvideCompositionLocalsForPreview {
                SettingsTab { RemoteNotificationGroup(vm) }
            }
        }
    }

    private fun AniComposeUiTest.clickTag(tag: String) {
        onNodeWithTag(tag).performClick()
        waitForIdle()
    }

    private fun AniComposeUiTest.field(field: RemoteNotificationField) =
        onNodeWithTag(RemoteNotificationTestTags.field(field))

    private fun AniComposeUiTest.isTestEnabled() = SemanticsProperties.Disabled !in
            onNodeWithTag(RemoteNotificationTestTags.TEST).fetchSemanticsNode().config

    private fun AniComposeUiTest.add(type: RemoteNotificationChannelType) {
        clickTag(RemoteNotificationTestTags.ADD)
        clickTag(RemoteNotificationTestTags.type(type))
    }

    @Test
    fun `add a telegram channel`() = runAniComposeUiTest {
        show()
        add(RemoteNotificationChannelType.TELEGRAM)
        field(RemoteNotificationField.URL).assertDoesNotExist()
        onNodeWithTag(RemoteNotificationTestTags.DELETE).assertDoesNotExist()

        field(RemoteNotificationField.TOKEN).performTextInput(" 123:abc ")
        onNodeWithTag(RemoteNotificationTestTags.SAVE).assertIsNotEnabled()
        field(RemoteNotificationField.TARGET).performTextInput("42")
        val shownToken = field(RemoteNotificationField.TOKEN).fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        assertFalse("123" in shownToken, shownToken)

        clickTag(RemoteNotificationTestTags.SAVE)
        waitUntil { channels().isNotEmpty() }
        val saved = channels().single()
        assertEquals(
            RemoteNotificationChannel(saved.id, RemoteNotificationChannelType.TELEGRAM, token = "123:abc", target = "42"),
            saved,
        )
        assertFalse(runBlocking { settings.flow.first().newEpisodes })
        onNodeWithTag(RemoteNotificationTestTags.SAVE).assertDoesNotExist()
        onNodeWithTag(RemoteNotificationTestTags.channel(saved.id)).assertExists()
    }

    @Test
    fun `invalid address and topic cannot be saved`() = runAniComposeUiTest {
        show()
        add(RemoteNotificationChannelType.NTFY)
        onNodeWithTag(RemoteNotificationTestTags.SAVE).assertIsNotEnabled()
        field(RemoteNotificationField.TARGET).performTextInput("my")
        onNodeWithTag(RemoteNotificationTestTags.SAVE).assertIsEnabled()
        field(RemoteNotificationField.URL).performTextInput("server")
        onNodeWithTag(RemoteNotificationTestTags.SAVE).assertIsNotEnabled()
        field(RemoteNotificationField.URL).performTextInputSelection(TextRange.Zero)
        field(RemoteNotificationField.URL).performTextInput("http://")
        onNodeWithTag(RemoteNotificationTestTags.SAVE).assertIsEnabled()
        field(RemoteNotificationField.TARGET).performTextInput("/topic")
        onNodeWithTag(RemoteNotificationTestTags.SAVE).assertIsNotEnabled()
    }

    @Test
    fun `switch off edit and delete a channel`() = runAniComposeUiTest {
        show(telegram, telegram.copy(id = "2"))
        onNode(
            isToggleable() and hasAnyAncestor(hasTestTag(RemoteNotificationTestTags.channel("1"))),
            useUnmergedTree = true,
        ).performClick()
        waitUntil { !channels()[0].enabled }
        waitForIdle()

        clickTag(RemoteNotificationTestTags.channel("1"))
        field(RemoteNotificationField.TARGET).performTextInput("7")
        clickTag(RemoteNotificationTestTags.SAVE)
        waitUntil { channels()[0].target != "42" }
        assertEquals(listOf("1", "2"), channels().map { it.id })
        assertEquals("old-token", channels()[0].token)
        assertFalse(channels()[0].enabled)
        assertEquals("42", channels()[1].target)

        clickTag(RemoteNotificationTestTags.channel("1"))
        onNodeWithTag(RemoteNotificationTestTags.DELETE).performScrollTo().performClick()
        waitUntil { channels().size == 1 }
        assertEquals("2", channels().single().id)
        waitUntil { onAllNodesWithText("Telegram").fetchSemanticsNodes().size == 1 }
    }

    @Test
    fun `test message uses the entered values and shows the result`() = runAniComposeUiTest {
        show(telegram)
        clickTag(RemoteNotificationTestTags.channel("1"))
        field(RemoteNotificationField.TARGET).performTextInput("7")
        val entered = requireNotNull(
            field(RemoteNotificationField.TARGET).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText),
        ).text
        onNodeWithTag(RemoteNotificationTestTags.TEST).performScrollTo().performClick()
        waitUntil { tested.size == 1 }
        assertEquals(telegram.copy(target = entered), tested.single())
        onNodeWithTag(RemoteNotificationTestTags.TEST).assertIsNotEnabled()

        fun resultText() = onNodeWithTag(RemoteNotificationTestTags.TEST_RESULT).fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString { it.text }

        testResult.complete(RemoteNotificationResult.Rejected(418))
        waitUntil { isTestEnabled() }
        val rejected = resultText()
        assertEquals(true, "418" in rejected, rejected)

        testResult = CompletableDeferred(RemoteNotificationResult.Success)
        onNodeWithTag(RemoteNotificationTestTags.TEST).performClick()
        waitUntil { tested.size == 2 && isTestEnabled() }
        assertFalse("418" in resultText())

        // 修改内容后旧的结果不再适用
        field(RemoteNotificationField.TARGET).performTextInput("8")
        onNodeWithTag(RemoteNotificationTestTags.TEST_RESULT).assertDoesNotExist()
        assertEquals(listOf(telegram), channels())
    }
}
