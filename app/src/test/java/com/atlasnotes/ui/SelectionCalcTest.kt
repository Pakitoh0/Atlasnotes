package com.atlasnotes.ui

import com.atlasnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionCalcTest {
    @Test fun answersAreSetAsMaths() {
        assertEquals("-3{,}5", SelectionCalc.latexOf("−3,5"))
        assertEquals("1{,}2 \\cdot 10^{15}", SelectionCalc.latexOf("1,2·10^15"))
        assertEquals("18{,}41\\text{€}", SelectionCalc.latexOf("18,41 €").replace(" ", ""))
        assertEquals("5\\$", SelectionCalc.latexOf("5 $").replace(" ", ""))
    }

    @Test fun theAnswerGoesBesideTheInkOrUnderItAtTheEdge() {
        val page = Rect(0.0, 0.0, 600.0, 800.0)
        val beside = SelectionCalc.answerRect(Rect(100.0, 100.0, 200.0, 90.0), 30.0, page, 2.0)
        assertTrue(beside.left >= 300.0 && beside.h == 30.0 && beside.centerY == 145.0)
        val under = SelectionCalc.answerRect(Rect(100.0, 100.0, 490.0, 90.0), 30.0, page, 2.0)
        assertTrue(under.top >= 190.0 && under.right <= 600.0)
        val above = SelectionCalc.answerRect(Rect(100.0, 700.0, 490.0, 95.0), 30.0, page, 2.0)
        assertTrue(above.bottom <= 700.0)
    }
}
