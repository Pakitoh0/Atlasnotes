package com.atlasnotes.platform

import com.atlasnotes.core.search.DocContents
import org.json.JSONObject
import java.io.File
import java.lang.ref.SoftReference
import java.security.MessageDigest

/**
 * What the library has read of each document, one file per document in the app's cache: private, and made again from the
 * documents whenever Android clears it. Each is good for the file as it was at one modified time and size.
 */
class DocIndexStore(private val dir: File) {
    private class Held(val modified: Long, val size: Long, val contents: DocContents)

    private val held = HashMap<String, SoftReference<Held>>()

    @Synchronized
    fun get(key: String, modified: Long, size: Long): DocContents? {
        val h = held[key]?.get() ?: read(key)?.also { held[key] = SoftReference(it) }
        return h?.takeIf { it.modified == modified && it.size == size && modified > 0 }?.contents
    }

    @Synchronized
    fun put(key: String, modified: Long, size: Long, contents: DocContents) {
        held[key] = SoftReference(Held(modified, size, contents))
        JsonStore(fileOf(key)).write(JSONObject().put("v", VERSION).put("modified", modified).put("size", size).put("contents", contents.toJson()))
    }

    /** Forgets every document but [keys], such as one deleted or moved. */
    @Synchronized
    fun keepOnly(keys: Collection<String>) {
        val names = keys.mapTo(HashSet()) { nameOf(it) }
        held.keys.retainAll(keys.toSet())
        dir.listFiles()?.forEach { if (it.name !in names) it.delete() }
    }

    private fun read(key: String): Held? = runCatching {
        val f = fileOf(key)
        if (!f.exists()) return null
        val o = JSONObject(f.readText())
        if (o.getInt("v") != VERSION) null else Held(o.getLong("modified"), o.getLong("size"), DocContents.fromJson(o.getJSONObject("contents")))
    }.getOrNull()

    private fun fileOf(key: String) = File(dir, nameOf(key))

    private fun nameOf(key: String) = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".json"

    private companion object {
        /** Raised when what is read of a document changes, so all are read again. */
        const val VERSION = 1
    }
}
