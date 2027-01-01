/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import java.io.ByteArrayOutputStream
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Semaphore
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.SourceDataLine
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JavaSoundDubbingOutputTest {
    private val calls = CopyOnWriteArrayList<String>()
    private val written = ByteArrayOutputStream()

    /** 设备每收下一块声音需要一个许可. */
    private val capacity = Semaphore(0)

    private val line = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(SourceDataLine::class.java),
    ) { _, method, args ->
        if (method.name == "write") {
            capacity.acquire()
            synchronized(written) { written.write(args[0] as ByteArray, args[1] as Int, args[2] as Int) }
            args[2]
        } else {
            calls += method.name
            null
        }
    } as SourceDataLine
    private val output = JavaSoundDubbingOutput { line }

    private val speech = SynthesizedSpeech(ShortArray(4410) { (it - 2000).toShort() }, 44100)

    @AfterTest
    fun close() {
        capacity.release(1000)
        output.close()
    }

    private fun writtenSize() = synchronized(written) { written.size() }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out. $calls, ${writtenSize()} bytes" }
            Thread.sleep(2)
        }
    }

    @Test
    fun `writes the whole speech to both channels`() {
        output.play(speech, 1f)
        assertFalse(output.isFinished)
        capacity.release(1000)
        waitUntil { output.isFinished }
        val bytes = written.toByteArray()
        assertEquals(speech.samples.size * 4, bytes.size)
        for (index in listOf(0, 1999, 2001, 4409)) {
            for (channel in 0..1) {
                val offset = index * 4 + channel * 2
                val value = (bytes[offset].toInt() and 0xff) or (bytes[offset + 1].toInt() shl 8)
                assertEquals(speech.samples[index], value.toShort())
            }
        }
        assertEquals(listOf("start", "drain", "close"), calls)
    }

    @Test
    fun `stops the device while paused and continues afterwards`() {
        output.play(speech, 1f)
        capacity.release(1)
        waitUntil { writtenSize() > 0 }
        output.pause()
        capacity.release(1000)
        waitUntil { "stop" in calls }
        val paused = writtenSize()
        Thread.sleep(50)
        assertEquals(paused, writtenSize())
        assertFalse(output.isFinished)
        output.resume()
        waitUntil { output.isFinished }
        assertEquals(speech.samples.size * 4, writtenSize())
    }

    @Test
    fun `stopping discards the rest of the speech`() {
        output.play(speech, 1f)
        capacity.release(1)
        waitUntil { writtenSize() > 0 }
        output.stop()
        assertTrue(output.isFinished)
        capacity.release(1000)
        waitUntil { "close" in calls }
        assertTrue("flush" in calls)
        assertTrue(writtenSize() < speech.samples.size * 4)
    }

    @Test
    fun `reports that the device cannot be opened`() {
        JavaSoundDubbingOutput { throw LineUnavailableException() }.use { output ->
            output.play(speech, 1f)
            val failure = assertFailsWith<DubbingException> { waitUntil { output.isFinished } }
            assertEquals(DubbingFailure.OUTPUT, failure.failure)
        }
    }
}
