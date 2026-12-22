package com.atlasnotes.format

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.FixedId
import com.atlasnotes.core.model.ItemLink

/**
 * An item's fixed id and link in a manifest, the same in a note and on a board. Both are written only when set, under keys
 * a build that lacks them skips, so files made before them read as ever and older builds still open the new ones.
 */
internal object TiesJson {
    const val ID = "eid"
    const val LINK = "link"

    fun write(j: JsonWrite, item: CanvasItem) {
        if (item.fixedId != FixedId.NONE) j.name(ID).value(FixedId.write(item.fixedId))
        val l = item.link ?: return
        j.name(LINK).beginObject()
        j.name("id").value(FixedId.write(l.id))
        l.doc?.let { j.name("doc").value(it) }
        if (l.page != FixedId.NONE) j.name("page").value(FixedId.write(l.page))
        if (l.index >= 0) j.name("index").value(l.index)
        l.at?.let { j.name("at").beginArray().value(it.x).value(it.y).endArray() }
        l.zoom?.let { j.name("zoom").value(it) }
        if (l.label.isNotEmpty()) j.name("label").value(l.label)
        j.endObject()
    }

    fun readId(p: JsonPull): Long = FixedId.read(string(p))

    /** The link here, or null when it is no object or has no id of its own. */
    fun readLink(p: JsonPull): ItemLink? {
        if (p.peek() != JsonPull.Token.BEGIN_OBJECT) {
            p.skipValue()
            return null
        }
        var id = FixedId.NONE
        var doc: String? = null
        var page = FixedId.NONE
        var index = -1
        var at: List<Double> = emptyList()
        var zoom: Double? = null
        var label = ""
        p.beginObject()
        while (p.hasNext()) {
            when (p.nextName()) {
                "id" -> id = readId(p)
                "doc" -> doc = string(p)?.takeIf { it.isNotEmpty() }
                "page" -> page = readId(p)
                "index" -> index = number(p)?.toInt() ?: -1
                "at" -> at = numbers(p)
                "zoom" -> zoom = number(p)?.takeIf { it > 0.0 }
                "label" -> label = string(p).orEmpty()
                else -> p.skipValue()
            }
        }
        p.endObject()
        if (id == FixedId.NONE) return null
        return ItemLink(id, doc, page, index, if (at.size == 2) Pt(at[0], at[1]) else null, zoom, label)
    }

    private fun string(p: JsonPull): String? = if (p.peek() == JsonPull.Token.STRING) p.nextString() else { p.skipValue(); null }

    private fun number(p: JsonPull): Double? = if (p.peek() == JsonPull.Token.NUMBER) p.nextDouble().takeIf { it.isFinite() } else { p.skipValue(); null }

    private fun numbers(p: JsonPull): List<Double> {
        val out = ArrayList<Double>(2)
        if (p.peek() != JsonPull.Token.BEGIN_ARRAY) {
            p.skipValue()
            return out
        }
        p.beginArray()
        while (p.hasNext()) number(p)?.let { out.add(it) }
        p.endArray()
        return out
    }
}
