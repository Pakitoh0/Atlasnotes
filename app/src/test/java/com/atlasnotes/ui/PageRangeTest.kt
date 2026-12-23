package com.atlasnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRangeTest {
    @Test fun aRangeIsCountedFromOneAndTakesBothEnds() {
        assertEquals(1..4, pageRangeOf("2", "5", 10))
        assertEquals(0..9, pageRangeOf("1", " 10 ", 10))
        assertEquals(2..2, pageRangeOf("3", "3", 3))
    }

    @Test fun whatIsNoRangeOfTheDocumentIsRefused() {
        for ((from, to) in listOf("0" to "3", "5" to "2", "1" to "11", "" to "3", "2" to "", "a" to "3", "-1" to "2", "1" to "99999999999")) {
            assertNull("$from..$to", pageRangeOf(from, to, 10))
        }
    }

    @Test fun everyPageUntilARangeIsAskedFor() {
        val choice = PageChoice(6)
        assertNull(choice.pages)
        assertTrue(choice.valid)

        choice.ranged = true
        assertEquals(0..5, choice.pages)

        choice.from = "9"
        assertNull(choice.pages)
        assertFalse(choice.valid)
    }
}
