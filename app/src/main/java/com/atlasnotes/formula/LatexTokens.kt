package com.atlasnotes.formula

import org.json.JSONObject

/**
 * TexTeller's byte-level BPE vocabulary, read from its `tokenizer.json`, for turning the ids the
 * decoder picks back into LaTeX. Only decoding is needed: the model is never fed text.
 */
class LatexTokens(private val tokens: Array<String?>, private val special: Set<Int>) {

    /** The LaTeX that [ids] spell, special tokens dropped and the display brackets the model adds removed. */
    fun decode(ids: List<Int>): String {
        val bytes = java.io.ByteArrayOutputStream()
        for (id in ids) {
            if (id in special) continue
            val token = tokens.getOrNull(id) ?: continue
            for (ch in token) {
                val b = UNICODE_TO_BYTE[ch]
                if (b != null) bytes.write(b) else bytes.write(ch.toString().toByteArray(Charsets.UTF_8))
            }
        }
        return unwrap(bytes.toString(Charsets.UTF_8.name()).trim())
    }

    companion object {
        const val BOS = 0
        const val EOS = 2

        fun fromJson(json: String): LatexTokens {
            val root = JSONObject(json)
            val vocab = root.getJSONObject("model").getJSONObject("vocab")
            val added = root.optJSONArray("added_tokens")
            var size = 0
            for (k in vocab.keys()) size = maxOf(size, vocab.getInt(k) + 1)
            if (added != null) for (i in 0 until added.length()) size = maxOf(size, added.getJSONObject(i).getInt("id") + 1)
            val tokens = arrayOfNulls<String>(size)
            for (k in vocab.keys()) tokens[vocab.getInt(k)] = k
            val special = HashSet<Int>()
            if (added != null) for (i in 0 until added.length()) {
                val t = added.getJSONObject(i)
                tokens[t.getInt("id")] = t.getString("content")
                if (t.optBoolean("special")) special += t.getInt("id")
            }
            return LatexTokens(tokens, special)
        }

        /** The model writes display maths as `\[ … \]`; the bare formula is what gets edited and inserted. */
        internal fun unwrap(latex: String): String {
            var s = latex
            if (s.startsWith("\\[") && s.endsWith("\\]")) s = s.substring(2, s.length - 2)
            else if (s.startsWith("$$") && s.endsWith("$$") && s.length >= 4) s = s.substring(2, s.length - 2)
            return s.trim()
        }

        /** GPT-2's map from bytes to printable characters, inverted: how byte-level BPE stores raw bytes. */
        private val UNICODE_TO_BYTE: Map<Char, Int> = run {
            val printable = (('!'.code..'~'.code) + ('¡'.code..'¬'.code) + ('®'.code..'ÿ'.code)).toMutableList()
            val chars = printable.toMutableList()
            var n = 0
            for (b in 0..255) if (b !in printable) { printable += b; chars += 256 + n; n++ }
            printable.indices.associate { chars[it].toChar() to printable[it] }
        }
    }
}
