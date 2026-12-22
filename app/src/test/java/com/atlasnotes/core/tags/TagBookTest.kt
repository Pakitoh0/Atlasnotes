package com.atlasnotes.core.tags

import com.atlasnotes.core.model.Rgba
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagBookTest {
    private val exam = Tag("a", "Examen", Rgba(227, 38, 43), TagIcon.STAR)
    private val lab = Tag("b", "Laboratorio", Rgba(30, 138, 69), TagIcon.SIGMA)
    private val book = TagBook(listOf(exam, lab)).mark(listOf("Física/T1.atlas", "T2.atlas"), "a", true).mark(listOf("T2.atlas"), "b", true)

    @Test fun goesToTheFileAndBack() = assertEquals(book, TagBook.fromJson(JSONObject(book.toJson().toString())))

    @Test fun whatDoesNotReadIsLeftOut() {
        val o = JSONObject("""{"tags":[{"id":"a","name":"Examen","color":"zz","icon":"??"},{"id":"","name":"x"},7],"marks":{"n":["a","gone"],"m":["gone"],"k":3}}""")
        val b = TagBook.fromJson(o)
        assertEquals(listOf(Tag("a", "Examen", TagBook.COLORS.first(), TagIcon.TAG)), b.tags)
        assertEquals(mapOf("n" to listOf("a")), b.marks)
        assertEquals(TagBook.EMPTY, TagBook.fromJson(null))
    }

    @Test fun marksFollowAFolderToTrashAndBack() {
        val gone = book.moved("Física", ".xnote/trash/1-x/Física")
        assertTrue(gone.has(".xnote/trash/1-x/Física/T1.atlas", "a"))
        assertFalse(gone.has("Física/T1.atlas", "a"))
        assertEquals(book.marks, gone.moved(".xnote/trash/1-x/Física", "Física").marks)
        assertEquals(setOf("T2.atlas"), gone.without(".xnote/trash/1-x").marks.keys)
        // "Física 2" only begins like "Física".
        assertEquals(book, book.moved("Fís", "X"))
    }

    @Test fun whatLandsOnAnOldNameTakesItsPlace() {
        assertEquals(mapOf("T2.atlas" to listOf("a")), book.moved("Física/T1.atlas", "T2.atlas").marks)
    }

    @Test fun removingATagTakesItOffEverything() {
        val b = book.remove("a")
        assertEquals(listOf(lab), b.tags)
        assertEquals(mapOf("T2.atlas" to listOf("b")), b.marks)
    }

    @Test fun aBackupMergesByIdThenByName() {
        val other = TagBook(listOf(Tag("a", "Otro nombre", exam.color), Tag("z", "LABORATORIO", lab.color), Tag("n", "Nueva", lab.color)))
            .mark(listOf("x.atlas"), "a", true).mark(listOf("x.atlas"), "z", true).mark(listOf("y.atlas"), "n", true)
        val m = book.merged(other) { if (it == "y.atlas") null else "Copia/$it" }
        assertEquals(listOf("Examen", "Laboratorio", "Nueva"), m.tags.map { it.name })
        assertEquals(listOf("a", "b"), m.marks["Copia/x.atlas"])
        assertFalse("Copia/y.atlas" in m.marks)
    }

    @Test fun aBackupTakesOnlyTheTagsInUse() {
        val b = book.only(mapOf("Física/T1.atlas" to "T1 (2).atlas", "none" to "none"))
        assertEquals(listOf(exam), b.tags)
        assertEquals(mapOf("T1 (2).atlas" to listOf("a")), b.marks)
    }

    @Test fun namesAreTakenWhateverTheirCase() {
        assertTrue(book.isTaken(" examen "))
        assertFalse(book.isTaken("EXAMEN", exceptId = "a"))
    }
}
