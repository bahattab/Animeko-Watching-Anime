/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.DubbingTranslation
import me.him188.ani.app.data.models.preference.LiveDubbingSettings
import me.him188.ani.app.domain.cast.CastMediaPublisher
import me.him188.ani.app.domain.cast.transcode.FFmpegKitCastFFmpeg
import me.him188.ani.app.domain.foundation.HttpClientProvider
import me.him188.ani.app.domain.media.hls.HlsPlaybackPreparer
import me.him188.ani.app.domain.translation.TranslationBackend
import me.him188.ani.utils.io.SystemPaths
import me.him188.ani.utils.io.createTempDirectory
import me.him188.ani.utils.ktor.ScopedHttpClient
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import me.him188.ani.utils.logging.warn
import org.openani.mediamp.MediampPlayer
import org.openani.mediamp.features.PlaybackSpeed
import org.openani.mediamp.source.MediaData
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

sealed interface LiveDubbingStatus {
    /** 没有在配音. */
    data object Idle : LiveDubbingStatus

    /** 正在加载模型, 或还没有生成播放位置附近的配音. */
    data object Preparing : LiveDubbingStatus

    /** @property isTooSlow 本机生成配音的速度赶不上播放. */
    data class Active(val isTooSlow: Boolean) : LiveDubbingStatus

    /** 配音中断, 稍后自动重试. */
    data class Failed(val failure: DubbingFailure) : LiveDubbingStatus
}

/**
 * 调节本机播放器播放原声的音量.
 */
fun interface OriginalVolumeController {
    /** 在播放器的主线程调用. */
    fun setVolume(player: MediampPlayer, volume: Float)
}

/**
 * 即时配音: 在播放时把日语对白换成阿拉伯语或英语的合成语音.
 *
 * 对白的识别和语音合成在本机进行, 识别出的文字按 [DubbingTranslation] 翻译.
 * 只在支持的平台上注册到 Koin, 其他平台取不到这个服务.
 *
 * @param createEngine 从模型目录加载模型. 耗时数秒.
 * @param createOutput 创建语音的播放设备.
 * @param translationBackend 翻译设置中选择的网络翻译服务.
 * @param httpClient 用于访问用户自己的 AI 服务.
 * @param onDeviceTranslation 本机翻译模型, 当前设备无法运行时为 `null`.
 * @param addDiacritics 为阿拉伯语加上标音, 供试译时显示. 配音时由 [DubbingEngine.synthesize] 处理.
 */
