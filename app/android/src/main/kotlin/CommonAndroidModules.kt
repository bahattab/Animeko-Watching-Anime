/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.android

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.dubbing.AudioTrackDubbingOutput
import me.him188.ani.app.domain.dubbing.DubbingModelManager
import me.him188.ani.app.domain.dubbing.LiveDubbingService
import me.him188.ani.app.domain.dubbing.OnnxDubbingEngine
import me.him188.ani.app.domain.foundation.HttpClientProvider
import me.him188.ani.app.domain.foundation.ScopedHttpClientUserAgent
import me.him188.ani.app.domain.foundation.get
import me.him188.ani.app.domain.media.hls.HlsPlaybackPreparer
import me.him188.ani.app.domain.media.hls.PlatformHlsPlaybackPreparer
import me.him188.ani.app.domain.translation.createTranslationBackend
import me.him188.ani.app.platform.AndroidPermissionManager
import me.him188.ani.app.platform.PermissionManager
import me.him188.ani.app.videoplayer.media.LibassExoPlayerMediampPlayerFactory
import me.him188.ani.app.videoplayer.media.setExoPlayerVolume
import me.him188.ani.utils.io.inSystem
import me.him188.ani.utils.io.toKtPath
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import org.openani.mediamp.MediampPlayerFactory
import org.openani.mediamp.MediampPlayerFactoryLoader
import org.openani.mediamp.compose.MediampPlayerSurfaceProviderLoader
import org.openani.mediamp.exoplayer.compose.ExoPlayerMediampPlayerSurfaceProvider

/**
 * `default` (手机) 与 `tv` 两个 flavor 共用的 Android 平台绑定.
 *
 * 本文件位于交集源集 `src/main` —— 按 variant 各编译一次, 引用任一 flavor 专属符号会打挂另一个
 * variant 的编译, 交集纯净性由编译器守护.
 *
 * flavor 专属绑定 (torrent/缓存链路、BrowserNavigator、Captcha、UpdateInstaller、MediaResolver、
 * AppTerminator 等) 分别位于 `src/default` 的 [getAndroidModules] 与 `src/tv` 的 TvAndroidModules.
 */
@Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
fun getCommonAndroidModules(coroutineScope: CoroutineScope) = module {
    single<PermissionManager> {
        AndroidPermissionManager()
    }
    single<HlsPlaybackPreparer> { PlatformHlsPlaybackPreparer(get()) }

    single<MediampPlayerFactory<*>> {
        val videoScaffoldConfig = get<SettingsRepository>().videoScaffoldConfig
        MediampPlayerFactoryLoader.register(
            LibassExoPlayerMediampPlayerFactory {
                // 音频处理链在 ExoPlayer 构造时确定, 无法在已创建的播放器上切换.
                // 工厂接口是同步的, 因此每次创建播放器时在此读取 DataStore 中的当前值.
                runBlocking { videoScaffoldConfig.flow.first().enableHighQualityAudioTimeStretch }
            },
        )
        MediampPlayerSurfaceProviderLoader.register(ExoPlayerMediampPlayerSurfaceProvider())
        MediampPlayerFactoryLoader.first()
    }
    single<LiveDubbingService> {
        val httpClientProvider = get<HttpClientProvider>()
        val client = httpClientProvider.get(ScopedHttpClientUserAgent.ANI)
        val modelDirectory = androidContext().filesDir.resolve("dubbing-models")
        LiveDubbingService(
            models = DubbingModelManager(modelDirectory.toKtPath().inSystem, client, coroutineScope),
            createEngine = { OnnxDubbingEngine.load(modelDirectory) },
            createOutput = { AudioTrackDubbingOutput() },
            volumeController = { player, volume -> player.setExoPlayerVolume(volume) },
            translationBackend = get<SettingsRepository>().uiSettings.flow.map {
                createTranslationBackend(it.translation, client)
            },
            httpClientProvider = httpClientProvider,
            hlsPlaybackPreparer = get(),
        )
    }
}
