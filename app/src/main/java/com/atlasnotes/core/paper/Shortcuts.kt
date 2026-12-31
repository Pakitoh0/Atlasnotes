package com.atlasnotes.core.paper

/** A command of one's own: [name] (`\norm`) stands for [body], where `#1` is what comes in its first braces. */
data class Shortcut(val name: String, val body: String) {
    val args: Int get() = SLOT.findAll(body).maxOfOrNull { it.groupValues[1].toInt() } ?: 0

    companion object {
        private val SLOT = Regex("#([1-9])")
        val NAME = Regex("""\\[A-Za-z]+""")
    }
}

/**
 * The user's own LaTeX commands. A note keeps them as typed; they are opened up on the way to the typesetter, to Word and to
 * whatever works a formula out, and a LaTeX document defines the ones it uses.
 */
object Shortcuts {
    /** Called when they change, so what was drawn with the old ones is drawn again. */
    @Volatile var changed: (() -> Unit)? = null

    @Volatile var all: List<Shortcut> = emptyList()
        set(value) {
            if (value == field) return
            field = value
            changed?.invoke()
        }

    /** [latex] with every shortcut in it opened up; as it is when they never come to an end. */
    fun expand(latex: String, list: List<Shortcut> = all): String {
        if (list.isEmpty() || '\\' !in latex) return latex
        var s = latex
        repeat(DEPTH) {
            val next = pass(s, list, open = true)
            if (next == s) return s
            if (next.length > LONGEST) return latex
            s = next
        }
        return latex
    }

    /** Whether [one], among [list], comes to an end. */
    fun ends(one: Shortcut, list: List<Shortcut>): Boolean {
        val call = one.name + "{x}".repeat(one.args)
        return expand(call, list.filter { it.name != one.name } + one) != call
    }

    /** [latex] for a document that defines them: one raised or lowered by itself needs braces there. */
    fun grouped(latex: String, list: List<Shortcut> = all): String = if (list.isEmpty()) latex else pass(latex, list, open = false)

    /** The LaTeX that defines those [texts] use, and the ones these use in turn. */
    fun definitions(texts: List<String>, list: List<Shortcut> = all): String {
        val used = LinkedHashSet<Shortcut>()
        var look = texts
        while (look.isNotEmpty()) {
            val names = look.flatMap { t -> Shortcut.NAME.findAll(t).map { it.value } }.toSet()
            look = list.filter { it.name in names && used.add(it) }.map { it.body }
        }
        // Said both ways, so one that some package already has does not stop the document.
        return list.filter { it in used }.joinToString("") {
            "\\providecommand{${it.name}}{}\n\\renewcommand{${it.name}}${if (it.args > 0) "[${it.args}]" else ""}{${it.body}}\n"
        }
    }

    private fun pass(s: String, list: List<Shortcut>, open: Boolean): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] != '\\') { out.append(s[i++]); continue }
            var end = i + 1
            while (end < s.length && isLetter(s[end])) end++
            if (end == i + 1) { out.append(s, i, minOf(i + 2, s.length)); i += 2; continue }
            val one = s.substring(i, end).let { name -> list.firstOrNull { it.name == name } }
            val args = ArrayList<String>()
            var at = end
            while (one != null && args.size < one.args) {
                val next = argument(s, at) ?: break
                args += next.first
                at = next.second
            }
            if (one == null || args.size < one.args) { out.append(s, i, end); i = end; continue }
            val raised = out.trimEnd().lastOrNull().let { it == '^' || it == '_' }
            val said = if (open) fill(one.body, args) else s.substring(i, at)
            put(out, if (raised) "{$said}" else said)
            if (open && !raised && s.getOrNull(at)?.let(::isLetter) == true && OPEN_NAME.containsMatchIn(out)) out.append(' ')
            i = at
        }
        return out.toString()
    }

    private fun fill(body: String, args: List<String>): String {
        val out = StringBuilder()
        var i = 0
        while (i < body.length) {
            val n = if (body[i] == '#') body.getOrNull(i + 1)?.digitToIntOrNull() ?: 0 else 0
            if (n > 0) {
                put(out, args[n - 1])
                i += 2
                if (body.getOrNull(i)?.let(::isLetter) == true && OPEN_NAME.containsMatchIn(out)) out.append(' ')
            } else out.append(body[i++])
        }
        return out.toString()
    }

    /** Puts [piece] in place of something: a command's name ends where the letters do, so its letters are held off one before it. */
    private fun put(out: StringBuilder, piece: String) {
        if (piece.firstOrNull()?.let(::isLetter) == true && OPEN_NAME.containsMatchIn(out)) out.append(' ')
        out.append(piece)
    }

    private val OPEN_NAME = Regex("""(?<!\\)\\[A-Za-z]+$""")
    private const val DEPTH = 12
    private const val LONGEST = 20_000

    private fun isLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'

    /** What a command takes from [from] on, without its braces, and where it ends; null when nothing is left. */
    private fun argument(s: String, from: Int): Pair<String, Int>? {
        var i = from
        while (i < s.length && s[i].isWhitespace()) i++
        if (i >= s.length || s[i] == '}') return null
        if (s[i] == '\\') {
            var end = i + 1
            while (end < s.length && isLetter(s[end])) end++
            return if (end == i + 1) s.substring(i, minOf(i + 2, s.length)) to minOf(i + 2, s.length) else s.substring(i, end) to end
        }
        if (s[i] != '{') return s[i].toString() to i + 1
        var depth = 0
        var k = i
        while (k < s.length) {
            when (s[k]) {
                '\\' -> k++
                '{' -> depth++
                '}' -> if (--depth == 0) return s.substring(i + 1, k) to k + 1
            }
            k++
        }
        return null
    }
}
