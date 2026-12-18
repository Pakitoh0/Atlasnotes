package com.atlasnotes.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.atlasnotes.core.util.DocKeys
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * The cover a note was created with, kept beside the app rather than inside the note: the note's own
 * pages stay the writing surface and the library alone shows the cover. Each cover is two PNGs (the
 * square tile and the whole page), indexed by document identity like [CreationTimeStore], so it
 * follows the note through a rename or move and goes with it when it is deleted.
 */
class CoverStore(private val index: JsonStore, private val dir: File) {

    private val files: MutableMap<String, String> = HashMap<String, String>().also { m ->
        val o = index.read()
        for (k in o.keys()) m[k] = o.optString(k)
    }

    @Synchronized
    fun has(key: String): Boolean = key in files

    /** The cover's tile (or, with [whole], its whole page) for the note at [key], or null when it has none. */
    @Synchronized
    fun load(key: String, whole: Boolean): Bitmap? {
        val name = files[key] ?: return null
        val f = File(dir, if (whole) "$name.page.png" else "$name.png")
        return runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()
    }

    @Synchronized
    fun put(key: String, tile: Bitmap, page: Bitmap) {
        val name = files[key] ?: UUID.randomUUID().toString()
        dir.mkdirs()
        runCatching {
            FileOutputStream(File(dir, "$name.png")).use { tile.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileOutputStream(File(dir, "$name.page.png")).use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.onFailure { return }
        files[key] = name
        save()
    }

    /** Carry covers across a rename or move that changed the document id, a folder's descendants included. */
    @Synchronized
    fun rekeyTree(from: String, to: String) {
        val moves = files.keys.mapNotNull { k -> DocKeys.moved(k, from, to)?.let { k to it } }
        if (moves.isEmpty()) return
        val values = moves.map { (old, _) -> files.remove(old) }
        moves.forEachIndexed { i, (_, new) -> values[i]?.let { files[new] = it } }
        save()
    }

    /** Forget the cover of every key matching [predicate] and delete its files. */
    @Synchronized
    fun removeMatching(predicate: (String) -> Boolean) {
        val gone = files.keys.filter(predicate)
        if (gone.isEmpty()) return
        for (k in gone) files.remove(k)?.let { n -> File(dir, "$n.png").delete(); File(dir, "$n.page.png").delete() }
        save()
    }

    @Synchronized
    fun clear() {
        files.clear()
        dir.listFiles()?.forEach { it.delete() }
        save()
    }

    private fun save() {
        val o = JSONObject()
        for ((k, v) in files) o.put(k, v)
        index.write(o)
    }
}
