/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TimeStretchTest {
    private val tone = ShortArray(44100) { (10_000 * sin(2 * PI * 220 * it / 44100)).toInt().toShort() }

    private fun ShortArray.frequency() = (1 until size).count { this[it - 1] < 0 && this[it] >= 0 } * 44100.0 / size

    @Test
    fun `changes the duration and keeps the pitch and the loudness`() {
        for (speed in listOf(0.5f, 1.25f, 2f, 3f)) {
            val result = stretchSpeech(tone, 44100, speed)
            assertEquals(44100 / speed, result.size.toFloat(), 1f)
            val middle = result.copyOfRange(result.size / 10, result.size * 8 / 10)
            assertEquals(220.0, middle.frequency(), 8.0, "speed $speed")
            val peak = middle.maxOf { abs(it.toInt()) }
            assertTrue(peak in 9_000..11_000, "speed $speed peak $peak")
        }
    }

    @Test
    fun `leaves speech at normal speed unchanged`() {
        assertSame(tone, stretchSpeech(tone, 44100, 1f))
    }
}
