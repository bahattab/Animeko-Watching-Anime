/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.player.extension

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.dubbing.DubbingModelState
import me.him188.ani.app.domain.dubbing.LiveDubbingService
import me.him188.ani.app.domain.episode.EpisodeSession
import me.him188.ani.app.videoplayer.RoutedMediampPlayer
import org.koin.core.Koin
import org.openani.mediamp.MediampPlayer
import org.openani.mediamp.isMediaLoaded
import org.openani.mediamp.source.MediaData

/**
 * 用户打开即时配音时, 为本机正在播放的媒体配音. 投屏时不配音, 声音在电视上播放.
 */
class LiveDubbingExtension(
    private val context: PlayerExtensionContext,
    private val service: LiveDubbingService?,
    private val settings: Flow<LiveDubbingSettings>,
) : PlayerExtension("LiveDubbing") {
    override fun onStart(episodeSession: EpisodeSession, backgroundTaskScope: ExtensionBackgroundTaskScope) {
        if (service == null) return
        val player = context.player
        backgroundTaskScope.launch("LiveDubbing") {
            combine(
                settings,
                service.models.state.map { it == DubbingModelState.Ready }.distinctUntilChanged(),
                playingLocally(player),
            ) { settings, isReady, data ->
                if (settings.enabled && isReady && data != null) Task(settings, data) else null
            }.distinctUntilChanged().collectLatest { task ->
                if (task != null) service.dub(player, task.data, task.settings)
            }
        }
    }

    /** 本机播放器已经打开的媒体. */
    private fun playingLocally(player: MediampPlayer): Flow<MediaData?> = combine(
        player.mediaData,
        player.state.map { it.isMediaLoaded }.distinctUntilChanged(),
        (player as? RoutedMediampPlayer)?.remote ?: flowOf(null),
    ) { data, isLoaded, remote -> data.takeIf { isLoaded && remote == null } }

    private data class Task(val settings: LiveDubbingSettings, val data: MediaData)

    companion object : EpisodePlayerExtensionFactory<LiveDubbingExtension> {
        override fun create(context: PlayerExtensionContext, koin: Koin): LiveDubbingExtension {
            return LiveDubbingExtension(
                context,
                koin.getOrNull(),
                koin.get<SettingsRepository>().videoScaffoldConfig.flow.map { it.liveDubbing }.distinctUntilChanged(),
            )
        }
    }
}
