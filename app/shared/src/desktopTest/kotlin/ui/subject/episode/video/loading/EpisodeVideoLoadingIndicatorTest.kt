/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.subject.episode.video.loading

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.onNodeWithTag
import me.him188.ani.app.domain.player.VideoLoadingState
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.exists
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.app.videoplayer.ui.TAG_VIDEO_LOADING_PROGRESS
import me.him188.ani.datasources.api.topic.FileSize
import org.openani.mediamp.MediaStatus
import org.openani.mediamp.PlayerState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class EpisodeVideoLoadingIndicatorTest {
    private var loading by mutableStateOf<VideoLoadingState>(VideoLoadingState.Initial)
    private var player by mutableStateOf(PlayerState.Initial)
    private var position by mutableStateOf(0L)
    private var isSelecting by mutableStateOf(true)

    private val SemanticsNodeInteractionsProvider.hasProgress
        get() = onNodeWithTag(TAG_VIDEO_LOADING_PROGRESS, useUnmergedTree = true).exists()

    private val ready = PlayerState(MediaStatus.Ready, playWhenReady = true, isBuffering = false)

    private fun runTest(block: ComposeUiTest.() -> Unit) = runAniComposeUiTest {
        setContent {
            ProvideCompositionLocalsForPreview {
                val isStarting = rememberIsPlaybackStarting(loading, player) { position }
                if (shouldShowVideoLoadingIndicator(loading, player.isBuffering || isStarting, playerError = false)) {
                    EpisodeVideoLoadingIndicator(
                        loading, { FileSize.Unspecified },
                        optimizeForFullscreen = false, isSelectingMedia = isSelecting,
                    )
                }
            }
        }
        block()
    }

    @Test
    fun `progress is shown from selecting a source until the video moves`() = runTest {
        assertEquals(true, hasProgress)
        runOnIdle { loading = VideoLoadingState.ResolvingSource }
        assertEquals(true, hasProgress)
        runOnIdle { loading = VideoLoadingState.DecodingData(null) }
        assertEquals(true, hasProgress)
        runOnIdle {
            loading = VideoLoadingState.Succeed(null)
            player = ready
        }
        assertEquals(true, hasProgress)
        runOnIdle { position = 100 }
        waitForIdle()
        assertEquals(false, hasProgress)
        runOnIdle { player = ready.copy(isBuffering = true) }
        assertEquals(true, hasProgress)
    }

    @Test
    fun `no endless progress when the user has to choose or playback failed`() = runTest {
        runOnIdle { isSelecting = false }
        assertEquals(false, hasProgress)
        runOnIdle { loading = VideoLoadingState.NetworkError }
        assertEquals(false, hasProgress)
    }

    @Test
    fun `a paused video is not loading`() = runTest {
        runOnIdle {
            loading = VideoLoadingState.Succeed(null)
            player = ready.copy(playWhenReady = false)
        }
        waitForIdle()
        assertEquals(false, hasProgress)
    }

    @Test
    fun `the next episode shows progress again`() = runTest {
        runOnIdle {
            loading = VideoLoadingState.Succeed(null)
            player = ready
        }
        waitForIdle()
        runOnIdle { position = 5000 }
        waitForIdle()
        assertEquals(false, hasProgress)
        runOnIdle { loading = VideoLoadingState.Initial }
        assertEquals(true, hasProgress)
        runOnIdle { loading = VideoLoadingState.Succeed(null) }
        waitForIdle()
        assertEquals(true, hasProgress)
    }
}
