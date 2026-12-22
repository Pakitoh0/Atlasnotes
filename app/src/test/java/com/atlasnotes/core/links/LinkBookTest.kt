package com.atlasnotes.core.links

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkBookTest {
    private val book = LinkBook(mapOf("a" to "Physics/Energy.atlas", "b" to "Maths.atlas"))

    @Test
    fun `a link finds its note after a rename, a move of its folder and a stay in the Trash`() {
        val gone = book.moved("Physics/Energy.atlas", "Physics/Work.atlas").moved("Physics", "Year 1/Physics").moved("Year 1/Physics/Work.atlas", ".xnote/trash/1/Work.atlas")
        assertEquals(".xnote/trash/1/Work.atlas", gone.pathOf("a"))
        assertEquals("Work.atlas", gone.moved(".xnote/trash/1/Work.atlas", "Work.atlas").pathOf("a"))
        assertEquals("Maths.atlas", gone.pathOf("b"))
    }

    @Test
    fun `a note named twice keeps its id, and one deleted loses it`() {
        assertEquals(book, book.naming("Maths.atlas", "c"))
        assertEquals("c", book.naming("New.atlas", "c").idOf("New.atlas"))
        assertNull(book.without("Physics").pathOf("a"))
    }

    @Test
    fun `restoring beside the originals leaves links on the originals`() {
        val back = book.merged(LinkBook(mapOf("a" to "Physics/Energy.atlas", "z" to "Old.atlas"))) { "Restored/$it" }
        assertEquals("Physics/Energy.atlas", back.pathOf("a"))
        assertEquals("Restored/Old.atlas", back.pathOf("z"))
    }

    @Test
    fun `it is read back as written, and damage reads as empty`() {
        assertEquals(book, LinkBook.fromJson(book.toJson()))
        assertEquals(LinkBook.EMPTY, LinkBook.fromJson(null))
    }
}
