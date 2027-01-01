/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import me.him188.ani.app.domain.cast.CastMediaPublisher
import me.him188.ani.app.domain.cast.transcode.FFmpegKitCastFFmpeg
import me.him188.ani.app.domain.foundation.DefaultHttpClientProvider
import me.him188.ani.app.domain.media.hls.HlsFixtureOrigin
import me.him188.ani.app.domain.media.hls.PlatformHlsPlaybackPreparer
import me.him188.ani.app.domain.media.player.data.AniSystemFileMediaData
import me.him188.ani.app.domain.settings.NoProxyProvider
import me.him188.ani.utils.io.inSystem
import me.him188.ani.utils.io.toKtPath
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.openani.mediamp.ffmpeg.FFmpegKit
import org.openani.mediamp.source.MediaData
import org.openani.mediamp.source.MediaExtraFiles
import org.openani.mediamp.source.SystemFileMediaData
import org.openani.mediamp.source.UriMediaData
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 用应用内置的 FFmpeg 实际读取声音. 源片段也由它生成: 前 10 秒 440 Hz, 之后 880 Hz.
 */
class FFmpegDubbingAudioSourceTest {
    private class Fixture(val directory: File, val origin: HlsFixtureOrigin, val factory: FFmpegDubbingAudioSource.Factory) {
        val clip = File(directory, "clip.mkv")
        val temporary = File(directory, "temporary")
        fun file(): MediaData = AniSystemFileMediaData(SystemFileMediaData(Path(clip.path), MediaExtraFiles.EMPTY))
    }

    private fun withFixture(block: suspend Fixture.() -> Unit) = runBlocking {
        val loading = runCatching { FFmpegKit.useDefaultRuntimeLibraryDirectory() }
        assumeTrue(loading.isSuccess) { "FFmpeg is not available on this machine: ${loading.exceptionOrNull()?.stackTraceToString()}" }
        val ffmpeg = FFmpegKitCastFFmpeg()
        val directory = Files.createTempDirectory("dubbing-audio-test").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val provider = DefaultHttpClientProvider(NoProxyProvider, scope)
        val origin = HlsFixtureOrigin()
        try {
            val fixture = Fixture(
                directory, origin,
                FFmpegDubbingAudioSource.Factory(
                    ffmpeg, CastMediaPublisher(provider, PlatformHlsPlaybackPreparer(provider)),
                    createDirectory = { File(directory, "temporary").apply { mkdirs() }.toKtPath().inSystem },
                ),
            )
            val exitCode = ffmpeg.execute(
                listOf(
                    "-hide_banner", "-nostdin", "-y",
                    "-f", "lavfi", "-t", "10", "-i", "sine=frequency=440:sample_rate=48000",
                    "-f", "lavfi", "-t", "10", "-i", "sine=frequency=880:sample_rate=48000",
                    "-filter_complex", "[0:a][1:a]concat=n=2:v=0:a=1,aformat=channel_layouts=stereo[a]",
                    "-map", "[a]", "-c:a", "aac", fixture.clip.path,
                ),
            )
            assertEquals(0, exitCode)
            withTimeout(60.seconds) { fixture.block() }
        } finally {
            provider.forceReleaseAll()
            scope.cancel()
            origin.close()
            directory.deleteRecursively()
        }
    }

    private suspend fun DubbingAudioSource.checkContent() {
        val first = read(2_000, 3_000)
        assertEquals(3.0, first.size / 16000.0, 0.05)
        assertEquals(440.0, first.frequency(), 5.0)
        val second = read(15_000, 30_000)
        assertEquals(5.0, second.size / 16000.0, 0.1)
        assertEquals(880.0, second.frequency(), 5.0)
        val across = read(9_000, 2_000)
        val change = (0 until 20).first { across.copyOfRange(it * 1600, (it + 1) * 1600).frequency() > 660 }
        assertTrue(abs(change - 10) <= 1, "$change")
    }

    private fun FloatArray.frequency(): Double = (1 until size).count { this[it - 1] < 0 && this[it] >= 0 } * 16000.0 / size

    @Test
    fun `reads any part of a local file`() = withFixture {
        factory.open(file()).use { it.checkContent() }
        assertFalse(temporary.exists())
    }

    @Test
    fun `reads a web video through the local relay`() = withFixture {
        origin.extraBodies["/clip.mkv"] = clip.readBytes()
        factory.open(UriMediaData(origin.url("/clip.mkv"), mapOf("Referer" to "https://example.com"))).use {
            it.checkContent()
        }
    }
}