class LiveDubbingService internal constructor(
    val models: DubbingModelManager,
    val autoDownloader: DubbingModelAutoDownloader,
    private val createEngine: suspend () -> DubbingEngine,
    private val openSource: suspend (MediaData) -> DubbingAudioSource,
    private val createOutput: () -> DubbingAudioOutput,
    private val volumeController: OriginalVolumeController,
    private val translationBackend: Flow<TranslationBackend>,
    private val httpClient: ScopedHttpClient,
    val onDeviceTranslation: OnDeviceTranslation? = null,
    private val addDiacritics: suspend (String) -> String = { it },
) {
    constructor(
        models: DubbingModelManager,
        autoDownloader: DubbingModelAutoDownloader,
        createEngine: suspend () -> DubbingEngine,
        createOutput: () -> DubbingAudioOutput,
        volumeController: OriginalVolumeController,
        translationBackend: Flow<TranslationBackend>,
        httpClient: ScopedHttpClient,
        onDeviceTranslation: OnDeviceTranslation?,
        addDiacritics: suspend (String) -> String,
        httpClientProvider: HttpClientProvider,
        hlsPlaybackPreparer: HlsPlaybackPreparer,
    ) : this(
        models, autoDownloader, createEngine,
        FFmpegDubbingAudioSource.Factory(
            FFmpegKitCastFFmpeg(),
            CastMediaPublisher(httpClientProvider, hlsPlaybackPreparer),
            createDirectory = { SystemPaths.createTempDirectory("ani-dubbing") },
        )::open,
        createOutput, volumeController, translationBackend, httpClient, onDeviceTranslation, addDiacritics,
    )

    private val _status = MutableStateFlow<LiveDubbingStatus>(LiveDubbingStatus.Idle)
    val status: StateFlow<LiveDubbingStatus> = _status.asStateFlow()

    /** 模型占用大量内存, 同时只为一个播放器配音. */
    private val mutex = Mutex()

    /**
     * 为 [player] 正在播放的 [data] 配音, 直到调用的协程被取消. 失败时等待一会再从当前位置重试.
     */
    suspend fun dub(player: MediampPlayer, data: MediaData, settings: LiveDubbingSettings): Unit = mutex.withLock {
        try {
            while (true) {
                _status.value = LiveDubbingStatus.Preparing
                val failure = try {
                    dubOnce(player, data, settings)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: DubbingException) {
                    logger.warn(e) { "Live dubbing stopped" }
                    e.failure
                } catch (e: Exception) {
                    logger.warn(e) { "Live dubbing stopped" }
                    DubbingFailure.MEDIA
                }
                _status.value = LiveDubbingStatus.Failed(failure)
                delay(FAILURE_RETRY_DELAY)
            }
        } finally {
            _status.value = LiveDubbingStatus.Idle
        }
    }

    /**
     * 实际使用的翻译方式. 用户没有选择时, 性能足够的设备使用本机模型.
     */
    fun translationOf(settings: LiveDubbingSettings): DubbingTranslation = when (settings.translation) {
        DubbingTranslation.API -> DubbingTranslation.API
        DubbingTranslation.ONLINE -> DubbingTranslation.ONLINE
        DubbingTranslation.ON_DEVICE ->
            if (onDeviceTranslation != null) DubbingTranslation.ON_DEVICE else DubbingTranslation.ONLINE

        null ->
            if (onDeviceTranslation?.isRecommended == true) DubbingTranslation.ON_DEVICE else DubbingTranslation.ONLINE
    }

    /**
     * 用当前的翻译方式翻译一段固定的对白, 让用户比较各种方式的效果和速度.
     * 失败时抛出异常, 包括只能用网络翻译服务代替时.
     */
    suspend fun translateSample(settings: LiveDubbingSettings): TranslationSample {
        val (translation, elapsed) = measureTimedValue {
            createTranslator(settings).use { translator ->
                translator.translate(SAMPLE_LINES, availableMillis = Long.MAX_VALUE)
                    .also { check(!translator.usedFallback) { "The selected translation method did not answer" } }
            }
        }
        val text = translation.joinToString(" ")
        return TranslationSample(
            SAMPLE_LINES.joinToString("。", postfix = "。"),
            if (settings.language == DubbingLanguage.ARABIC) addDiacritics(text) else text,
            elapsed,
        )
    }

    /** 删除全部模型. */
    suspend fun deleteModels() {
        onDeviceTranslation?.models?.delete()
        models.delete()
    }

    private suspend fun createTranslator(settings: LiveDubbingSettings): DubbingTranslator {
        val online = translationBackend.first()
        return when (translationOf(settings)) {
            DubbingTranslation.ONLINE -> OnlineDubbingTranslator(online, settings.language)
            DubbingTranslation.API -> ApiDubbingTranslator(httpClient, settings.api, online, settings.language)
            DubbingTranslation.ON_DEVICE -> {
                val onDevice = checkNotNull(onDeviceTranslation)
                OnDeviceDubbingTranslator(
                    isReady = { onDevice.models.state.value == DubbingModelState.Ready },
                    onDevice.loadGenerator, online, settings.language,
                )
            }
        }
    }

    private suspend fun dubOnce(player: MediampPlayer, data: MediaData, settings: LiveDubbingSettings): Nothing {
        val engine = try {
            createEngine()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw DubbingException(DubbingFailure.ENGINE, "Failed to load speech models", e)
        }
        try {
            openSource(data).use { source ->
                createTranslator(settings).use { translator ->
                    val pipeline = LiveDubbingPipeline(engine, source, translator, settings.language, settings.voice)
                    createOutput().use { output -> play(player, pipeline, output, settings.originalVolume) }
                }
            }
        } finally {
            withContext(NonCancellable) { engine.close() }
        }
    }

    private suspend fun play(
        player: MediampPlayer,
        pipeline: LiveDubbingPipeline,
        output: DubbingAudioOutput,
        originalVolume: Float,
    ): Nothing = withContext(player.mainDispatcher) {
        val playback = DubbingPlayback(
            output,
            setDucked = { volumeController.setVolume(player, if (it) originalVolume else 1f) },
        )
        try {
            while (true) {
                _status.value = LiveDubbingStatus.Preparing
                playback.clear()
                playUntilSeekedAway(player, pipeline, playback)
            }
            @Suppress("UNREACHABLE_CODE") error("unreachable")
        } finally {
            playback.clear()
        }
    }

    /**
     * 从当前位置开始配音. 用户跳转到还没有生成配音的位置时返回.
     */
    private suspend fun playUntilSeekedAway(
        player: MediampPlayer,
        pipeline: LiveDubbingPipeline,
        playback: DubbingPlayback,
    ) = coroutineScope {
        val startMillis = player.currentPositionMillis.value
        var coveredUntil = startMillis
        logger.info { "Live dubbing from ${startMillis}ms" }
        val production = launch {
            // 回调在主线程执行, 与下面的循环没有并发; 耗时的工作由各实现切换到自己的线程
            pipeline.run(
                startMillis,
                player.mediaProperties.value?.durationMillis,
                position = { player.currentPositionMillis.value },
                onLine = playback::add,
                onCovered = { coveredUntil = it },
            )
        }
        var lastPosition = startMillis
        // 更早的配音已经丢弃
        var keptFrom = startMillis
        while (true) {
            val position = player.currentPositionMillis.value
            if (position < lastPosition - BACKWARD_JUMP_MILLIS || position > lastPosition + FORWARD_JUMP_MILLIS) {
                playback.onSeek(position)
                if (position !in keptFrom..coveredUntil) break
            }
            lastPosition = position
            keptFrom = maxOf(keptFrom, position - DubbingPlayback.KEEP_MILLIS)
            playback.update(
                position,
                isPlaying = player.state.value.isPlaying,
                speed = player.features[PlaybackSpeed]?.value ?: 1f,
            )
            _status.value = if (position > coveredUntil || coveredUntil == startMillis) {
                LiveDubbingStatus.Preparing
            } else {
                LiveDubbingStatus.Active(isTooSlow = playback.consecutiveMissedLines >= TOO_SLOW_LINES)
            }
            delay(TICK)
        }
        production.cancel()
    }

    private companion object {
        private val logger = logger<LiveDubbingService>()
        val SAMPLE_LINES = listOf("俺だって悔しかったんだよ", "だから次は絶対に一人で行くな")
        val TICK = 50.milliseconds
        val FAILURE_RETRY_DELAY = 30.seconds
        const val BACKWARD_JUMP_MILLIS = 500L
        const val FORWARD_JUMP_MILLIS = 3_000L
        const val TOO_SLOW_LINES = 3
    }
}

/**
 * 本机的翻译模型.
 *
 * @property isRecommended 设备的性能足以默认使用它.
 */
class OnDeviceTranslation internal constructor(
    val models: DubbingModelManager,
    val autoDownloader: DubbingModelAutoDownloader,
    val isRecommended: Boolean,
    internal val loadGenerator: suspend () -> TextGenerator,
)

class TranslationSample(val original: String, val translation: String, val elapsed: Duration)
