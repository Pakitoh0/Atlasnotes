package com.atlasnotes.core.search

import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.infinite.Waypoint
import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.Document
import com.atlasnotes.core.model.FixedId
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.ItemLink
import com.atlasnotes.core.model.Labelled
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.core.text.FlowFrame
import com.atlasnotes.core.text.TextFlow
import org.json.JSONArray
import org.json.JSONObject

enum class PieceKind { TITLE, TEXT, PDF, FORMULA }

/** Something a document says: on note page [page], or on a board at [at]. A formula's [text] is its LaTeX. */
class Piece(val kind: PieceKind, val page: Int, val text: String, val at: Pt? = null) {
    val searchable: SearchText by lazy(LazyThreadSafetyMode.PUBLICATION) { SearchText.of(text) }
}

/** A link in a document and where its first item is. */
class LinkSpot(val link: ItemLink, val page: Int, val at: Pt)

/** What the library knows of a document without opening it: what it says, where its links lead, and what a link can lead to in it. */
class DocContents(
    val board: Boolean,
    /** The fixed id of each note page, [FixedId.NONE] for one never saved with one; empty for a board. */
    val pageIds: List<Long>,
    /** The PDF page each note page shows, or -1. */
    val pdfPages: List<Int>,
    val pieces: List<Piece>,
    val links: List<LinkSpot>,
    val points: List<Waypoint> = emptyList(),
) {
    /** What page [page] is about: its first heading, else the start of the first thing it says. */
    fun titleOf(page: Int): String? {
        val here = pieces.filter { it.page == page && it.kind != PieceKind.FORMULA }
        val first = here.firstOrNull { it.kind == PieceKind.TITLE } ?: here.firstOrNull() ?: return null
        return first.searchable.text.trim().take(TITLE_LENGTH).takeIf { it.isNotEmpty() }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("board", board)
        .put("ids", JSONArray(pageIds.map { FixedId.write(it) }))
        .put("pdf", JSONArray(pdfPages))
        .put("pieces", JSONArray().apply { for (p in pieces) put(JSONObject().put("k", p.kind.name).put("p", p.page).put("t", p.text).at(p.at)) })
        .put("links", JSONArray().apply {
            for (s in links) put(
                JSONObject().put("p", s.page).at(s.at).put("id", FixedId.write(s.link.id)).put("doc", s.link.doc)
                    .put("page", FixedId.write(s.link.page)).put("index", s.link.index).put("label", s.link.label),
            )
        })
        .put("points", JSONArray().apply { for (w in points) put(JSONObject().put("n", w.name).put("x", w.cx).put("y", w.cy).put("z", w.zoom)) })

    companion object {
        private const val TITLE_LENGTH = 80

        private fun JSONObject.at(p: Pt?): JSONObject = if (p == null) this else put("x", p.x).put("y", p.y)
        private fun JSONObject.at(): Pt? = if (has("x") && has("y")) Pt(getDouble("x"), getDouble("y")) else null
        private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

        /** Throws on anything it did not write. */
        fun fromJson(o: JSONObject): DocContents {
            val ids = o.getJSONArray("ids")
            val pdf = o.getJSONArray("pdf")
            return DocContents(
                o.getBoolean("board"),
                (0 until ids.length()).map { FixedId.read(ids.getString(it)) },
                (0 until pdf.length()).map { pdf.getInt(it) },
                o.optJSONArray("pieces").objects().map { Piece(PieceKind.valueOf(it.getString("k")), it.getInt("p"), it.getString("t"), it.at()) },
                o.optJSONArray("links").objects().map {
                    // Only what a backlink shows: where on a board it leads is read from the document itself.
                    val link = ItemLink(
                        FixedId.read(it.getString("id")), if (it.has("doc")) it.getString("doc") else null,
                        FixedId.read(it.optString("page")), it.getInt("index"), label = it.optString("label"),
                    )
                    LinkSpot(link, it.getInt("p"), it.at() ?: Pt.ZERO)
                },
                o.optJSONArray("points").objects().map { Waypoint(it.getString("n"), it.getDouble("x"), it.getDouble("y"), it.getDouble("z")) },
            )
        }

        /** [doc]'s contents, its typed text laid out by [frame]; [pdfText] reads the PDF page a note page shows. */
        fun of(doc: Document, frame: FlowFrame?, pdfText: (Int) -> String? = { null }): DocContents {
            val out = ArrayList<Piece>()
            if (frame != null) {
                val pageOf = HashMap<Int, Int>()
                for ((page, line) in frame.lines) pageOf.putIfAbsent(line.paraIndex, page)
                addFlow(doc.flow, out, null) { pageOf[it] ?: 0 }
            }
            val links = ArrayList<LinkSpot>()
            for ((i, page) in doc.pages.withIndex()) {
                addItems(page.items, i, board = false, out, links)
                page.pdfPage?.let(pdfText)?.takeIf { it.isNotBlank() }?.let { out += Piece(PieceKind.PDF, i, it) }
            }
            return DocContents(false, doc.pages.map { it.fixedId }, doc.pages.map { it.pdfPage ?: -1 }, out.sortedBy { it.page }, links)
        }

        fun of(board: InfiniteDocument): DocContents {
            val out = ArrayList<Piece>()
            val links = ArrayList<LinkSpot>()
            addItems(board.items, 0, board = true, out, links)
            return DocContents(true, emptyList(), emptyList(), out, links, board.waypoints.toList())
        }

        private fun addItems(items: List<CanvasItem>, page: Int, board: Boolean, out: MutableList<Piece>, links: MutableList<LinkSpot>) {
            val seen = HashSet<Long>()
            for (item in items) {
                val at = if (board) item.bounds().center else null
                if (item is TextItem) addFlow(item.content.frozen, out, at) { page }
                (item as? ImageItem)?.latex?.let { out += Piece(PieceKind.FORMULA, page, it, at) }
                (item as? Labelled)?.label?.text?.takeIf { it.isNotBlank() }?.let { out += Piece(PieceKind.TEXT, page, it, at) }
                item.link?.let { if (seen.add(it.id)) links += LinkSpot(it, page, item.bounds().center) }
            }
        }

        private fun addFlow(flow: TextFlow, out: MutableList<Piece>, at: Pt?, pageOf: (Int) -> Int) {
            for ((i, para) in flow.paragraphs.withIndex()) {
                val page = pageOf(i)
                val text = para.runs.filter { !it.style.math }.joinToString("") { it.text }
                if (text.isNotBlank()) out += Piece(if (para.headingLevel > 0) PieceKind.TITLE else PieceKind.TEXT, page, text, at)
                for (run in para.runs) if (run.style.math && run.text.isNotBlank()) out += Piece(PieceKind.FORMULA, page, run.text, at)
            }
        }
    }
}

/** A piece that matches, and the line of it to show. */
class LibraryHit(val piece: Piece, val snippet: SearchSnippet)

/** Looks through what documents say, their formulas by what they are rather than how their LaTeX is spaced and braced. */
object LibrarySearch {

    /** The pieces of [doc] that match, each once however often it does. */
    fun find(doc: DocContents, query: SearchQuery): List<LibraryHit> {
        if (query.isEmpty) return emptyList()
        val formula = bare(query.text)
        return doc.pieces.mapNotNull { p ->
            val m = p.searchable.find(query)
            when {
                m.isNotEmpty() -> LibraryHit(p, SearchSnippet.of(SearchHit(p.page, SearchTarget.Pdf, p.searchable, m[0], m[1])))
                p.kind == PieceKind.FORMULA && formula.isNotEmpty() && formula in bare(p.text) -> LibraryHit(p, SearchSnippet(p.searchable.text, 0, 0))
                else -> null
            }
        }
    }

    /** LaTeX without what only spaces, sizes or groups it, so `x^2+1` finds `x^{2} + 1`. */
    internal fun bare(latex: String): String = latex.replace(SPACING, "").replace(LOOSE, "").lowercase()

    private val SPACING = Regex("""\\(left|right|displaystyle|quad|qquad)(?![a-zA-Z])|\\[,;:! ]""")
    private val LOOSE = Regex("""[\s{}$]""")
}
