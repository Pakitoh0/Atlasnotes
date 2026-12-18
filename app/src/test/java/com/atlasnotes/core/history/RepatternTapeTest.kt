package com.atlasnotes.core.history

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.model.TapeItem
import com.atlasnotes.core.model.TapeMode
import com.atlasnotes.core.model.TapePattern
import com.atlasnotes.core.model.TapeShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AN3-04: the contract of printing a pattern on tape. One step for the whole selection, undone and
 * redone as a block, with tapes that already wear the pattern left out of it.
 */
class RepatternTapeTest {
    private val sky = Rgba(90, 160, 240, 255)

    private fun tape(pattern: TapePattern = TapePattern.SOLID) =
        TapeItem(TapeShape(TapeMode.STRAIGHT, listOf(Pt(0.0, 0.0), Pt(100.0, 0.0)), 20.0), sky, pattern)

    private fun patterns(tapes: List<TapeItem>) = tapes.map { it.pattern }

    private fun apply(tapes: List<TapeItem>, pattern: TapePattern): RepatternTape {
        val command = RepatternTape(RepatternTape.of(tapes, pattern))
        command.redo()
        return command
    }

    @Test fun undoPutsEveryTapeBackAndRedoPrintsThemAgain() {
        val tapes = listOf(tape(), tape(TapePattern.DOTS), tape(TapePattern.GRID))
        val before = patterns(tapes)
        val history = History()
        history.push(apply(tapes, TapePattern.STRIPES))
        val after = patterns(tapes)
        assertEquals(List(3) { TapePattern.STRIPES }, after)
        repeat(3) {
            history.undo()
            assertEquals(before, patterns(tapes))
            history.redo()
            assertEquals(after, patterns(tapes))
        }
    }

    @Test fun tapesAlreadyPrintedWithThePatternStayOutOfTheStep() {
        val already = tape(TapePattern.DOTS)
        val other = tape()
        val entries = RepatternTape.of(listOf(already, other), TapePattern.DOTS)
        assertEquals(1, entries.size)
        assertTrue(entries.single().tape === other)
        assertEquals(TapePattern.SOLID, entries.single().before)
    }

    @Test fun nothingToChangeMakesAnEmptyStepThatTouchesNothing() {
        val tapes = listOf(tape(TapePattern.GRID), tape(TapePattern.GRID))
        val command = apply(tapes, TapePattern.GRID)
        command.undo()
        assertEquals(List(2) { TapePattern.GRID }, patterns(tapes))
        assertTrue(command.touched { null }.isNullOrEmpty())
    }

    @Test fun anEditAfterAnUndoDropsTheRedo() {
        val tapes = listOf(tape())
        val history = History()
        history.push(apply(tapes, TapePattern.STRIPES))
        history.undo()
        history.push(apply(tapes, TapePattern.DOTS))
        history.redo() // nothing left to redo: the second edit cleared it
        assertEquals(listOf(TapePattern.DOTS), patterns(tapes))
        history.undo()
        assertEquals(listOf(TapePattern.SOLID), patterns(tapes))
    }
}
