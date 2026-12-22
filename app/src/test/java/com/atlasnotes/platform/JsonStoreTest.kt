package com.atlasnotes.platform

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class JsonStoreTest {
    private val dir = Files.createTempDirectory("json").toFile()

    @After fun cleanUp() { dir.deleteRecursively() }

    @Test fun aFileThatDoesNotParseIsKeptBeforeItIsWrittenOver() {
        val file = File(dir, "settings.json").apply { writeText("{\"pens\": [1, 2") }
        val store = JsonStore(file)
        repeat(2) { assertEquals(0, store.read().length()) }
        store.write(JSONObject().put("a", 1))
        assertEquals(1, store.read().getInt("a"))
        assertEquals(listOf("{\"pens\": [1, 2"), dir.listFiles()!!.filter { it != file }.map { it.readText() })
    }
}
