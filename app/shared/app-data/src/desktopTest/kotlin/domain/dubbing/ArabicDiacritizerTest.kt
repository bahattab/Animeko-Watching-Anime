/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import java.text.Normalizer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class ArabicDiacritizerTest {
    @Test
    fun `input has only letters and single spaces`() {
        val input = ArabicDiacritizer.MarkedText.parse("«أنا»، OK 3 هُـنا!").modelInput()
        // أ ن ا 空格 ه ن ا
        assertContentEquals(longArrayOf(9, 27, 10, 3, 22, 27, 10), input.letters)
        assertEquals(listOf(1, 2, 3, 12, 13, 14), input.positions.filterIndexed { index, _ -> index != 3 })
    }

    @Test
    fun `adds missing marks and keeps the existing ones`() {
        val text = ArabicDiacritizer.MarkedText.parse("حسنًا، مدّ!")
        val predictions = mapOf(0 to "َ", 1 to "َ", 2 to "ُ", 3 to "", 6 to "َ", 7 to "\u0651\u064E")
        assertEquals(normalized("حسنًا، مدّ!".replace("ح", "ح\u064E").replace("س", "س\u064E").replace("م", "م\u064E").replace("دّ", "د\u0651\u064E")), normalized(text.withMarks(predictions)))
    }

    @Test
    fun `words before a stop are read in their pausal form`() {
        val spoken = mapOf(
            "جَاءَ طَالِبٌ مُجْتَهِدٌ." to "جَاءَ طَالِبٌ مُجْتَهِدْ.",
            "قَرَأْتُ كِتَابًا، ثُمَّ قَرَأْتُ قِصَّةً." to "قَرَأْتُ كِتَابًا، ثُمَّ قَرَأْتُ قِصَّة.",
            "قَرَأْتُ كِتَابًا" to "قَرَأْتُ كِتَابا",
            "الْمَرْحَلَةَ الْأُولَى." to "الْمَرْحَلَةَ الْأُولَى.",
            "إِلَى أَيْنَ؟ لَا أُحِبُّ!" to "إِلَى أَيْنْ؟ لَا أُحِبّ!",
            "رَأَيْتُ سَمَاءً." to "رَأَيْتُ سَمَاءً.",
        )
        for ((text, expected) in spoken) {
            assertEquals(normalized(expected), normalized(ArabicDiacritizer.applyPauses(normalized(text))))
        }
    }

    /** 叠音符与元音的顺序不影响含义. */
    private fun normalized(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC)
        .replace("\u064E\u0651", "\u0651\u064E")
}
