package com.atlasnotes.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentKindTest {

    @Test fun aNameIsTheKindItsExtensionSays() {
        assertEquals(DocumentKind.NOTE, DocumentKind.ofName("Lecture 3.atlas"))
        assertEquals(DocumentKind.CANVAS, DocumentKind.ofName("Board.ATLASCANVAS"))
        assertEquals(DocumentKind.PDF, DocumentKind.ofName("Lecture 3.pdf"))
        assertEquals(DocumentKind.PDF, DocumentKind.ofName("scan.PDF"))
        assertNull(DocumentKind.ofName("photo.png"))
        assertNull(DocumentKind.ofName("pdf"))
    }

    @Test fun aPdfIsADocumentTheExplorerLists() {
        assertTrue(DocumentKind.isDocument("Lecture 3.pdf"))
        assertFalse(DocumentKind.isDocument("Lecture 3.pdf.bak"))
    }

    @Test fun theExtensionComesOffAndGoesOnOnce() {
        assertEquals("Lecture 3", DocumentKind.stripSuffix("Lecture 3.pdf"))
        assertEquals("Lecture 3.pdf", DocumentKind.withSuffix("Lecture 3", DocumentKind.PDF))
        assertEquals("Lecture 3.pdf", DocumentKind.withSuffix("Lecture 3.pdf", DocumentKind.PDF))
        // A PDF renamed with a note's extension typed in still ends up a PDF.
        assertEquals("Lecture 3.pdf", DocumentKind.withSuffix(DocumentKind.stripSuffix("Lecture 3.xnote"), DocumentKind.PDF))
    }

    @Test fun theNamesXNotesGaveAreStillReadButNeverWritten() {
        assertEquals(DocumentKind.NOTE, DocumentKind.ofName("Lecture 3.xnote"))
        assertEquals(DocumentKind.CANVAS, DocumentKind.ofName("Board.XCANVAS"))
        assertTrue(DocumentKind.isDocument("old.xnote"))
        // A new file gets the current extension; an old name keeps its own until it is renamed.
        assertEquals(".atlas", DocumentKind.NOTE.suffix)
        assertEquals(".atlascanvas", DocumentKind.CANVAS.suffix)
        assertEquals("Lecture 3.xnote", DocumentKind.withSuffix("Lecture 3.xnote", DocumentKind.NOTE))
        assertEquals("Lecture 3.atlas", DocumentKind.withSuffix("Lecture 3", DocumentKind.NOTE))
        assertEquals("Lecture 3", DocumentKind.stripSuffix("Lecture 3.xnote"))
        assertEquals("Lecture 3", DocumentKind.stripSuffix("Lecture 3.atlas"))
        assertEquals(listOf(".atlas", ".xnote"), DocumentKind.NOTE.suffixes())
    }
}
