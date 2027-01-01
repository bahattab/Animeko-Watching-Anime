/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.player.extension

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondOk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.dubbing.DubbingFailure
import me.him188.ani.app.domain.dubbing.DubbingModelAutoDownloader
import me.him188.ani.app.domain.dubbing.DubbingModelManager
import me.him188.ani.app.domain.dubbing.FakeDubbingAudioOutput
import me.him188.ani.app.domain.dubbing.FakeDubbingAudioSource
import me.him188.ani.app.domain.dubbing.FakeDubbingEngine
import me.him188.ani.app.domain.dubbing.LiveDubbingService
import me.him188.ani.app.domain.dubbing.LiveDubbingStatus
import me.him188.ani.app.domain.episode.EpisodePlayerTestSuite
import me.him188.ani.app.domain.translation.TranslationBackend
import me.him188.ani.utils.coroutines.childScope
import me.him188.ani.utils.io.SystemPaths
import me.him188.ani.utils.io.createTempDirectory
import me.him188.ani.utils.ktor.asScopedHttpClient
import org.openani.mediamp.test.TestMediampPlayer

class LiveDubbingExtensionTest : AbstractPlayerExtensionTest() {
    private val settings = MutableStateFlow(LiveDubbingSettings(enabled = true, originalVolume = 0.2f))
    private val engines = mutableListOf<FakeDubbingEngine>()
    private val output = FakeDubbingAudioOutput()
    private val volumes = mutableListOf<Float>()
    private var translate: suspend (List<String>) -> List<String> = { it }

    private class Case(val scope: CoroutineScope, val player: TestMediampPlayer, val service: LiveDubbingService)

    private suspend fun TestScope.withCase(block: suspend Case.() -> Unit) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val testScope = this.childScope()
        val suite = EpisodePlayerTestSuite(this, testScope)
        val models = DubbingModelManager(
            SystemPaths.createTempDirectory("dubbing-extension-test"),
            HttpClient(MockEngine { respondOk() }).asScopedHttpClient(),
            testScope, files = emptyList(), ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val service = LiveDubbingService(
            models,
            DubbingModelAutoDownloader(models, settings.map { it.enabled }, flowOf(false), testScope),
            createEngine = { FakeDubbingEngine().also(engines::add) },
            openSource = { FakeDubbingAudioSource(durationMillis = DURATION) },
            createOutput = { output },
            volumeController = { _, volume -> volumes += volume },
            translationBackend = flowOf(
                object : TranslationBackend {
                    override suspend fun translate(
                        texts: List<String>,
                        sourceLanguage: String?,
                        targetLanguage: String,
                    ): List<String> = this@LiveDubbingExtensionTest.translate(texts)
                },
            ),
            httpClient = HttpClient(MockEngine { respondOk() }).asScopedHttpClient(),
        )
        val state = suite.createState(
            extensions = listOf(EpisodePlayerExtensionFactory { context, _ -> LiveDubbingExtension(context, service, settings) }),
        )
        state.onUIReady()
        suite.player.loadMedia(DURATION)
        suite.setMediaDuration(DURATION)
        suite.player.play()
        testScheduler.advanceTimeBy(1.seconds)
        try {
            Case(testScope, suite.player, service).block()
        } finally {
            testScope.cancel()
        }
    }

    /** 像真正的播放器那样推进播放位置. */
    private fun TestScope.playTo(player: TestMediampPlayer, positionMillis: Long) {
        while (player.currentPositionMillis.value < positionMillis) {
            player.injectPosition(player.currentPositionMillis.value + 50)
            testScheduler.advanceTimeBy(50.milliseconds)
            testScheduler.runCurrent()
        }
    }

    @Test
    fun `speaks over the quieter original while playing`() = runTest {
        withCase {
            assertEquals(LiveDubbingStatus.Active(isTooSlow = false), service.status.value)
            playTo(player, 2_000)
            output.isFinished = true
            playTo(player, 5_500)
            assertEquals(2, output.played.size)
            assertEquals(0.2f, volumes.last())
            output.isFinished = true
            playTo(player, 8_000)
            assertEquals(1f, volumes.last())
        }
    }

    @Test
    fun `stops and restores the original when turned off`() = runTest {
        withCase {
            playTo(player, 5_500)
            settings.value = settings.value.copy(enabled = false)
            testScheduler.runCurrent()
            assertEquals(LiveDubbingStatus.Idle, service.status.value)
            assertEquals(1f, volumes.last())
            assertEquals("close", output.calls.last())
            assertTrue(engines.single().isClosed)
        }
    }

    @Test
    fun `starts again from the position the user seeked to`() = runTest {
        withCase {
            playTo(player, 1_000)
            val before = output.played.size
            player.injectPosition(500_000)
            testScheduler.advanceTimeBy(1.seconds)
            playTo(player, 505_500)
            assertTrue(output.played.size >= before + 1, "${output.played.size}")
            assertEquals(1, engines.size)
        }
    }

    @Test
    fun `tries again later when translation is unavailable`() = runTest {
        translate = { error("HTTP 429") }
        withCase {
            testScheduler.advanceTimeBy(10.seconds)
            assertEquals(LiveDubbingStatus.Failed(DubbingFailure.TRANSLATION), service.status.value)
            translate = { it }
            testScheduler.advanceTimeBy(31.seconds)
            assertEquals(LiveDubbingStatus.Active(isTooSlow = false), service.status.value)
            assertEquals(listOf(true, false), engines.map { it.isClosed })
        }
    }

    private companion object {
        const val DURATION = 1_200_000L
    }
}
