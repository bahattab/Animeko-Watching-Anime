/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import me.him188.ani.app.data.models.preference.DubbingLanguage
import me.him188.ani.app.data.models.preference.DubbingVoice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class LiveDubbingPipelineTest {
    private val source = FakeDubbingAudioSource(durationMillis = 300_000)
    private val engine = FakeDubbingEngine()
    private val lines = mutableListOf<DubbedLine>()
    private var covered = 0L
    private var position = 0L

    private fun pipeline(translate: suspend (List<String>) -> List<String> = { texts -> texts.map { "ar:$it" } }) =
        LiveDubbingPipeline(engine, source, FakeDubbingTranslator(translate), DubbingLanguage.ARABIC, DubbingVoice.MALE)

    private suspend fun LiveDubbingPipeline.runFrom(startMillis: Long) =
        run(startMillis, source.durationMillis, { position }, { lines += it }, { covered = it })

    @Test
    fun `dubs every sentence at its original time`() = runTest {
        position = 295_000
        pipeline().runFrom(290_000)
        // 每 5 秒一句, 说 2 秒; 290 秒的那句已经播过去了
        assertEquals(listOf(295_000L), lines.map { it.startMillis })
        assertEquals("ar:sentence 295000", lines.single().text)
        assertEquals(Long.MAX_VALUE, covered)
    }

    @Test
    fun `stays ahead of playback without reading the whole episode`() = runTest {
        val job = launch { pipeline().runFrom(0) }
        testScheduler.advanceTimeBy(1.minutes)
        val readAtStart = source.readUntil
        assertTrue(readAtStart in 90_000..125_000, "$readAtStart")
        position = 60_000
        testScheduler.advanceTimeBy(1.minutes)
        assertTrue(source.readUntil in 150_000..185_000, "${source.readUntil}")
        job.cancel()
    }

    @Test
    fun `speech may use the silence after a sentence but not the next sentence`() = runTest {
        pipeline().run(0, source.durationMillis, { lines.size * 5000L }, { lines += it }, {})
        assertTrue(engine.maxDurations.all { it == 3_500L }, "${engine.maxDurations}")
    }

    @Test
    fun `joins the parts of a sentence that was cut by a short pause`() {
        fun line(start: Long, text: String) = RecognizedLine(start, start + 1000, text)
        assertEquals(
            listOf(RecognizedLine(0, 2500, "村のほうから煙が上がってる"), line(2600, "どうした"), line(3700, "俺は"), line(6000, "行く")),
            joinSentences(
                listOf(line(0, "村のほうから煙が"), line(1500, "上がってる"), line(2600, "どうした"), line(3700, "俺は"), line(6000, "行く")),
            ),
        )
    }

    @Test
    fun `retries when translation fails for a moment`() = runTest {
        var failures = 2
        position = 290_000
        pipeline { texts -> if (failures-- > 0) error("HTTP 429") else texts }.runFrom(290_000)
        assertEquals(2, lines.size)
    }

    @Test
    fun `reports that translation is unavailable`() = runTest {
        val exception = assertFailsWith<DubbingException> { pipeline { error("HTTP 429") }.runFrom(0) }
        assertEquals(DubbingFailure.TRANSLATION, exception.failure)
    }

    @Test
    fun `reports that the audio cannot be read`() = runTest {
        source.failure = IllegalStateException("no audio")
        val exception = assertFailsWith<DubbingException> { pipeline().runFrom(0) }
        assertEquals(DubbingFailure.MEDIA, exception.failure)
    }

    @Test
    fun `reports that the speech model failed`() = runTest {
        engine.failure = Error("out of memory")
        val exception = assertFailsWith<DubbingException> { pipeline().runFrom(0) }
        assertEquals(DubbingFailure.ENGINE, exception.failure)
    }
}

internal class FakeDubbingTranslator(private val translate: suspend (List<String>) -> List<String>) : DubbingTranslator {
    override val maxLines: Int get() = 20
    override suspend fun translate(lines: List<String>, availableMillis: Long): List<String> = translate(lines)
}

/** 声音是全零的, 只有长度有意义. */
internal class FakeDubbingAudioSource(val durationMillis: Long) : DubbingAudioSource {
    var readUntil = 0L
    var failure: Exception? = null
    var isClosed = false

    override suspend fun read(startMillis: Long, durationMillis: Long): FloatArray {
        failure?.let { throw it }
        val end = minOf(startMillis + durationMillis, this.durationMillis)
        readUntil = end
        return FloatArray(((end - startMillis).coerceAtLeast(0) * DUBBING_SAMPLE_RATE / 1000).toInt())
    }

    override fun close() {
        isClosed = true
    }
}

/** 假定媒体中每 5 秒开始一句对白, 每句 2 秒. */
internal class FakeDubbingEngine : DubbingEngine {
    val maxDurations = mutableListOf<Long>()
    var failure: Throwable? = null
    var isClosed = false

    override fun createSpeechDetector(startMillis: Long): SpeechDetector = object : SpeechDetector {
        private var position = startMillis
        private var next = (startMillis + 4999) / 5000 * 5000

        override suspend fun accept(samples: FloatArray): List<SpeechSegment> {
            position += samples.size * 1000L / DUBBING_SAMPLE_RATE
            return buildList {
                while (next + 2000 <= position) {
                    add(SpeechSegment(next, FloatArray(2 * DUBBING_SAMPLE_RATE)))
                    next += 5000
                }
            }
        }

        override suspend fun finish(): List<SpeechSegment> = emptyList()
    }

    override suspend fun recognize(segment: SpeechSegment): String {
        failure?.let { throw it }
        return "sentence ${segment.startMillis}"
    }

    override suspend fun synthesize(
        text: String,
        language: DubbingLanguage,
        voice: DubbingVoice,
        maxDurationMillis: Long,
    ): SynthesizedSpeech {
        maxDurations += maxDurationMillis
        return SynthesizedSpeech(ShortArray(44100), 44100)
    }

    override fun close() {
        isClosed = true
    }
}
