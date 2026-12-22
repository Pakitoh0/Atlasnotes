package com.atlasnotes.format

/** Elements open inside each other that no real note, drawing or markup file comes near. */
private const val MAX_XML_DEPTH = 256

/**
 * Whether [bytes] nests elements past [MAX_XML_DEPTH]. Asked before the DOM parser runs, because
 * Android's builds the tree by recursion: a damaged or hostile file would exhaust the stack there,
 * before any limit in the readers. Zero bytes are passed over, so UTF-16 is counted too.
 */
internal fun xmlTooDeep(bytes: ByteArray): Boolean {
    val n = bytes.size
    var i = 0
    var depth = 0
    fun next(): Char {
        while (i < n && bytes[i] == 0.toByte()) i++
        return if (i < n) (bytes[i++].toInt() and 0xFF).toChar() else END
    }
    /** Runs past the next [mark], which closes a comment, a CDATA section or an instruction. */
    fun skipPast(mark: String) {
        var matched = 0
        while (matched < mark.length) {
            val c = next()
            if (c == END) return
            matched = when {
                c == mark[matched] -> matched + 1
                // "--->" and "]]]>" still end theirs: a repeat of the first sign keeps the match alive.
                c == mark[0] -> matched.coerceAtLeast(1)
                else -> 0
            }
        }
    }
    while (true) {
        var c = next()
        if (c == END) return false
        if (c != '<') continue
        c = next()
        when (c) {
            '/' -> depth--
            '?' -> skipPast("?>")
            '!' -> when (next()) {
                '-' -> { next(); skipPast("-->") }
                '[' -> skipPast("]]>")
                else -> Unit
            }
            else -> {
                var quote = END
                var last = c
                while (c != END && (quote != END || c != '>')) {
                    if (quote != END) { if (c == quote) quote = END } else if (c == '"' || c == '\'') quote = c
                    last = c
                    c = next()
                }
                if (last != '/' && ++depth > MAX_XML_DEPTH) return true
            }
        }
    }
}

/** No byte left; also "outside quotes". Not a character a byte can hold. */
private const val END = '\uFFFF'
