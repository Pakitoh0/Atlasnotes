package com.atlasnotes.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarLayoutTest {

    private fun sec(vararg items: ToolbarItem) = ToolbarSection(items.map { ToolbarEntry(it) })
    private fun ToolbarLayout.toRaw(): List<List<Pair<String, Boolean>>> =
        sections.map { s -> s.entries.map { it.item.id to it.visible } }
    private fun ToolbarLayout.items() = sections.flatMap { it.entries }.map { it.item }

    @Test fun defaultMirrorsToolbarGrouping() {
        val d = ToolbarLayout.DEFAULT
        assertEquals(9, d.sections.size)
        assertEquals(listOf(ToolbarItem.HOME), d.sections[0].entries.map { it.item })
        assertEquals(
            listOf(
                ToolbarItem.LASSO, ToolbarItem.PEN, ToolbarItem.DASHED, ToolbarItem.CALLIGRAPHY, ToolbarItem.SPEED,
                ToolbarItem.TAPER, ToolbarItem.HIGHLIGHTER, ToolbarItem.ERASER,
            ),
            d.sections[2].entries.map { it.item },
        )
        assertEquals(
            listOf(ToolbarItem.PAN, ToolbarItem.SELECT, ToolbarItem.INSERT_SPACE, ToolbarItem.SCREENSHOT),
            d.sections[3].entries.map { it.item },
        )
        assertEquals(
            listOf(
                ToolbarItem.TEXT, ToolbarItem.SHAPE, ToolbarItem.STICKY_NOTE, ToolbarItem.LASER,
                ToolbarItem.WAND, ToolbarItem.TAPE, ToolbarItem.RULER, ToolbarItem.TEXT_BOX, ToolbarItem.MARKUP,
            ),
            d.sections[4].entries.map { it.item },
        )
        assertEquals(listOf(ToolbarItem.UNDO, ToolbarItem.REDO), d.sections[7].entries.map { it.item })
        assertEquals(listOf(ToolbarItem.SEARCH), d.sections[8].entries.map { it.item })
    }

    @Test fun noteBarShipsOnlyEverydayToolsVisible() {
        val visible = ToolbarLayout.DEFAULT.sections.flatMap { it.visibleEntries }.map { it.item }
        assertEquals(
            listOf(
                ToolbarItem.HOME, ToolbarItem.SIDEBAR,
                ToolbarItem.LASSO, ToolbarItem.PEN, ToolbarItem.HIGHLIGHTER, ToolbarItem.ERASER,
                ToolbarItem.TEXT, ToolbarItem.SHAPE, ToolbarItem.STICKY_NOTE, ToolbarItem.LASER, ToolbarItem.MARKUP,
                ToolbarItem.UNDO, ToolbarItem.REDO, ToolbarItem.SEARCH,
            ),
            visible,
        )
    }

    @Test fun canvasBarShipsColoursInTheSecondBarAndTheLaserOnIt() {
        val visible = ToolbarLayout.CANVAS_DEFAULT.sections.flatMap { it.visibleEntries }.map { it.item }
        assertTrue(ToolbarItem.COLORS !in visible)
        // The finger pans and the lasso selects by rectangle too (owner, AN2-04).
        assertTrue(ToolbarItem.PAN !in visible && ToolbarItem.SELECT !in visible && ToolbarItem.LASSO in visible)
        // The canvas has no ruler (owner, 2026-12-11): the laser is the last tool of the group.
        assertTrue(ToolbarItem.RULER !in visible)
        assertEquals(listOf(ToolbarItem.SHAPE, ToolbarItem.STICKY_NOTE, ToolbarItem.LASER), visible.dropWhile { it != ToolbarItem.SHAPE }.take(3))
    }

    @Test fun storedCanvasBarGetsTheLaserAfterShapeAndKeepsItsColours() {
        val raw = listOf(listOf("pen" to true, "shape" to true, "colors" to true, "undo" to true))
        val items = ToolbarLayout.fromRaw(raw, ToolbarLayout.CANVAS_ITEMS, ToolbarLayout.CANVAS_DEFAULT).sections[0].entries
        assertEquals(listOf(ToolbarItem.PEN, ToolbarItem.SHAPE, ToolbarItem.STICKY_NOTE, ToolbarItem.LASER, ToolbarItem.COLORS), items.take(5).map { it.item })
        assertTrue(items.first { it.item == ToolbarItem.COLORS }.visible)
    }

    @Test fun storedBarGetsStickyAndLaserAfterShape() {
        val raw = listOf(listOf("pen" to true, "shape" to true, "undo" to true))
        val items = ToolbarLayout.fromRaw(raw).sections[0].entries.map { it.item }
        assertEquals(listOf(ToolbarItem.PEN, ToolbarItem.SHAPE, ToolbarItem.STICKY_NOTE, ToolbarItem.LASER, ToolbarItem.RULER, ToolbarItem.UNDO), items.take(6))
    }

    @Test fun penVariantsShipHiddenAndStayHiddenAcrossStorage() {
        for (layout in listOf(ToolbarLayout.DEFAULT, ToolbarLayout.CANVAS_DEFAULT)) {
            val visible = layout.sections.flatMap { it.visibleEntries }.map { it.item }
            assertTrue(ToolbarItem.PEN in visible)
            assertTrue(ToolbarItem.HIGHLIGHTER in visible)
            for (hidden in ToolbarLayout.HIDDEN_BY_DEFAULT) assertFalse(hidden in visible)
        }
        // Loading the stored layout must not re-append the hidden pens as visible.
        val reloaded = ToolbarLayout.fromRaw(ToolbarLayout.DEFAULT.toRaw())
        assertEquals(ToolbarLayout.DEFAULT, reloaded)
    }

    @Test fun defaultContainsEveryItemOnce() {
        val items = ToolbarLayout.DEFAULT.items()
        assertEquals(ToolbarLayout.NOTE_ITEMS, items.toSet())
        assertEquals(ToolbarLayout.NOTE_ITEMS.size, items.size)
    }

    @Test fun defaultRoundTripsThroughRaw() {
        assertEquals(ToolbarLayout.DEFAULT, ToolbarLayout.fromRaw(ToolbarLayout.DEFAULT.toRaw()))
    }

    @Test fun emptyRawYieldsDefault() {
        assertEquals(ToolbarLayout.DEFAULT, ToolbarLayout.fromRaw(emptyList()))
        assertEquals(ToolbarLayout.DEFAULT, ToolbarLayout.fromRaw(listOf(emptyList(), emptyList())))
    }

    @Test fun unknownIdsDropped() {
        val raw = ToolbarLayout.DEFAULT.toRaw().toMutableList()
        raw[0] = listOf("frobnicate" to true) + raw[0]
        val back = ToolbarLayout.fromRaw(raw)
        assertEquals(ToolbarLayout.NOTE_ITEMS.size, back.items().size)
        assertEquals(ToolbarLayout.NOTE_ITEMS, back.items().toSet())
    }

    @Test fun duplicateIdsKeepFirst() {
        val raw = ToolbarLayout.DEFAULT.toRaw().toMutableList()
        raw[1] = raw[1] + ("pen" to true)
        val back = ToolbarLayout.fromRaw(raw)
        assertEquals(1, back.items().count { it == ToolbarItem.PEN })
    }

    @Test fun missingItemsJoinTheirNeighbourOrTheLastSection() {
        val raw = ToolbarLayout.DEFAULT.toRaw()
            .map { s -> s.filterNot { it.first == ToolbarItem.RULER.id || it.first == ToolbarItem.IMAGE.id } }
        val back = ToolbarLayout.fromRaw(raw)
        assertEquals(ToolbarLayout.NOTE_ITEMS, back.items().toSet())
        val last = back.sections.last().entries
        val items = back.items()
        assertEquals(items.indexOf(ToolbarItem.LASER) + 1, items.indexOf(ToolbarItem.RULER))
        assertTrue(last.any { it.item == ToolbarItem.IMAGE && it.visible })
    }

    @Test fun missingTextBoxSlotsInAfterText() {
        // A layout stored before the text box tool existed: it must appear right after
        // the inline text item, not at the end of the bar.
        val raw = ToolbarLayout.DEFAULT.toRaw()
            .map { s -> s.filterNot { it.first == ToolbarItem.TEXT_BOX.id } }
        val back = ToolbarLayout.fromRaw(raw)
        val sec = back.sections.first { s -> s.entries.any { it.item == ToolbarItem.TEXT } }
        val items = sec.entries.map { it.item }
        assertEquals(items.indexOf(ToolbarItem.TEXT) + 1, items.indexOf(ToolbarItem.TEXT_BOX))
    }

    @Test fun missingMarkupSlotsInAfterTextBox() {
        // A layout stored before the text markup tool existed gains it beside the text box.
        val raw = ToolbarLayout.DEFAULT.toRaw()
            .map { s -> s.filterNot { it.first == ToolbarItem.MARKUP.id } }
        val back = ToolbarLayout.fromRaw(raw)
        val sec = back.sections.first { s -> s.entries.any { it.item == ToolbarItem.TEXT_BOX } }
        val items = sec.entries.map { it.item }
        assertEquals(items.indexOf(ToolbarItem.TEXT_BOX) + 1, items.indexOf(ToolbarItem.MARKUP))
        assertTrue(ToolbarItem.MARKUP !in ToolbarLayout.CANVAS_ITEMS)
    }

    @Test fun aStoredBarLosesThePageAndViewItems() {
        // A bar stored before the gear: everything that moved behind it is dropped, nothing else.
        val old = listOf("page_nav", "styles", "margins", "view", "zoom", "fit", "zoom_lock", "fullscreen")
        val raw = ToolbarLayout.DEFAULT.toRaw() + listOf(old.map { it to true })
        val back = ToolbarLayout.fromRaw(raw)
        assertEquals(ToolbarLayout.NOTE_ITEMS, back.items().toSet())
        assertTrue(back.items().none { it.id in old })
        // The three sections that held only these go too.
        assertEquals(ToolbarLayout.DEFAULT.sections.size, back.sections.size)
    }

    @Test fun aSectionStoredEmptyStays() {
        val raw = ToolbarLayout.DEFAULT.toRaw() + listOf(emptyList())
        assertEquals(ToolbarLayout.DEFAULT.sections.size + 1, ToolbarLayout.fromRaw(raw).sections.size)
    }

    @Test fun missingTextBoxWithoutTextAppendsToLastSection() {
        val raw = ToolbarLayout.DEFAULT.toRaw()
            .map { s -> s.filterNot { it.first == ToolbarItem.TEXT_BOX.id || it.first == ToolbarItem.TEXT.id } }
            .filter { it.isNotEmpty() }
        val back = ToolbarLayout.fromRaw(raw)
        assertEquals(ToolbarLayout.NOTE_ITEMS, back.items().toSet())
        val last = back.sections.last().entries.map { it.item }
        // TEXT lands at the end first (enum order), then TEXT_BOX slots in after it.
        assertEquals(last.indexOf(ToolbarItem.TEXT) + 1, last.indexOf(ToolbarItem.TEXT_BOX))
    }

    @Test fun hiddenFlagSurvivesRaw() {
        val hidden = ToolbarLayout.DEFAULT.toggleVisible(2, 0)
        assertFalse(hidden.sections[2].entries[0].visible)
        assertEquals(hidden, ToolbarLayout.fromRaw(hidden.toRaw()))
    }

    @Test fun addSectionAppendsEmpty() {
        val l = ToolbarLayout(listOf(sec(ToolbarItem.HOME))).addSection()
        assertEquals(2, l.sections.size)
        assertTrue(l.sections.last().entries.isEmpty())
    }

    @Test fun removeMiddleSectionMergesIntoPrevious() {
        val l = ToolbarLayout(listOf(sec(ToolbarItem.HOME, ToolbarItem.UNDO), sec(ToolbarItem.SIDEBAR), sec(ToolbarItem.PEN)))
        val r = l.removeSection(1)
        assertEquals(2, r.sections.size)
        assertEquals(listOf(ToolbarItem.HOME, ToolbarItem.UNDO, ToolbarItem.SIDEBAR), r.sections[0].entries.map { it.item })
    }

    @Test fun removeFirstSectionMergesIntoNext() {
        val l = ToolbarLayout(listOf(sec(ToolbarItem.HOME, ToolbarItem.UNDO), sec(ToolbarItem.SIDEBAR)))
        val r = l.removeSection(0)
        assertEquals(1, r.sections.size)
        assertEquals(listOf(ToolbarItem.HOME, ToolbarItem.UNDO, ToolbarItem.SIDEBAR), r.sections[0].entries.map { it.item })
    }

    @Test fun removeLastRemainingSectionIsNoOp() {
        val l = ToolbarLayout(listOf(sec(ToolbarItem.HOME)))
        assertEquals(l, l.removeSection(0))
    }

    @Test fun moveSectionReorders() {
        val l = ToolbarLayout(listOf(sec(ToolbarItem.HOME), sec(ToolbarItem.SIDEBAR), sec(ToolbarItem.PEN)))
        val r = l.moveSection(0, 2)
        assertEquals(listOf(ToolbarItem.HOME), r.sections.last().entries.map { it.item })
        assertEquals(listOf(ToolbarItem.SIDEBAR), r.sections[0].entries.map { it.item })
    }

    @Test fun moveItemWithinSectionClampsForwardTarget() {
        val l = ToolbarLayout(listOf(sec(ToolbarItem.HOME, ToolbarItem.UNDO, ToolbarItem.SIDEBAR)))
        val r = l.moveItem(0, 0, 0, 2)
        assertEquals(listOf(ToolbarItem.UNDO, ToolbarItem.HOME, ToolbarItem.SIDEBAR), r.sections[0].entries.map { it.item })
    }

    @Test fun moveItemAcrossSections() {
        val l = ToolbarLayout(listOf(sec(ToolbarItem.HOME, ToolbarItem.UNDO), sec(ToolbarItem.SIDEBAR)))
        val r = l.moveItem(0, 1, 1, 0)
        assertEquals(listOf(ToolbarItem.HOME), r.sections[0].entries.map { it.item })
        assertEquals(listOf(ToolbarItem.UNDO, ToolbarItem.SIDEBAR), r.sections[1].entries.map { it.item })
    }

    @Test fun toggleVisibleFlipsOnlyTarget() {
        val l = ToolbarLayout(listOf(sec(ToolbarItem.HOME, ToolbarItem.UNDO)))
        val r = l.toggleVisible(0, 0)
        assertFalse(r.sections[0].entries[0].visible)
        assertTrue(r.sections[0].entries[1].visible)
    }

    @Test fun visibleSectionsSkipsEmptyAndAllHidden() {
        val l = ToolbarLayout(
            listOf(
                sec(ToolbarItem.HOME),
                ToolbarSection(listOf(ToolbarEntry(ToolbarItem.UNDO, visible = false))),
                ToolbarSection(emptyList()),
                sec(ToolbarItem.PEN),
            ),
        )
        assertEquals(2, l.visibleSections.size)
    }

    // --- the canvas bar, which is its own layout with its own items ---

    @Test fun canvasDefaultHoldsEveryCanvasItemOnce() {
        val items = ToolbarLayout.CANVAS_DEFAULT.items()
        assertEquals(ToolbarLayout.CANVAS_ITEMS, items.toSet())
        assertEquals(ToolbarLayout.CANVAS_ITEMS.size, items.size)
    }

    @Test fun theCanvasBarHoldsNoPageTools() {
        assertTrue(ToolbarItem.TEXT_BOX !in ToolbarLayout.CANVAS_ITEMS)
        assertTrue(ToolbarItem.TEXT !in ToolbarLayout.CANVAS_ITEMS)
        assertTrue(ToolbarLayout.NOTE_ITEMS.containsAll(ToolbarLayout.CANVAS_ITEMS))
    }

    @Test fun aStoredCanvasBarLosesItsViewItems() {
        val old = listOf("styles", "waypoints", "minimap", "zoom", "fit", "zoom_lock")
        val raw = ToolbarLayout.CANVAS_DEFAULT.toRaw() + listOf(old.map { it to true })
        val back = ToolbarLayout.fromRaw(raw, ToolbarLayout.CANVAS_ITEMS, ToolbarLayout.CANVAS_DEFAULT)
        assertEquals(ToolbarLayout.CANVAS_ITEMS, back.items().toSet())
        assertTrue(back.items().none { it.id in old })
    }

    @Test fun theCanvasDefaultRoundTripsThroughRaw() {
        assertEquals(
            ToolbarLayout.CANVAS_DEFAULT,
            ToolbarLayout.fromRaw(
                ToolbarLayout.CANVAS_DEFAULT.toRaw(),
                ToolbarLayout.CANVAS_ITEMS,
                ToolbarLayout.CANVAS_DEFAULT,
            ),
        )
    }

    /** A stored paged layout handed to the canvas must not put page tools on it. */
    @Test fun aCanvasLayoutDropsWhatBelongsToTheOtherBar() {
        val back = ToolbarLayout.fromRaw(
            ToolbarLayout.DEFAULT.toRaw(),
            ToolbarLayout.CANVAS_ITEMS,
            ToolbarLayout.CANVAS_DEFAULT,
        )
        assertEquals(ToolbarLayout.CANVAS_ITEMS, back.items().toSet())
    }

    @Test fun aCanvasLayoutStoredBeforeAnItemExistedGrowsIt() {
        val raw = ToolbarLayout.CANVAS_DEFAULT.toRaw()
            .map { s -> s.filterNot { it.first == ToolbarItem.IMAGE.id } }
        val back = ToolbarLayout.fromRaw(raw, ToolbarLayout.CANVAS_ITEMS, ToolbarLayout.CANVAS_DEFAULT)
        assertEquals(ToolbarLayout.CANVAS_ITEMS, back.items().toSet())
        assertTrue(back.sections.last().entries.any { it.item == ToolbarItem.IMAGE && it.visible })
    }

    @Test fun anEmptyCanvasLayoutFallsBackToTheCanvasDefault() {
        assertEquals(
            ToolbarLayout.CANVAS_DEFAULT,
            ToolbarLayout.fromRaw(emptyList(), ToolbarLayout.CANVAS_ITEMS, ToolbarLayout.CANVAS_DEFAULT),
        )
    }

    @Test fun missingTapeSlotsInRightAfterTheWandOnBothBars() {
        // A layout stored before tape existed, with the wand moved and hidden: tape follows it.
        val note = ToolbarLayout.fromRaw(listOf(listOf("pen" to true, "wand" to false, "shape" to true)))
        val noteItems = note.items()
        assertEquals(noteItems.indexOf(ToolbarItem.WAND) + 1, noteItems.indexOf(ToolbarItem.TAPE))
        assertTrue(note.sections.flatMap { it.entries }.single { it.item == ToolbarItem.TAPE }.visible)
        val canvas = ToolbarLayout.fromRaw(listOf(listOf("wand" to true, "shape" to true)), ToolbarLayout.CANVAS_ITEMS, ToolbarLayout.CANVAS_DEFAULT)
        assertEquals(listOf(ToolbarItem.WAND, ToolbarItem.TAPE, ToolbarItem.SHAPE), canvas.items().take(3))
    }

    @Test fun bothDefaultsSetTapeRightAfterTheWand() {
        for (d in listOf(ToolbarLayout.DEFAULT, ToolbarLayout.CANVAS_DEFAULT)) {
            val items = d.items()
            assertEquals(items.indexOf(ToolbarItem.WAND) + 1, items.indexOf(ToolbarItem.TAPE))
        }
        assertTrue(ToolbarItem.TAPE in ToolbarLayout.CANVAS_ITEMS)
    }

    @Test fun insertSpaceSlotsInRightAfterTheLassoOnTheNoteBarOnly() {
        val note = ToolbarLayout.fromRaw(listOf(listOf("pan" to true, "lasso" to true, "screenshot" to true)))
        val items = note.items()
        assertEquals(items.indexOf(ToolbarItem.LASSO) + 1, items.indexOf(ToolbarItem.INSERT_SPACE))
        assertTrue(ToolbarItem.INSERT_SPACE !in ToolbarLayout.CANVAS_ITEMS)
        assertTrue(ToolbarItem.INSERT_SPACE !in ToolbarLayout.CANVAS_DEFAULT.items())
        val canvas = ToolbarLayout.fromRaw(listOf(listOf("lasso" to true, "insert_space" to true)), ToolbarLayout.CANVAS_ITEMS, ToolbarLayout.CANVAS_DEFAULT)
        assertTrue(ToolbarItem.INSERT_SPACE !in canvas.items())
    }

    @Test fun searchJoinsAStoredNoteBarLastInASectionOfItsOwn() {
        val note = ToolbarLayout.fromRaw(listOf(listOf("pen" to true), listOf("undo" to true, "redo" to true)))
        assertEquals(listOf(ToolbarItem.SEARCH), note.sections.last().entries.map { it.item })
        assertEquals(listOf(ToolbarItem.UNDO, ToolbarItem.REDO), note.sections[1].entries.map { it.item }.filter { it == ToolbarItem.UNDO || it == ToolbarItem.REDO })
        assertTrue(ToolbarItem.SEARCH !in ToolbarLayout.CANVAS_ITEMS)
    }
}
