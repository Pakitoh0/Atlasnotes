package com.atlasnotes.core.links

import com.atlasnotes.core.util.DocKeys
import org.json.JSONObject

/**
 * The documents links lead to: an id for good, which the links carry, to the document's path under the top folder. Only the
 * path changes when one is renamed or moved, Trash included, so no note that links to it has to be rewritten.
 */
data class LinkBook(val docs: Map<String, String> = emptyMap()) {

    fun idOf(path: String): String? = docs.entries.firstOrNull { it.value == path }?.key

    fun pathOf(id: String): String? = docs[id]

    /** This book with an id for the document at [path], [fresh] when it had none. */
    fun naming(path: String, fresh: String): LinkBook = if (idOf(path) != null) this else LinkBook(docs + (fresh to path))

    /** Following what went from [from] to [to], a document or a folder and all in it; whatever was at [to] before is gone. */
    fun moved(from: String, to: String): LinkBook =
        if (docs.values.none { DocKeys.within(it, from) }) this
        else LinkBook(docs.filterValues { !DocKeys.within(it, to) || DocKeys.within(it, from) }.mapValues { (_, p) -> DocKeys.moved(p, from, to) ?: p })

    /** Without [path] and all beneath it, once deleted for good. */
    fun without(path: String): LinkBook = if (docs.values.none { DocKeys.within(it, path) }) this else LinkBook(docs.filterValues { !DocKeys.within(it, path) })

    /** This book with the documents of [other] it lacks, whose paths [place] puts where they now are. One still here keeps its place: links go on to the original. */
    fun merged(other: LinkBook, place: (String) -> String?): LinkBook =
        LinkBook(other.docs.mapNotNull { (id, path) -> place(path)?.let { id to it } }.toMap() + docs)

    /** This book with only the documents in [paths], each under its new name there, for a backup. */
    fun only(paths: Map<String, String>): LinkBook = LinkBook(docs.mapNotNull { (id, path) -> paths[path]?.let { id to it } }.toMap())

    fun toJson(): JSONObject = JSONObject().put("version", 1).put("docs", JSONObject().apply { for ((id, p) in docs) put(id, p) })

    companion object {
        val EMPTY = LinkBook()

        fun fromJson(o: JSONObject?): LinkBook {
            val docs = o?.optJSONObject("docs") ?: return EMPTY
            return LinkBook(docs.keys().asSequence().map { it to docs.optString(it) }.filter { it.first.isNotEmpty() && it.second.isNotEmpty() }.toMap())
        }
    }
}
