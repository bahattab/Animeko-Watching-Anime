package me.him188.ani.app.ui.subject.episode.details

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingStatus
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.AniComposeUiTest
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.ui.subject.episode.details.components.LiveDubbingSection
import me.him188.ani.app.ui.subject.episode.details.components.LiveDubbingSectionTestTags
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveDubbingSectionTest {
    private var settings by mutableStateOf(LiveDubbingSettings.Default)
    private var modelState by mutableStateOf<DubbingModelState>(DubbingModelState.NotDownloaded)
    private var isWaitingForWifi by mutableStateOf(false)
    private val actions = mutableListOf<String>()

    private fun AniComposeUiTest.show() = setContent {
        ProvideCompositionLocalsForPreview {
            LiveDubbingSection(
                settings, { settings = it }, modelState, isWaitingForWifi, LiveDubbingStatus.Idle,
                modelBytes = 630_000_000,
                onRetryDownload = { actions += "retry" },
                onUseMeteredNetwork = { actions += "metered" },
            )
        }
    }

    private fun AniComposeUiTest.language(language: DubbingLanguage) =
        onNodeWithTag(LiveDubbingSectionTestTags.language(language))

    @Test
    fun `each language has a button that turns dubbing on and off`() = runAniComposeUiTest {
        show()
        language(DubbingLanguage.ARABIC).assertIsNotSelected()
        language(DubbingLanguage.ENGLISH).assertIsNotSelected().performClick()
        assertEquals(LiveDubbingSettings(enabled = true, language = DubbingLanguage.ENGLISH), settings)
        language(DubbingLanguage.ENGLISH).assertIsSelected()

        language(DubbingLanguage.ARABIC).performClick()
        assertEquals(LiveDubbingSettings(enabled = true, language = DubbingLanguage.ARABIC), settings)
        language(DubbingLanguage.ENGLISH).assertIsNotSelected()

        language(DubbingLanguage.ARABIC).assertIsSelected().performClick()
        assertEquals(LiveDubbingSettings(enabled = false, language = DubbingLanguage.ARABIC), settings)
    }

    @Test
    fun `explains the first download and offers a way on when it stops`() = runAniComposeUiTest {
        show()
        onNodeWithTag(LiveDubbingSectionTestTags.MESSAGE).assertIsDisplayed()
        onNodeWithTag(LiveDubbingSectionTestTags.RETRY).assertDoesNotExist()

        settings = settings.copy(enabled = true)
        isWaitingForWifi = true
        waitForIdle()
        onNodeWithTag(LiveDubbingSectionTestTags.USE_METERED).performClick()

        isWaitingForWifi = false
        modelState = DubbingModelState.Failed
        waitForIdle()
        onNodeWithTag(LiveDubbingSectionTestTags.RETRY).performClick()
        assertEquals(listOf("metered", "retry"), actions)

        modelState = DubbingModelState.Ready
        waitForIdle()
        onNodeWithTag(LiveDubbingSectionTestTags.RETRY).assertDoesNotExist()
        onNodeWithTag(LiveDubbingSectionTestTags.MESSAGE).assertDoesNotExist()
    }
}
