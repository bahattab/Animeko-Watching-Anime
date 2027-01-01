/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlinx.coroutines.runBlocking
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.DubbingVoice
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTimedValue

/**
 * 用真正的模型运行整条流程. 模型有数百 MB, 不随仓库提供, 所以只在环境变量 `ANI_DUBBING_MODELS` 指向
 * [DubbingModelManager.directory] 那样的目录时运行. `ANI_DUBBING_SAMPLE` 是一段 16 kHz 单声道 WAV 格式的日语.
 */
class OnnxDubbingEngineTest {
    private val models = System.getenv("ANI_DUBBING_MODELS")?.let(::File)
    private val sample = System.getenv("ANI_DUBBING_SAMPLE")?.let(::File)

    @Test
    fun `recognizes japanese and speaks the translation`() = runBlocking {
        assumeTrue(models != null && sample != null)
        val bytes = sample!!.readBytes()
        val shorts = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = FloatArray(shorts.remaining()) { shorts.get() / 32768f }

        OnnxDubbingEngine.load(models!!).use { engine ->
            val detector = engine.createSpeechDetector(startMillis = 60_000)
            // 分成长度不一的小段送入, 句子会跨越边界
            val segments = samples.asList().chunked(37_777).flatMap { detector.accept(it.toFloatArray()) } +
                    detector.finish()
            assertTrue(segments.size >= 3, "${segments.size}")
            for (segment in segments) {
                val (text, elapsed) = measureTimedValue { engine.recognize(segment) }
                println("${segment.startMillis}..${segment.endMillis} [$elapsed] $text")
                assertTrue(segment.startMillis >= 60_000)
                assertTrue(text.any { it in '\u3041'..'\u9fff' }, text)
            }
            for ((language, text) in listOf(
                DubbingLanguage.ARABIC to "كنت أريد أن أُسمِع جدي قصة ذلك الرجل في أسرع وقت.",
                DubbingLanguage.ENGLISH to "I wanted to tell Grandpa that man's story as soon as I could.",
            )) {
                for (voice in DubbingVoice.entries) {
                    val (natural, elapsed) = measureTimedValue { engine.synthesize(text, language, voice, 60_000) }
                    val fast = engine.synthesize(text, language, voice, 2_000)
                    println("$language $voice ${natural.durationMillis}ms in $elapsed, fast ${fast.durationMillis}ms")
                    assertTrue(natural.durationMillis in 2_000..8_000)
                    assertTrue(fast.durationMillis < natural.durationMillis)
                    assertTrue(natural.samples.maxOf { abs(it.toInt()) } > 3_000)
                    System.getenv("ANI_DUBBING_OUTPUT")?.let { directory ->
                        File(directory, "$language-$voice.wav").writeBytes(wav(natural.samples, natural.sampleRate))
                    }
                }
            }
        }
        println("RSS " + File("/proc/self/status").takeIf { it.exists() }?.readLines()?.filter { it.startsWith("VmHWM") })
    }

    @Test
    fun `fbank of a tone peaks at its frequency`() {
        val fbank = KaldiFbank()
        val features = fbank.compute(FloatArray(16000) { sin(2 * PI * 1000 * it / 16000).toFloat() })
        assertEquals(100 * KaldiFbank.BINS, features.size)
        val frame = features.copyOfRange(50 * KaldiFbank.BINS, 51 * KaldiFbank.BINS)
        // 1000 Hz 是 1000 mel; 各频带的中心从 66 mel 起每隔 34 mel 一个, 最近的是第 27 个
        assertEquals(27, frame.indices.maxBy { frame[it] })
    }

    @Test
    fun `text is prepared the way the speech model expects`() {
        assertEquals("مرحبا، كيف حالك؟", SupertonicSynthesizer.normalize(" مرحبا ، كيف  حالك ؟ "))
        assertEquals("\"Hi\" it's - me.", SupertonicSynthesizer.normalize("“Hi” it’s — me♥"))
    }
}

internal fun wav(samples: ShortArray, sampleRate: Int): ByteArray {
    val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { asShortBuffer().put(samples) }
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVEfmt ".toByteArray()).putInt(16)
        putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        put("data".toByteArray()).putInt(samples.size * 2)
    }
    return header.array() + data.array()
}
