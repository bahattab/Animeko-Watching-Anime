/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.settings.tabs.autodownload

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import me.him188.ani.app.data.models.preference.AutoDownloadSettings
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.domain.autodownload.AutoDownloadStatus
import me.him188.ani.app.domain.autodownload.AutoDownloadSubscriptionState
import me.him188.ani.app.domain.foundation.LoadError
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.AniComposeUiTest
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.ui.settings.SettingsTab
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AutoDownloadGroupTest {
    private val originalLocale = Locale.getDefault()

    @BeforeTest
    fun setLocale() = Locale.setDefault(Locale.ENGLISH)

    @AfterTest
    fun restoreLocale() = Locale.setDefault(originalLocale)

    private var subscriptions by mutableStateOf(emptyList<AutoDownloadSubscriptionState>())
    private var settings by mutableStateOf(AutoDownloadSettings.Default)
    private val actions = mutableListOf<String>()

    private fun state(
        id: Int,
        name: String,
        status: AutoDownloadStatus = AutoDownloadStatus.UpToDate,
        enabled: Boolean = true,
    ) = AutoDownloadSubscriptionState(AutoDownloadSubscription(id, name, enabled), status, null)

    private fun AniComposeUiTest.show(layoutDirection: LayoutDirection = LayoutDirection.Ltr) {
        setContent {
            ProvideCompositionLocalsForPreview {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        SettingsTab {
                            AutoDownloadGroup(
                                subscriptions, settings,
                                onUpdateSettings = { settings = settings.it() },
                                onUpdateSubscription = { new ->
                                    subscriptions = subscriptions.map {
                                        if (it.subscription.subjectId == new.subjectId) it.copy(subscription = new) else it
                                    }
                                },
                                onRemove = { id -> subscriptions = subscriptions.filter { it.subscription.subjectId != id } },
                                onCheckAll = { actions += "check all" },
                                onOpenSubject = { actions += "open ${it.subjectId}" },
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun `empty list tells how to add a show`() = runAniComposeUiTest {
        show()
        onNodeWithText("No shows yet. Open a show and press Auto download to add it.").assertIsDisplayed()
        onNodeWithText("Check all now").assertDoesNotExist()
    }

    @Test
    fun `a subscription can be paused and resumed`() = runAniComposeUiTest {
        subscriptions = listOf(state(1, "First"), state(2, "Second"))
        show()
        onNodeWithContentDescription("Auto download for Second").performClick()
        waitForIdle()
        assertEquals(listOf(true, false), subscriptions.map { it.subscription.enabled })
        onNodeWithText("Paused", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithContentDescription("Auto download for Second").performClick()
        waitForIdle()
        onNodeWithText("Paused", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(emptyList(), actions)
    }

    @Test
    fun `removing a subscription needs a confirmation`() = runAniComposeUiTest {
        subscriptions = listOf(state(1, "First"), state(2, "Second"))
        show()
        onNodeWithContentDescription("Remove First").performClick()
        waitForIdle()
        onNodeWithText("Cancel").performClick()
        waitForIdle()
        assertEquals(2, subscriptions.size)
        onNodeWithContentDescription("Remove First").performClick()
        waitForIdle()
        onNodeWithTag(AutoDownloadGroupTestTags.REMOVE_CONFIRM).performClick()
        waitForIdle()
        assertEquals(listOf(2), subscriptions.map { it.subscription.subjectId })
        onNodeWithTag(AutoDownloadGroupTestTags.REMOVE_CONFIRM).assertDoesNotExist()
    }

    @Test
    fun `opens a show and checks all`() = runAniComposeUiTest {
        subscriptions = listOf(state(1, "First"))
        show()
        onNodeWithText("First").performClick()
        onNodeWithText("Check all now").performClick()
        waitForIdle()
        assertEquals(listOf("open 1", "check all"), actions)
        subscriptions = listOf(state(1, "First", AutoDownloadStatus.Checking))
        waitForIdle()
        onNodeWithText("Check all now").assertIsNotEnabled()
    }

    private fun checkStatuses(layoutDirection: LayoutDirection, texts: List<Pair<AutoDownloadStatus, String>>) =
        runAniComposeUiTest {
            subscriptions = texts.mapIndexed { index, (status, _) -> state(index, "Show $index", status) }
            show(layoutDirection)
            for ((_, text) in texts) {
                onNodeWithText(text, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            }
        }

    @Test
    fun `shows every status in English`() = checkStatuses(
        LayoutDirection.Ltr,
        listOf(
            AutoDownloadStatus.UpToDate to "Up to date",
            AutoDownloadStatus.Checking to "Looking for new episodes…",
            AutoDownloadStatus.Added(2) to "Episodes added to downloads: 2",
            AutoDownloadStatus.WaitingForRelease(3) to
                    "Episodes waiting for a matching release: 3",
            AutoDownloadStatus.WaitingForUnmeteredNetwork to "Waiting for Wi-Fi",
            AutoDownloadStatus.Failed(LoadError.NetworkError) to "Check failed: Network error",
        ),
    )

    @Test
    fun `shows every status in Arabic`() {
        Locale.setDefault(Locale.forLanguageTag("ar"))
        checkStatuses(
            LayoutDirection.Rtl,
            listOf(
                AutoDownloadStatus.UpToDate to "لا توجد حلقات جديدة",
                AutoDownloadStatus.Checking to "جارٍ البحث عن حلقات جديدة…",
                AutoDownloadStatus.Added(2) to "الحلقات المضافة إلى التنزيلات: 2",
                AutoDownloadStatus.WaitingForRelease(3) to
                        "الحلقات التي تنتظر صدور ملف مطابق: 3",
                AutoDownloadStatus.WaitingForUnmeteredNetwork to "في انتظار Wi-Fi",
                AutoDownloadStatus.Failed(LoadError.NetworkError) to "تعذّر التحقق: خطأ في الشبكة",
            ),
        )
    }

    @Test
    fun `options are saved`() = runAniComposeUiTest {
        show()
        onNode(
            hasAnyAncestor(hasTestTag(AutoDownloadGroupTestTags.INTERVAL)) and
                    SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.SetProgress) { it(24f) }
        onNodeWithTag(AutoDownloadGroupTestTags.METERED).performScrollTo().performClick()
        onNodeWithTag(AutoDownloadGroupTestTags.REVISION).performScrollTo().performClick()
        waitForIdle()
        assertEquals(
            AutoDownloadSettings(checkIntervalHours = 24, allowMeteredNetwork = true, replaceWithRevision = false),
            settings,
        )
    }

    @Test
    fun `excluded words are added once and removed`() = runAniComposeUiTest {
        show()
        val input = onNodeWithTag(AutoDownloadGroupTestTags.EXCLUDED_INPUT)
        input.performScrollTo().performTextInput(" HEVC ")
        input.performImeAction()
        waitForIdle()
        input.performTextInput("hevc")
        onNodeWithContentDescription("Add a word").performScrollTo().performClick()
        waitForIdle()
        assertEquals(listOf("HEVC"), settings.excludedKeywords)
        onNodeWithText("HEVC").performScrollTo().performClick()
        waitForIdle()
        assertEquals(emptyList(), settings.excludedKeywords)
    }
}
