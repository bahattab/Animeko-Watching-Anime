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
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.DubbingVoice
import me.him188.ani.utils.logging.info
import me.him188.ani.utils.logging.logger
import java.io.File
import java.util.concurrent.Executors
import kotlin.time.Duration
import kotlin.time.measureTimedValue

/**
 * 用 ONNX Runtime 运行 [DubbingModels] 中的模型.
 */
class OnnxDubbingEngine private constructor(
    private val environment: OrtEnvironment,
    private val sessions: Sessions,
    private val directory: File,
    private val dispatcher: ExecutorCoroutineDispatcher,
) : DubbingEngine {
    private class Sessions(
        val vad: OrtSession,
        val recognizer: JapaneseSpeechRecognizer,
        val diacritizer: ArabicDiacritizer,
        val synthesizer: SupertonicSynthesizer,
    )

    private val styles = mutableMapOf<DubbingVoice, SupertonicSynthesizer.Style>()

    /** 最近的合成耗时与语音时长之比, 平滑后的值. 大于 1 表示赶不上播放. */
    private var realTimeFactor = 0.0

    override fun createSpeechDetector(startMillis: Long): SpeechDetector =
        SileroSpeechDetector(environment, sessions.vad, startMillis, dispatcher)

    override suspend fun recognize(segment: SpeechSegment): String = withContext(dispatcher) {
        sessions.recognizer.recognize(segment.samples)
    }

    override suspend fun synthesize(
        text: String,
        language: DubbingLanguage,
        voice: DubbingVoice,
        maxDurationMillis: Long,
    ): SynthesizedSpeech = withContext(dispatcher) {
        val style = styles.getOrPut(voice) {
            SupertonicSynthesizer.Style.load(directory.resolve(DubbingModels.voiceFileName(voice)))
        }
        val (speech, elapsed) = measureTimedValue {
            sessions.synthesizer.synthesize(
                when (language) {
                    DubbingLanguage.ARABIC -> ArabicDiacritizer.applyPauses(sessions.diacritizer.diacritize(text))
                    DubbingLanguage.ENGLISH -> text
                },
                language.code, style,
                steps = if (realTimeFactor > SLOW_REAL_TIME_FACTOR) FAST_STEPS else QUALITY_STEPS,
            ) { seconds ->
                (seconds * 1000 / maxDurationMillis.coerceAtLeast(1)).coerceIn(NORMAL_SPEED, MAX_SPEED)
            }
        }
        updateRealTimeFactor(elapsed, speech)
        speech
    }

    private fun updateRealTimeFactor(elapsed: Duration, speech: SynthesizedSpeech) {
        if (speech.durationMillis <= 0) return
        val factor = elapsed.inWholeMilliseconds.toDouble() / speech.durationMillis
        realTimeFactor = if (realTimeFactor == 0.0) factor else realTimeFactor * 0.7 + factor * 0.3
    }

    /** 等待正在运行的模型结束后释放. */
    override fun close() {
        dispatcher.executor.execute {
            sessions.vad.close()
            sessions.recognizer.close()
            sessions.diacritizer.close()
            sessions.synthesizer.close()
            logger.info { "Released speech models, real time factor $realTimeFactor" }
            dispatcher.close()
        }
    }

    companion object {
        private val logger = logger<OnnxDubbingEngine>()
        private const val QUALITY_STEPS = 8
        private const val FAST_STEPS = 4
        private const val SLOW_REAL_TIME_FACTOR = 0.6

        /** 模型推荐的正常语速. */
        private const val NORMAL_SPEED = 1.05f
        private const val MAX_SPEED = 1.5f

        /**
         * @param directory [DubbingModelManager.directory], 其中的文件必须已经下载完.
         */
        suspend fun load(directory: File): OnnxDubbingEngine {
            val dispatcher = Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "live-dubbing").apply { isDaemon = true }
            }.asCoroutineDispatcher()
            val opened = mutableListOf<AutoCloseable>()
            try {
                return withContext(dispatcher) {
                    val (engine, elapsed) = measureTimedValue {
                        val environment = OrtEnvironment.getEnvironment()
                        fun open(name: String, threads: Int = dubbingThreadCount()) = OrtSession.SessionOptions().use {
                            it.setIntraOpNumThreads(threads)
                            // 内存池会一直保留推理时的峰值用量, 关闭后少占约 300 MB, 速度几乎不变
                            it.setCPUArenaAllocator(false)
                            environment.createSession(directory.resolve(name).path, it).also(opened::add)
                        }

                        val sessions = Sessions(
                            vad = open(DubbingModels.VAD, threads = 1),
                            recognizer = JapaneseSpeechRecognizer(
                                environment,
                                encoder = open(DubbingModels.ASR_ENCODER),
                                decoder = open(DubbingModels.ASR_DECODER, threads = 1),
                                joiner = open(DubbingModels.ASR_JOINER, threads = 1),
                                tokensFile = directory.resolve(DubbingModels.ASR_TOKENS),
                            ),
                            diacritizer = ArabicDiacritizer.load(
                                environment, directory.resolve(DubbingModels.ARABIC_DIACRITIZER), dubbingThreadCount(),
                            ).also(opened::add),
                            synthesizer = SupertonicSynthesizer(
                                environment,
                                durationPredictor = open(DubbingModels.TTS_DURATION_PREDICTOR),
                                textEncoder = open(DubbingModels.TTS_TEXT_ENCODER),
                                vectorEstimator = open(DubbingModels.TTS_VECTOR_ESTIMATOR),
                                vocoder = open(DubbingModels.TTS_VOCODER),
                                indexerFile = directory.resolve(DubbingModels.TTS_INDEXER),
                            ),
                        )
                        OnnxDubbingEngine(environment, sessions, directory, dispatcher)
                    }
                    logger.info { "Loaded speech models in $elapsed" }
                    engine
                }
            } catch (e: Throwable) {
                opened.forEach { it.close() }
                dispatcher.close()
                throw e
            }
        }
    }
}

/** 留出一半的核心给视频解码和界面. */
internal fun dubbingThreadCount(): Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
