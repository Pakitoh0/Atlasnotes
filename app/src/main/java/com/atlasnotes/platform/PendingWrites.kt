package com.atlasnotes.platform

import org.json.JSONObject
import java.io.File

/**
 * The saves whose last copy onto the note has not been confirmed. A save makes the new bytes in a temp file and
 * then puts them in the note: all of it, which is emptied the moment it is opened, or only its end, written in
 * place. A cut in between leaves the note broken. So the temp is kept here, with a marker naming the note it is
 * for, until the copy is checked, and a launch after a cut finds the marker and puts the note right.
 *
 * One marker per note, named from its address: a newer save replaces the older one, so what is
 * pending is always the latest the owner wrote. The folder must not be one the app clears at launch.
 */
class PendingWrites(val dir: File) {

    /** Where a temp that is only the note's end goes: from [at] on, in a file [was] bytes long whose bytes just before [at] sum to [guard]. */
    class Tail(val at: Long, val was: Long, val guard: Long)

    class Entry(val uri: String, val temp: File, val tail: Tail?, internal val marker: File)

    init { dir.mkdirs() }

    private fun markerFor(uri: String) = File(dir, "${uri.hashCode().toUInt().toString(16)}-${uri.length}.pending")

    /** Record that [temp], complete, is about to be copied over [uri], or over its end when there is a [tail]. Replaces an older record for it. */
    fun begin(uri: String, temp: File, tail: Tail? = null): Entry {
        val marker = markerFor(uri)
        val older = read(marker)?.temp?.takeIf { it != temp }
        val body = JSONObject().put("uri", uri).put("temp", temp.name)
        tail?.let { body.put("at", it.at).put("was", it.was).put("guard", it.guard) }
        val part = File(dir, marker.name + ".part")
        part.writeText(body.toString())
        if (!part.renameTo(marker)) { marker.delete(); part.renameTo(marker) }
        older?.delete() // only now: until the marker names the new one, the older is what a launch would use
        return Entry(uri, temp, tail, marker)
    }

    /** The copy landed, or the note was written another way: forget [uri]'s record and its temp. */
    fun clear(uri: String) {
        val marker = markerFor(uri)
        read(marker)?.temp?.delete()
        marker.delete()
    }

    /** Forget one record, as found by [entries]. */
    fun drop(entry: Entry) {
        entry.temp.delete()
        entry.marker.delete()
    }

    /** Files moved: each record goes with its note to the address [where] gives for it, or goes when that is null. */
    fun follow(where: (String) -> String?) {
        for (e in entries()) {
            val to = where(e.uri)
            if (to == e.uri) continue
            if (to == null) { drop(e); continue }
            begin(to, e.temp, e.tail)
            e.marker.delete()
        }
    }

    /** At launch: temps that no record names, left by a save cut before it had anything to record. */
    fun sweep() {
        val named = entries().mapTo(HashSet()) { it.temp.name }
        dir.listFiles().orEmpty().forEach { if (it.name !in named && !it.name.endsWith(".pending")) it.delete() }
    }

    /** Every record that still stands. A marker that cannot be read is removed. */
    fun entries(): List<Entry> = dir.listFiles { f -> f.name.endsWith(".pending") }.orEmpty().mapNotNull { m ->
        read(m) ?: run { m.delete(); null }
    }

    private fun read(marker: File): Entry? = runCatching {
        val j = JSONObject(marker.readText())
        val tail = if (j.has("at")) Tail(j.getLong("at"), j.getLong("was"), j.getLong("guard")) else null
        Entry(j.getString("uri"), File(dir, j.getString("temp")), tail, marker)
    }.getOrNull()
}
