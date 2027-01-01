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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.foundation.HttpClientProvider
import me.him188.ani.app.domain.foundation.ScopedHttpClientUserAgent
import me.him188.ani.app.domain.foundation.get
import me.him188.ani.app.domain.media.hls.HlsPlaybackPreparer
import me.him188.ani.app.domain.translation.createTranslationBackend
import me.him188.ani.app.platform.MeteredNetworkDetector
import me.him188.ani.utils.io.SystemPath
import me.him188.ani.utils.io.toFile

/**
 * 创建用 ONNX Runtime 运行模型的 [LiveDubbingService].
 *
 * @param modelDirectory 专用于模型文件的目录.
 */
fun createLiveDubbingService(
    modelDirectory: SystemPath,
    createOutput: () -> DubbingAudioOutput,
    volumeController: OriginalVolumeController,
    settingsRepository: SettingsRepository,
    httpClientProvider: HttpClientProvider,
    hlsPlaybackPreparer: HlsPlaybackPreparer,
    meteredNetworkDetector: MeteredNetworkDetector,
    backgroundScope: CoroutineScope,
): LiveDubbingService {
    val client = httpClientProvider.get(ScopedHttpClientUserAgent.ANI)
    val models = DubbingModelManager(modelDirectory, client, backgroundScope)
    return LiveDubbingService(
        models = models,
        autoDownloader = DubbingModelAutoDownloader(
            models,
            isWanted = settingsRepository.videoScaffoldConfig.flow.map { it.liveDubbing.enabled }.distinctUntilChanged(),
            isMeteredNetwork = meteredNetworkDetector.isMeteredNetworkFlow,
            backgroundScope,
        ),
        createEngine = { OnnxDubbingEngine.load(modelDirectory.toFile()) },
        createOutput = createOutput,
        volumeController = volumeController,
        translationBackend = settingsRepository.uiSettings.flow.map { createTranslationBackend(it.translation, client) },
        httpClientProvider = httpClientProvider,
        hlsPlaybackPreparer = hlsPlaybackPreparer,
    )
}
