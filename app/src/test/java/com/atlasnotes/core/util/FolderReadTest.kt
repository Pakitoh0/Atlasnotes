package com.atlasnotes.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A folder that cannot be read is not an empty folder. */
class FolderReadTest {

    private val folders = mapOf(
        "trash" to listOf(FolderRow("w1", "100-aaa", true), FolderRow("w2", "200-bbb", true), FolderRow("w3", "300-ccc", true)),
        "w1" to listOf(FolderRow("i1", "info.json", false), FolderRow("n1", "Physics.atlas", false)),
        "w2" to listOf(FolderRow("i2", "info.json", false), FolderRow("n2", "Maths.atlas", false)),
        "w3" to listOf(FolderRow("i3", "info.json", false)),
    )

    @Test fun onlyAWrapperSeenToBeEmptyIsCleared() {
        val r = TrashScan.read("trash", "info.json") { folders[it] }
        assertEquals(listOf("n1", "n2"), r.items.map { it.item.id })
        assertEquals(listOf("w3"), r.empty)
        assertTrue(r.complete)
    }

    @Test fun aWrapperThatCannotBeReadIsNeverCleared() {
        val r = TrashScan.read("trash", "info.json") { if (it == "w2") null else folders[it] }
        assertEquals(listOf("w3"), r.empty)
        assertFalse(r.complete)
    }

    @Test fun aTrashThatCannotBeReadIsNotAnEmptyOne() {
        assertFalse(TrashScan.read("trash", "info.json") { null }.complete)
    }

    private fun node(name: String, dir: Boolean) = ExportZip.Node(name, name, name, dir)

    @Test fun aBackupCountsTheFoldersItCouldNotRead() {
        val lib = mapOf("Uni" to listOf(node("Physics", true), node("Maths", true)), "Maths" to listOf(node("a.atlas", false)))
        val top = ExportZip.gather(node("Uni", true)) { lib[it.source] }
        assertEquals(1, ExportZip.unread(listOf(top)))
        assertEquals(listOf("Uni/", "Uni/Maths/", "Uni/Maths/a.atlas", "Uni/Physics/"), ExportZip.plan(listOf(top), keepNames = true).map { it.path })
    }
}
