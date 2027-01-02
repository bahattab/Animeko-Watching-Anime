/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.subject.details.autodownload

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.datastore.preferences.core.emptyPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.him188.ani.app.data.models.preference.AutoDownloadSubscription
import me.him188.ani.app.data.persistent.MemoryDataStore
import me.him188.ani.app.data.repository.autobangumi.AutoBangumiRepository
import me.him188.ani.app.data.repository.user.PreferencesRepositoryImpl
import me.him188.ani.app.domain.autodownload.AutoDownloadService
import me.him188.ani.app.domain.autodownload.AutoDownloadStatus
import me.him188.ani.app.domain.autodownload.AutoDownloadSubscriptionState
import me.him188.ani.app.domain.foundation.LoadError
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.AniComposeUiTest
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.ui.subject.details.sections.SectionHeaderAutoDownloadButton
import me.him188.ani.utils.ktor.asScopedHttpClient
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AutoDownloadSubscriptionContentTest {
    private val originalLocale = Locale.getDefault()

    @BeforeTest
    fun setLocale() = Locale.setDefault(Locale.ENGLISH)

    @AfterTest
    fun restoreLocale() = Locale.setDefault(originalLocale)

    private class FakeService : AutoDownloadService {
        override val subscriptions = MutableStateFlow(emptyList<AutoDownloadSubscriptionState>())
        val checks = mutableListOf<Int?>()
        var subscribeCount = 0
        val current get() = subscriptions.value.singleOrNull()?.subscription

        override fun subscription(subjectId: Int): Flow<AutoDownloadSubscriptionState?> =
            subscriptions.map { list -> list.find { it.subscription.subjectId == subjectId } }

        override suspend fun subscribe(subscription: AutoDownloadSubscription) {
            subscribeCount++
            subscriptions.value =
                listOf(AutoDownloadSubscriptionState(subscription, AutoDownloadStatus.UpToDate, null))
        }

        override suspend fun unsubscribe(subjectId: Int) {
            subscriptions.value = emptyList()
        }

        override suspend fun checkNow(subjectId: Int?) {
            checks += subjectId
        }

        fun setStatus(status: AutoDownloadStatus) =
            subscriptions.update { list -> list.map { it.copy(status = status) } }
    }

    private val service = FakeService()

    private fun serverViewModel() = AutoDownloadViewModel(
        listOf("Name"),
        AutoBangumiRepository(
            PreferencesRepositoryImpl(MemoryDataStore(emptyPreferences())).autoBangumiConfig,
            HttpClient(MockEngine { respond("") }).asScopedHttpClient(),
        ),
    )

    private fun runSheetTest(
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        hasService: Boolean = true,
        block: AniComposeUiTest.() -> Unit,
    ) = runAniComposeUiTest {
        setContent {
            ProvideCompositionLocalsForPreview {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    AutoDownloadSheetContent(
                        if (!hasService) null else remember {
                            AutoDownloadSubscriptionViewModel(12, "Show", service, flowOf(listOf("SubsPlease", "Known")))
                        },
                        serverViewModel = { remember { serverViewModel() } },
                    )
                }
            }
        }
        waitForIdle()
        block()
    }

    private fun AniComposeUiTest.chip(groupTag: String, text: String) =
        onNode(hasText(text) and hasAnyAncestor(hasTestTag(groupTag)))

    @Test
    fun `switch subscribes and unsubscribes and restores the preferences`() = runSheetTest {
        onNodeWithTag(AutoDownloadTestTags.STATUS).assertDoesNotExist()
        onNodeWithTag(AutoDownloadTestTags.ENABLE).assertIsOff().performClick()
        waitForIdle()
        onNodeWithTag(AutoDownloadTestTags.ENABLE).assertIsOn()
        val created = service.current!!
        assertEquals("Show", created.subjectName)
        assertTrue(created.subscribedAt > 0)
        assertEquals(AutoDownloadSubscription(12, "Show", subscribedAt = created.subscribedAt), created)

        chip(AutoDownloadTestTags.RESOLUTION, "1080P").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag(AutoDownloadTestTags.ENABLE).performScrollTo().performClick()
        waitForIdle()
        assertNull(service.current)
        onNodeWithTag(AutoDownloadTestTags.ENABLE).assertIsOff().performClick()
        waitForIdle()
        assertEquals("1080P", service.current?.resolution)
    }

    @Test
    fun `preferences are saved`() = runSheetTest {
        onNodeWithTag(AutoDownloadTestTags.ENABLE).performClick()
        waitForIdle()
        chip(AutoDownloadTestTags.RESOLUTION, "Any").assertIsSelected()
        chip(AutoDownloadTestTags.RESOLUTION, "720P").performScrollTo().performClick()
        chip(AutoDownloadTestTags.SUBTITLE_LANGUAGE, "Traditional Chinese").performScrollTo().performClick()
        onNodeWithTag(AutoDownloadTestTags.AIRED).performScrollTo().assertIsOff().performClick()
        waitForIdle()
        onNodeWithTag(AutoDownloadTestTags.AIRED).assertIsOn()
        assertEquals(
            listOf("720P", "CHT", true),
            service.current!!.let { listOf(it.resolution, it.subtitleLanguageId, it.downloadAired) },
        )
        chip(AutoDownloadTestTags.RESOLUTION, "Any").performScrollTo().performClick()
        waitForIdle()
        assertNull(service.current?.resolution)
    }

    @Test
    fun `release group is saved when typing ends and not on every character`() = runSheetTest {
        onNodeWithTag(AutoDownloadTestTags.ENABLE).performClick()
        waitForIdle()
        val before = service.subscribeCount
        onNodeWithTag(AutoDownloadTestTags.ALLIANCE).performScrollTo().performTextInput(" My")
        waitForIdle()
        onNodeWithTag(AutoDownloadTestTags.ALLIANCE).performTextInput(" group ")
        waitForIdle()
        service.setStatus(AutoDownloadStatus.Checking)
        waitForIdle()
        assertEquals(before, service.subscribeCount)
        onNodeWithTag(AutoDownloadTestTags.ALLIANCE).assertTextContains(" My group ").performImeAction()
        waitForIdle()
        assertEquals("My group", service.current?.alliance)
        assertEquals(before + 1, service.subscribeCount)

        onNodeWithText("SubsPlease").performScrollTo().performClick()
        waitForIdle()
        assertEquals("SubsPlease", service.current?.alliance)
        onNodeWithTag(AutoDownloadTestTags.ALLIANCE).assertTextContains("SubsPlease")
    }

    private fun checkStatuses(layoutDirection: LayoutDirection, checkNow: String, texts: List<Pair<AutoDownloadStatus, String>>) =
        runSheetTest(layoutDirection) {
            onNodeWithTag(AutoDownloadTestTags.ENABLE).performClick()
            waitForIdle()
            for ((status, text) in texts) {
                service.setStatus(status)
                waitForIdle()
                onNodeWithTag(AutoDownloadTestTags.STATUS).assertIsDisplayed().assertTextEquals(text)
                val button = onNodeWithText(checkNow)
                if (status == AutoDownloadStatus.Checking) button.assertIsNotEnabled() else button.assertIsEnabled()
            }
            onNodeWithText(checkNow).performClick()
            waitForIdle()
            assertEquals(listOf<Int?>(12), service.checks)
        }

    @Test
    fun `shows every status in English`() = checkStatuses(
        LayoutDirection.Ltr, "Check now",
        listOf(
            AutoDownloadStatus.UpToDate to "Up to date",
            AutoDownloadStatus.Checking to "Looking for new episodes…",
            AutoDownloadStatus.Added(2) to "Episodes added to downloads: 2",
            AutoDownloadStatus.WaitingForRelease(3) to
                    "Episodes waiting for a matching release: 3",
            AutoDownloadStatus.WaitingForUnmeteredNetwork to "Waiting for Wi-Fi",
            AutoDownloadStatus.Failed(LoadError.NetworkError) to "Check failed: Network error",
            AutoDownloadStatus.Failed(LoadError.UnknownError(IllegalStateException("internal"))) to
                    "Check failed. The app will try again later.",
        ),
    )

    @Test
    fun `shows every status in Arabic`() {
        Locale.setDefault(Locale.forLanguageTag("ar"))
        checkStatuses(
            LayoutDirection.Rtl, "التحقق الآن",
            listOf(
                AutoDownloadStatus.UpToDate to "لا توجد حلقات جديدة",
                AutoDownloadStatus.Checking to "جارٍ البحث عن حلقات جديدة…",
                AutoDownloadStatus.Added(2) to "الحلقات المضافة إلى التنزيلات: 2",
                AutoDownloadStatus.WaitingForRelease(3) to
                        "الحلقات التي تنتظر صدور ملف مطابق: 3",
                AutoDownloadStatus.WaitingForUnmeteredNetwork to "في انتظار Wi-Fi",
                AutoDownloadStatus.Failed(LoadError.NetworkError) to "تعذّر التحقق: خطأ في الشبكة",
                AutoDownloadStatus.Failed(LoadError.UnknownError(null)) to
                        "تعذّر التحقق. سيحاول التطبيق مجددًا لاحقًا.",
            ),
        )
    }

    @Test
    fun `a paused subscription can be resumed`() {
        val paused = AutoDownloadSubscription(12, "Show", enabled = false, subscribedAt = 1, alliance = "Group")
        service.subscriptions.value =
            listOf(AutoDownloadSubscriptionState(paused, AutoDownloadStatus.UpToDate, null))
        runSheetTest {
            onNodeWithText("Paused").assertIsDisplayed()
            onNodeWithTag(AutoDownloadTestTags.ENABLE).assertIsOff().performClick()
            waitForIdle()
            assertEquals(paused.copy(enabled = true), service.current)
            onNodeWithTag(AutoDownloadTestTags.ALLIANCE).assertTextContains("Group")
        }
    }

    @Test
    fun `server mode opens from the built-in mode and returns`() = runSheetTest {
        onNodeWithTag(AutoDownloadTestTags.USE_SERVER).performScrollTo().performClick()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodes(hasTestTag(AutoDownloadTestTags.SERVER)).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag(AutoDownloadTestTags.ENABLE).assertDoesNotExist()
        onNodeWithTag(AutoDownloadTestTags.BACK).performClick()
        waitForIdle()
        onNodeWithTag(AutoDownloadTestTags.ENABLE).assertIsDisplayed()
    }

    @Test
    fun `only the server mode is shown when the platform has no built-in mode`() = runSheetTest(hasService = false) {
        waitUntil(timeoutMillis = 10_000) {
            onAllNodes(hasTestTag(AutoDownloadTestTags.SERVER)).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag(AutoDownloadTestTags.BACK).assertDoesNotExist()
        onNodeWithTag(AutoDownloadTestTags.USE_SERVER).assertDoesNotExist()
    }

    @Test
    fun `button tells whether auto download is on`() = runAniComposeUiTest {
        var isOn by mutableStateOf(false)
        setContent {
            ProvideCompositionLocalsForPreview {
                SectionHeaderAutoDownloadButton(onClick = {}, showLabel = false, isOn = isOn)
            }
        }
        onNodeWithContentDescription("Auto download").assertIsDisplayed()
        isOn = true
        waitForIdle()
        onNodeWithContentDescription("Auto download is on").assertIsDisplayed()
    }
}
