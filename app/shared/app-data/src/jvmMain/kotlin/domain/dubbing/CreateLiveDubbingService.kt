/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import ai.onnxruntime.OrtEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import me.him188.ani.app.data.models.preference.DubbingTranslation
import me.him188.ani.app.data.repository.user.SettingsRepository
import me.him188.ani.app.domain.foundation.HttpClientProvider
import me.him188.ani.app.domain.foundation.ScopedHttpClientUserAgent
import me.him188.ani.app.domain.foundation.get
import me.him188.ani.app.domain.media.hls.HlsPlaybackPreparer
import me.him188.ani.app.domain.translation.createTranslationBackend
import me.him188.ani.app.platform.MeteredNetworkDetector
import me.him188.ani.utils.io.SystemPath
import me.him188.ani.utils.io.resolve
import me.him188.ani.utils.io.toFile
import java.io.File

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
    supportsOnDeviceTranslation: Boolean,
    totalMemoryBytes: Long,
): LiveDubbingService {
    val client = httpClientProvider.get(ScopedHttpClientUserAgent.ANI)
    val models = DubbingModelManager(modelDirectory, client, backgroundScope)
    val settings = settingsRepository.videoScaffoldConfig.flow.map { it.liveDubbing }
    val onDeviceTranslation = if (!supportsOnDeviceTranslation) null else {
        val isRecommended = totalMemoryBytes >= RECOMMENDED_MEMORY_FOR_TRANSLATION
        val directory = modelDirectory.resolve("translation")
        val translationModels = DubbingModelManager(directory, client, backgroundScope, DubbingTranslationModel.files)
        OnDeviceTranslation(
            translationModels,
            DubbingModelAutoDownloader(
                translationModels,
                isWanted = settings.map {
                    it.enabled && (it.translation ?: DubbingTranslation.ON_DEVICE.takeIf { isRecommended }) == DubbingTranslation.ON_DEVICE
                }.distinctUntilChanged(),
                isMeteredNetwork = meteredNetworkDetector.isMeteredNetworkFlow,
                backgroundScope,
            ),
            isRecommended,
            loadGenerator = { LiteRtTextGenerator.load(directory.resolve(DubbingTranslationModel.MODEL).toFile()) },
        )
    }
    return LiveDubbingService(
        models = models,
        autoDownloader = DubbingModelAutoDownloader(
            models,
            isWanted = settings.map { it.enabled }.distinctUntilChanged(),
            isMeteredNetwork = meteredNetworkDetector.isMeteredNetworkFlow,
            backgroundScope,
        ),
        createEngine = { OnnxDubbingEngine.load(modelDirectory.toFile()) },
        createOutput = createOutput,
        volumeController = volumeController,
        translationBackend = settingsRepository.uiSettings.flow.map { createTranslationBackend(it.translation, client) },
        httpClient = client,
        onDeviceTranslation = onDeviceTranslation,
        addDiacritics = { text -> addDiacritics(modelDirectory.toFile(), text) },
        httpClientProvider = httpClientProvider,
        hlsPlaybackPreparer = hlsPlaybackPreparer,
    )
}

/** 模型没有下载时原样返回. */
private suspend fun addDiacritics(modelDirectory: File, text: String): String = withContext(Dispatchers.IO) {
    val model = modelDirectory.resolve(DubbingModels.ARABIC_DIACRITIZER)
    if (!model.exists()) return@withContext text
    ArabicDiacritizer.load(OrtEnvironment.getEnvironment(), model, dubbingThreadCount()).use { it.diacritize(text) }
}

/**
 * 翻译模型运行时约占 2.5 GB, 其中大部分是可以随时换出的文件映射. 标称 8 GB 的手机, 系统报告的内存略多于 7 GB.
 */
private const val RECOMMENDED_MEMORY_FOR_TRANSLATION = 7_000_000_000L
