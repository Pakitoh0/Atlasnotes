package com.atlasnotes.platform

import org.json.JSONObject
import java.io.File

/**
 * The saves whose last copy onto the note has not been confirmed. A save encodes the whole note to a
 * temp file and then copies it over the note, which is emptied the moment it is opened; a cut in
 * between leaves the note short. So the temp is kept here, with a marker naming the note it is for,
 * until the copy is checked, and a launch after a cut finds the marker and puts the note right.
 *
 * One marker per note, named from its address: a newer save replaces the older one, so what is
 * pending is always the latest the owner wrote. The folder must not be one the app clears at launch.
 */
class PendingWrites(val dir: File) {

    class Entry(val uri: String, val temp: File, internal val marker: File)

    init { dir.mkdirs() }

    private fun markerFor(uri: String) = File(dir, "${uri.hashCode().toUInt().toString(16)}-${uri.length}.pending")

    /** Record that [temp], a complete encode, is about to be copied over [uri]. Replaces an older record for it. */
    fun begin(uri: String, temp: File): Entry {
        val marker = markerFor(uri)
        runCatching { read(marker)?.takeIf { it.temp != temp }?.temp?.delete() }
        val body = JSONObject().put("uri", uri).put("temp", temp.name).toString()
        val part = File(dir, marker.name + ".part")
        part.writeText(body)
        if (!part.renameTo(marker)) { marker.delete(); part.renameTo(marker) }
        return Entry(uri, temp, marker)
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

    /** Every record that still stands. A marker that cannot be read is removed. */
    fun entries(): List<Entry> = dir.listFiles { f -> f.name.endsWith(".pending") }.orEmpty().mapNotNull { m ->
        read(m) ?: run { m.delete(); null }
    }

    private fun read(marker: File): Entry? = runCatching {
        val j = JSONObject(marker.readText())
        Entry(j.getString("uri"), File(dir, j.getString("temp")), marker)
    }.getOrNull()
}
