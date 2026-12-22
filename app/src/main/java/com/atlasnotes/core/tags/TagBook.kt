package com.atlasnotes.core.tags

import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.util.DocKeys
import org.json.JSONArray
import org.json.JSONObject

/** The drawings a tag can carry; [id] is what the file keeps. */
enum class TagIcon(val id: String) {
    STAR("star"), TAG("tag"), PIN("pin"), SIGMA("sigma"), NOTE("note"), LINK("link");

    companion object {
        fun fromId(id: String?): TagIcon = entries.firstOrNull { it.id == id } ?: TAG
    }
}

data class Tag(val id: String, val name: String, val color: Rgba, val icon: TagIcon = TagIcon.TAG)

/**
 * The library's tags and what carries them: [marks] maps a document's path under the top folder to the ids of its
 * tags. What goes to Trash keeps its marks, since Trash is a folder under the top one too and the path follows it there.
 */
data class TagBook(val tags: List<Tag> = emptyList(), val marks: Map<String, List<String>> = emptyMap()) {

    fun of(path: String?): List<Tag> = path?.let { marks[it] }.orEmpty().mapNotNull { id -> tags.firstOrNull { it.id == id } }

    fun has(path: String?, tagId: String): Boolean = path != null && marks[path]?.contains(tagId) == true

    /** Another tag than [exceptId] already goes by [name], whatever its case. */
    fun isTaken(name: String, exceptId: String? = null): Boolean = tags.any { it.id != exceptId && it.name.equals(name.trim(), ignoreCase = true) }

    /** Adds [tag], or puts it in the place of the one with its id. */
    fun put(tag: Tag): TagBook =
        if (tags.any { it.id == tag.id }) copy(tags = tags.map { if (it.id == tag.id) tag else it }) else copy(tags = tags + tag)

    fun remove(tagId: String): TagBook =
        TagBook(tags.filter { it.id != tagId }, marks.mapValues { (_, ids) -> ids - tagId }.filterValues { it.isNotEmpty() })

    /** Puts tag [tagId] on every one of [paths], or takes it off. */
    fun mark(paths: Collection<String>, tagId: String, on: Boolean): TagBook {
        val next = LinkedHashMap(marks)
        for (p in paths) {
            val ids = next[p].orEmpty() - tagId
            val now = if (on) ids + tagId else ids
            if (now.isEmpty()) next.remove(p) else next[p] = now
        }
        return copy(marks = next)
    }

    /** The marks following what went from [from] to [to], a document or a folder and all in it; whatever was at [to] before is gone. */
    fun moved(from: String, to: String): TagBook =
        if (marks.keys.none { DocKeys.within(it, from) }) this
        else copy(marks = marks.filterKeys { !DocKeys.within(it, to) || DocKeys.within(it, from) }.mapKeys { (p, _) -> DocKeys.moved(p, from, to) ?: p })

    /** Without the marks of [path] and of all beneath it, once it is deleted for good. */
    fun without(path: String): TagBook =
        if (marks.keys.none { DocKeys.within(it, path) }) this else copy(marks = marks.filterKeys { !DocKeys.within(it, path) })

    /**
     * This book with the tags of [other] and their marks, whose paths [place] puts where the documents now are. A tag that
     * is here already, by its id or else by its name, is the one here.
     */
    fun merged(other: TagBook, place: (String) -> String?): TagBook {
        var book = this
        val here = HashMap<String, String>()
        for (t in other.tags) {
            val same = book.tags.firstOrNull { it.id == t.id } ?: book.tags.firstOrNull { it.name.equals(t.name, ignoreCase = true) }
            if (same == null) book = book.put(t)
            here[t.id] = same?.id ?: t.id
        }
        for ((path, ids) in other.marks) {
            val to = place(path) ?: continue
            ids.mapNotNull { here[it] }.forEach { book = book.mark(listOf(to), it, on = true) }
        }
        return book
    }

    /** This book with only what [paths] carry, each under its new name there, for a backup. */
    fun only(paths: Map<String, String>): TagBook {
        val kept = paths.mapNotNull { (from, to) -> marks[from]?.let { to to it } }.toMap()
        val used = kept.values.flatten().toSet()
        return TagBook(tags.filter { it.id in used }, kept)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("version", 1)
        .put("tags", JSONArray().apply {
            for (t in tags) put(JSONObject().put("id", t.id).put("name", t.name).put("color", Rgba.toHex(t.color)).put("icon", t.icon.id))
        })
        .put("marks", JSONObject().apply { for ((p, ids) in marks) put(p, JSONArray(ids)) })

    companion object {
        val EMPTY = TagBook()

        /** The seven colours a tag is offered in. */
        val COLORS: List<Rgba> = listOf("#e3262b", "#e07a1f", "#f2c230", "#1e8a45", "#0e8a8a", "#2f66dc", "#5b3fd6").map { Rgba.fromHex(it)!! }

        /** The book [o] holds; a tag or mark that does not read is left out, and so is a mark of no known tag. */
        fun fromJson(o: JSONObject?): TagBook {
            if (o == null) return EMPTY
            val tags = ArrayList<Tag>()
            val list = o.optJSONArray("tags") ?: JSONArray()
            for (i in 0 until list.length()) {
                val t = list.optJSONObject(i) ?: continue
                val id = t.optString("id")
                val name = t.optString("name").trim()
                if (id.isEmpty() || name.isEmpty() || tags.any { it.id == id }) continue
                tags += Tag(id, name, Rgba.fromHex(t.optString("color")) ?: COLORS.first(), TagIcon.fromId(t.optString("icon")))
            }
            val known = tags.mapTo(HashSet()) { it.id }
            val marks = LinkedHashMap<String, List<String>>()
            val byPath = o.optJSONObject("marks") ?: JSONObject()
            for (path in byPath.keys()) {
                val ids = byPath.optJSONArray(path) ?: continue
                val kept = (0 until ids.length()).map { ids.optString(it) }.filter { it in known }.distinct()
                if (kept.isNotEmpty()) marks[path] = kept
            }
            return TagBook(tags, marks)
        }
    }
}
