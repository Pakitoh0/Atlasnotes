package com.atlasnotes.core.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {
    private fun calc(s: String) = Calculator.evaluate(s)?.value

    @Test
    fun `works out what the mockups show`() {
        assertEquals("46", calc("3,5 \\cdot 12 + 4 ="))
        assertEquals("18,41 €", calc("\\frac{180}{100} \\cdot 6{,}2 \\cdot 1{,}65 €"))
        assertEquals("20", calc("\\sqrt{144} + 2^{3}"))
    }

    @Test
    fun `keeps the order of operations`() {
        assertEquals("−4", calc("-2^2"))
        assertEquals("512", calc("2^3^2"))
        assertEquals("0,25", calc("2^{-2}"))
        assertEquals("2", calc("8 : 2 : 2"))
        assertEquals("14", calc("2(3+4)"))
        assertEquals("−1", calc("2-(5-2)"))
        assertEquals("12", calc("(1+2)(3+1)"))
        assertEquals("9", calc("\\left(\\frac{6}{2}\\right)^{2}"))
    }

    @Test
    fun `reads numbers as they are written here and elsewhere`() {
        assertEquals("0,3", calc("0.1+0,2"))
        assertEquals("1235,5", calc("1.234,5 + 1"))
        assertEquals("1000001", calc("1,000,000+1"))
        assertEquals("15", calc("1 2 + 3"))
        assertEquals("0.3", Calculator.evaluate("0,1+0,2", comma = false)?.value)
        assertEquals("1,2·10^15", calc("1200000 \\times 10^{9}"))
        assertEquals("0,3333333333", calc("1/3"))
    }

    @Test
    fun `knows roots, functions, percentages and factorials`() {
        assertEquals("3", calc("\\sqrt[3]{27}"))
        assertEquals("−2", calc("\\sqrt[3]{-8}"))
        assertEquals("0", calc("\\sin \\pi"))
        assertEquals("0,5", calc("\\sin 30^{\\circ}"))
        assertEquals("1", calc("\\sin^{2}(1)+\\cos^{2}(1)"))
        assertEquals("30", calc("\\sin^{-1}(0,5) \\cdot 180/\\pi"))
        assertEquals("3", calc("\\log_{2} 8"))
        assertEquals("2", calc("\\log 100"))
        assertEquals("1", calc("\\ln e"))
        assertEquals("120", calc("5!"))
        assertEquals("30", calc("15% \\cdot 200"))
        assertEquals("5", calc("|2-7|"))
        assertEquals("6,283185307", calc("2\\pi"))
    }

    @Test
    fun `an exponent is never run together with the digit after it`() {
        assertEquals("1024", calc("2^10"))
        assertNull(calc("2^{2}3"))
        assertEquals("8", calc("2^2 \\cdot 2"))
    }

    @Test
    fun `gives up on what has no answer`() {
        for (s in listOf("", "46", "x+1", "2x+6=0", "1/0", "\\frac{1}{0}", "\\sqrt{-4}", "2+", "(2+3", "3+4=7", "\\tan 90^{\\circ}", "\\ln 0", "200!", "a", "1.23.4+1", "2;3", "\\frac{1}", "\\sqrt", "^2")) {
            assertNull(s, calc(s))
        }
        assertNull(calc("(".repeat(5000) + "1+1" + ")".repeat(5000)))
    }

    @Test
    fun `shows what it understood`() {
        assertEquals("(180/100)·6,2", Calculator.evaluate("\\frac{180}{100} \\cdot 6{,}2")?.reading)
    }
}
