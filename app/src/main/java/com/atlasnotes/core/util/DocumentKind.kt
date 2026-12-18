package com.atlasnotes.core.util

/**
 * The document types the app stores, and the file extension each uses.
 *
 * The extension is spelled once here rather than at the two dozen sites that used to hard-code
 * `.xnote`. That matters now there are two: every place that lists, names, renames or opens a file
 * has to agree on which extensions are documents, and a place that forgets one silently hides the
 * user's files from the explorer.
 */
enum class DocumentKind(val extension: String, private val legacy: List<String> = emptyList()) {
    /** The paged notebook. `.xnote` is the name XNotes gave it: still read, no longer written. */
    NOTE("atlas", listOf("xnote")),

    /** The infinite canvas. `.xcanvas` is still read, no longer written. */
    CANVAS("atlascanvas", listOf("xcanvas")),

    /** A PDF: a paged notebook too, one that keeps its note inside it once it has been written on. */
    PDF("pdf"),
    ;

    /** The extension with its dot, as it appears at the end of a file name. New files get this one. */
    val suffix: String get() = ".$extension"

    /** Every extension with its dot that names this kind, the current one first. */
    fun suffixes(): List<String> = (listOf(extension) + legacy).map { ".$it" }

    /** The extension [name] ends in for this kind, or null when it ends in none of them. */
    private fun suffixOf(name: String): String? = suffixes().firstOrNull { name.endsWith(it, ignoreCase = true) }

    /** Whether [name] ends in this kind's extension, the current one or an older one. */
    fun accepts(name: String): Boolean = suffixOf(name) != null

    companion object {
        /** The kind [name] denotes, or null when it is not a document at all. */
        fun ofName(name: String): DocumentKind? =
            entries.firstOrNull { it.accepts(name) }

        fun isDocument(name: String): Boolean = ofName(name) != null

        /** [name] without its document extension, or unchanged when it has none. */
        fun stripSuffix(name: String): String {
            val suffix = ofName(name)?.suffixOf(name) ?: return name
            return name.dropLast(suffix.length)
        }

        /** [name] with [kind]'s extension, added only if it is not already the right one. */
        fun withSuffix(name: String, kind: DocumentKind): String =
            if (kind.accepts(name)) name else "$name${kind.suffix}"
    }
}
