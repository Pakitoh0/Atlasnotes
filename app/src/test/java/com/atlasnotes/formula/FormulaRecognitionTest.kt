package com.atlasnotes.formula

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormulaRecognitionTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()

    /** A [w] × [h] white picture with a black [bw] × [bh] block at ([x], [y]). */
    private fun picture(w: Int, h: Int, x: Int, y: Int, bw: Int, bh: Int) =
        IntArray(w * h) { i -> if (i % w in x until x + bw && i / w in y until y + bh) black else white }

    @Test
    fun inkIsTrimmedScaledAndPaddedWithZeros() {
        // 40 × 10 of ink amid paper: the long side fills 448, the short one 112, the rest is padding.
        val t = FormulaInput.tensor(picture(300, 200, 50, 70, 40, 10), 300, 200)
        assertEquals(448 * 448, t.size)
        val ink = (0.0f - 0.9545467f) / 0.15394445f
        assertEquals(ink, t[0], 1e-4f)                  // the trimmed ink starts at the corner
        assertEquals(ink, t[111 * 448 + 447], 1e-4f)    // and reaches the far side
        assertEquals(0f, t[112 * 448], 0f)              // below it, padding
    }

    @Test
    fun shortSideTakes447WhenTheLongOneFits() {
        val t = FormulaInput.tensor(picture(100, 100, 10, 10, 20, 20), 100, 100)
        val ink = (0.0f - 0.9545467f) / 0.15394445f
        assertEquals(ink, t[446 * 448 + 446], 1e-4f)
        assertEquals(0f, t[447 * 448 + 447], 0f)
    }

    @Test
    fun blankPictureStillGivesAFullTensor() {
        val t = FormulaInput.tensor(IntArray(50 * 20) { white }, 50, 20)
        assertTrue(t.all { it.isFinite() })
    }

    private val tokens = LatexTokens.fromJson(
        """{"added_tokens":[{"id":0,"content":"<s>","special":true},{"id":2,"content":"</s>","special":true}],
           "model":{"vocab":{"<s>":0,"<pad>":1,"</s>":2,"\\[":3,"\\]":4,"\\":5,"frac":6,"{":7,"1":8,"}":9,"Ġx":10,"Ã©":11}}}""",
    )

    @Test
    fun decodesByteLevelTokensAndDropsSpecials() {
        assertEquals("\\frac{1} x", tokens.decode(listOf(0, 5, 6, 7, 8, 9, 10, 2)))
        assertEquals("é", tokens.decode(listOf(11)))
    }

    @Test
    fun displayBracketsAreRemoved() {
        assertEquals("x", tokens.decode(listOf(0, 3, 10, 4, 2)))
        assertEquals("a+b", LatexTokens.unwrap("$$ a+b $$"))
        assertEquals("\\[x", LatexTokens.unwrap("\\[x"))
    }
}
