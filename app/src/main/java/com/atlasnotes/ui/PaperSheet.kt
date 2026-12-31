package com.atlasnotes.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import com.atlasnotes.core.geometry.Pt
import com.atlasnotes.core.geometry.Rect
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.pal.FontFace
import com.atlasnotes.core.pal.FontSpec
import com.atlasnotes.core.pal.TextMeasurer
import com.atlasnotes.core.paper.Numbering
import com.atlasnotes.core.paper.Paper
import com.atlasnotes.core.paper.PaperKind
import com.atlasnotes.core.paper.PartKind
import com.atlasnotes.core.text.FlowFrame
import com.atlasnotes.core.text.FlowLayout
import com.atlasnotes.core.text.FlowMargins
import com.atlasnotes.core.text.FlowPainter
import com.atlasnotes.core.text.FlowTable
import com.atlasnotes.core.text.PageBox
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TableBorders
import com.atlasnotes.core.text.TableStyle
import com.atlasnotes.core.text.TextFlow
import com.atlasnotes.platform.AndroidRenderer
import com.atlasnotes.platform.MathRendering

/**
 * A note set as a printed page: class notes with a margin, an article in two columns or a poster in three, all from the
 * same text. The columns are pages to [FlowLayout], which fills them in turn. Built and painted off the main thread.
 */
internal class PaperSheet(
    source: TextFlow,
    figures: List<Pair<ImageItem, Int>>,
    kind: PaperKind,
    private val accent: Rgba,
    private val measurer: TextMeasurer,
    layoutFor: (TextFlow) -> FlowLayout,
) {
    /** Where the block starting at paragraph [block] of the note shows on [page]. */
    class Spot(val page: Int, val rect: Rect, val block: Int)

    val width = (if (kind == PaperKind.POSTER) 297 else 210) * MM
    val height = (if (kind == PaperKind.POSTER) 210 else 297) * MM
    private val poster = kind == PaperKind.POSTER
    private val margin = (if (poster) 14 else 20) * MM
    private val count = when (kind) { PaperKind.NOTES -> 1; PaperKind.ARTICLE -> 2; PaperKind.POSTER -> 3 }
    private val gap = 8 * MM
    private val aside = if (kind == PaperKind.NOTES) 42 * MM else 0.0
    private val columnW = (width - 2 * margin - (count - 1) * gap - (if (aside > 0) aside + 6 * MM else 0.0)) / count
    private val size = when (kind) { PaperKind.NOTES -> 11.0; PaperKind.ARTICLE -> 9.5; PaperKind.POSTER -> 11.0 }

    private val numbering = Numbering.of(source)
    private val equations = java.util.IdentityHashMap<Paragraph, ArrayDeque<String>>()
    private val origin = java.util.IdentityHashMap<Paragraph, Int>()
    private val pictures = java.util.IdentityHashMap<FlowTable, ImageItem>()

    private val body = sheetFlow(size)
    private val title: FlowFrame?
    private val head: Double
    private val frame: FlowFrame

    private class Note(val frame: FlowFrame, val h: Double, val beside: Paragraph?, val block: Int)
    private class Placed(val note: Note, val page: Int, val top: Double)
    private val asides: List<Placed>

    val pages: Int
    val spots: List<Spot>

    init {
        val paras = source.paragraphs
        for (part in numbering.parts) if (part.kind == PartKind.EQUATION) equations.getOrPut(paras[part.para]) { ArrayDeque() }.addLast(part.number)
        val sections = numbering.parts.filter { it.kind == PartKind.SECTION }.associateBy { it.para }
        for ((i, p) in paras.withIndex()) {
            val depth = sections[i]?.number?.count { it == '.' }
            val points = if (depth == null) null else size * when (depth) { 0 -> 1.3; 1 -> 1.12; else -> 1.0 }
            for (run in p.runs) {
                run.style = run.style.copy(color = null, sizePt = points, face = if (run.style.code) run.style.face else null)
                if (run.style.math) run.style = run.style.copy(sizePt = fitted(run, points ?: size, p) ?: points)
            }
            // A number typed by hand is not said twice.
            sections[i]?.let { if (!p.plainText().trimStart().startsWith(it.number)) p.runs.add(0, Run(it.number + "  ", p.runs.first().style.copy(math = false, mathDisplay = false))) }
        }
        val notes = ArrayList<Note>()
        val waiting = ArrayList<Pair<List<Paragraph>, Int>>()
        fun figuresBehind(from: Int, to: Int) {
            for ((item, after) in figures) if (after in from..to) picture(item)
        }
        fun settle(beside: Paragraph?) {
            for ((text, block) in waiting) {
                val f = sheetFlow(size * 0.8).also { it.paragraphs += text }
                text.forEach { it.quote = null }
                val set = layoutFor(f).also { it.numbersOf = numbering.withoutTags() }.layout(f, listOf(PageBox(aside, height * 4)), DPI)
                notes += Note(set, set.pages[0].lines.lastOrNull()?.bottom ?: 0.0, beside, block)
            }
            waiting.clear()
        }
        figuresBehind(-1, -1)
        var last = -1
        for (b in Paper.blocks(source)) {
            // Pictures that stand behind blank lines go with what was above.
            figuresBehind(last + 1, b.first - 1)
            last = b.last
            if (b.first != numbering.title) {
                val text = paras.subList(b.first, b.last + 1).toList()
                text.forEach { origin[it] = b.first; it.breakBefore = false }
                if (aside > 0 && text[0].quote != null) {
                    waiting += text to b.first
                } else {
                    if (body.paragraphs.isNotEmpty() && !(text[0].list != com.atlasnotes.core.text.ListKind.NONE && body.paragraphs.last().list != com.atlasnotes.core.text.ListKind.NONE)) body.paragraphs += space()
                    body.paragraphs += text
                    settle(text[0])
                }
            }
            figuresBehind(b.first, b.last)
        }
        figuresBehind(last + 1, paras.size)
        settle(body.paragraphs.lastOrNull())
        if (body.paragraphs.isEmpty()) body.paragraphs += Paragraph()

        val heading = paras.getOrNull(numbering.title)?.deepCopy()?.also { p ->
            p.runs.forEach { it.style = it.style.copy(bold = true, sizePt = if (poster) 30.0 else 18.0, color = if (poster) WHITE else null) }
            if (kind == PaperKind.ARTICLE) p.align = com.atlasnotes.core.text.ParaAlign.CENTER
        }
        title = heading?.let { p ->
            val f = sheetFlow(size).also { it.paragraphs += p }
            layoutFor(f).also { it.numbersOf = numbering.withoutTags() }.layout(f, listOf(PageBox(titleW(), height)), DPI)
        }
        val titleH = title?.pages?.get(0)?.lines?.lastOrNull()?.bottom ?: 0.0
        head = if (title == null) 0.0 else titleH + (if (poster) 16 * MM else 6 * MM)

        val layout = layoutFor(body)
        layout.numbersOf = numbering.withoutTags()
        layout.accentColor = { accent }
        val full = height - 2 * margin
        var sheets = 1
        var set: FlowFrame
        while (true) {
            val boxes = List(sheets * count) { PageBox(columnW, if (it < count) full - head else full) }
            set = layout.layout(body, boxes, DPI)
            if (set.extraPagesNeeded == 0 || sheets >= MAX_SHEETS) break
            sheets = minOf(MAX_SHEETS, sheets + (set.extraPagesNeeded + count - 1) / count)
        }
        // The last sheet's columns end level, as in print: as short as they can all be.
        val used = lastSheet(set)
        if (count > 1 && set.extraPagesNeeded == 0) {
            // One taller than a whole column is cut anyway.
            val cut = cuts(set, used * count).size
            var low = 0.0
            var high = if (used == 0) full - head else full
            repeat(7) {
                val tried = (low + high) / 2
                val boxes = List((used + 1) * count) { PageBox(columnW, if (it / count == used) tried else if (it < count) full - head else full) }
                val level = whole(layout, boxes, used * count)
                // What cannot break is set even where it runs over, so the ends are looked at too.
                val fits = level.extraPagesNeeded == 0 && level.pages.drop(used * count).all { p -> p.lines.all { it.bottom <= tried } && p.tables.all { it.rect.bottom <= tried } } && cuts(level, used * count).size <= cut
                if (fits) { set = level; high = tried } else low = tried
            }
        }
        frame = set
        pages = lastSheet(set) + 1

        var floor = 0.0
        var floorPage = 0
        asides = notes.map { n ->
            var page = 0
            var top = margin + head
            for ((i, p) in set.pages.withIndex()) p.lines.firstOrNull { body.paragraphs[it.paraIndex] === n.beside }?.let { page = i / count; top = originOf(i).y + it.top }
            if (page != floorPage) { floor = 0.0; floorPage = page }
            top = maxOf(top, floor)
            floor = top + n.h + 4 * MM
            Placed(n, page, top)
        }
        spots = spots()
    }

    /** Where a column of [set] from [first] on ends inside a table or right behind its caption: the last paragraph of each. */
    private fun cuts(set: FlowFrame, first: Int): List<Int> = (first until set.pages.lastIndex).mapNotNull { i ->
        val end = set.pages[i].lines.maxOfOrNull { it.paraIndex } ?: return@mapNotNull null
        val table = body.paragraphs.getOrNull(set.pages[i + 1].lines.minOfOrNull { it.paraIndex } ?: -1)?.table
        val last = body.paragraphs[end]
        end.takeIf { table != null && (last.table === table || Numbering.named(last)?.first == PartKind.TABLE) }
    }

    /** The text set in [boxes], a table that would be cut between the columns from [first] on moved whole to the next, its caption with it. */
    private fun whole(layout: FlowLayout, boxes: List<PageBox>, first: Int): FlowFrame {
        val paras = body.paragraphs
        val moved = ArrayList<Paragraph>()
        var set = layout.layout(body, boxes, DPI)
        while (true) {
            val at = cuts(set, first).firstNotNullOfOrNull { end ->
                // A table takes no break itself: the caption or the gap above it does.
                paras[(end downTo 0).firstOrNull { paras[it].table == null } ?: 0].takeIf { !it.breakBefore && it.table == null }
            } ?: break
            at.breakBefore = true
            moved += at
            set = layout.layout(body, boxes, DPI)
        }
        moved.forEach { it.breakBefore = false }
        return set
    }

    private fun lastSheet(set: FlowFrame) = set.pages.indexOfLast { it.lines.isNotEmpty() || it.tables.isNotEmpty() }.coerceAtLeast(0) / count

    private fun titleW() = if (poster) width - 2 * margin else if (count == 1) columnW else width - 2 * margin

    private fun originOf(column: Int): Pt {
        val c = column % count
        return Pt(margin + c * (columnW + gap), margin + if (column < count) head else 0.0)
    }

    /** The size at which a formula too wide for its column fits it, its number beside it; null when it fits as it is. */
    private fun fitted(run: Run, points: Double, p: Paragraph): Double? {
        // A number by itself always fits.
        if (Numbering.LABEL.matches(run.text.trim())) return null
        val room = (if (p.quote != null && aside > 0) aside else columnW) - if (run.style.mathDisplay) 11 * MM else 0.0
        val box = MathRendering.Blocking.measure(numbering.withoutTags().resolve(run.text), points, run.style.mathDisplay) ?: return null
        return if (p.table != null || box.width <= room) null else (points * room / box.width).coerceAtLeast(4.0)
    }

    private fun space() = Paragraph(mutableListOf(Run(" ", com.atlasnotes.core.text.CharStyle(sizePt = size * 0.45))))

    /** A picture holds its place in the column as a table of one empty cell as tall as it. */
    private fun picture(item: ImageItem) {
        val b = item.bounds()
        if (b.w <= 0 || b.h <= 0) return
        val h = minOf(columnW * b.h / b.w, (height - 2 * margin) * 0.4)
        val table = FlowTable(listOf(1.0), listOf(h / (DPI / 72.0)), TableStyle(paddingPt = 0.0, borders = TableBorders.NONE))
        pictures[table] = item
        body.paragraphs += Paragraph(table = table, cellStart = true)
        body.paragraphs += space()
    }

    private fun spots(): List<Spot> {
        val out = ArrayList<Spot>()
        for ((i, p) in frame.pages.withIndex()) {
            val at = originOf(i)
            for ((block, lines) in p.lines.groupBy { origin[body.paragraphs[it.paraIndex]] }) {
                if (block == null) continue
                val top = lines.minOf { it.top }
                out += Spot(i / count, Rect(at.x, at.y + top, columnW, lines.maxOf { it.bottom } - top), block)
            }
        }
        for (a in asides) out += Spot(a.page, Rect(width - margin - aside, a.top, aside, a.note.h), a.note.block)
        return out
    }

    /** Page [page] as a picture [pixels] across. */
    fun paint(page: Int, pixels: Int): Bitmap {
        val scale = pixels / width
        val bitmap = Bitmap.createBitmap(pixels, (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        val r = AndroidRenderer(Canvas(bitmap))
        r.scale(scale, scale)
        if (page == 0 && title != null) {
            if (poster) r.fillRect(Rect(0.0, 0.0, width, margin + head - 8 * MM), accent)
            r.save()
            r.translate(margin, margin)
            FlowPainter.paintPage(r, title, 0, Rect(0.0, 0.0, width, height))
            r.restore()
        }
        for (i in page * count until minOf((page + 1) * count, frame.pages.size)) {
            val at = originOf(i)
            r.save()
            r.translate(at.x, at.y)
            FlowPainter.paintPage(r, frame, i, Rect(0.0, 0.0, columnW, height))
            for (line in frame.pages[i].lines) numbers(r, line)
            for (t in frame.pages[i].tables) pictures[t.table]?.let { picture(r, it, t.rect) }
            r.restore()
        }
        for (a in asides) if (a.page == page) {
            r.save()
            r.translate(width - margin - aside, a.top)
            FlowPainter.paintPage(r, a.note.frame, 0, Rect(0.0, 0.0, aside, height * 4))
            r.restore()
        }
        return bitmap
    }

    private fun numbers(r: AndroidRenderer, line: com.atlasnotes.core.text.PlacedLine) {
        val para = body.paragraphs[line.paraIndex]
        val all = equations[para] ?: return
        // Which of the paragraph's equations this line holds: one line may have several, and another line the next.
        val before = para.runs.fold(0 to 0) { (at, n), run -> (at + run.text.length) to if (at < line.startChar && run.style.mathDisplay) n + 1 else n }.second
        val here = line.segs.count { it.math && it.style.mathDisplay }
        val label = (before until before + here).mapNotNull(all::getOrNull).joinToString(" ") { "($it)" }
        if (label.isEmpty()) return
        val font = FontSpec(size, FontFace.SERIF)
        r.drawTextRun(label, columnW - measurer.advances(label, font).sum(), line.baseline, font, INK)
    }

    private fun picture(r: AndroidRenderer, item: ImageItem, room: Rect) {
        val b = item.bounds()
        val k = minOf(room.w / b.w, room.h / b.h)
        r.save()
        r.translate(room.left + (room.w - b.w * k) / 2, room.top)
        r.scale(k, k)
        r.translate(-b.left, -b.top)
        item.paint(r)
        r.restore()
    }

    private companion object {
        const val DPI = 150
        const val MM = DPI / 25.4
        const val MAX_SHEETS = 60
        val INK = Rgba(28, 28, 28)
        val WHITE = Rgba(255, 255, 255)

        fun sheetFlow(size: Double) = TextFlow().also {
            it.margins = FlowMargins(0.0, 0.0, 0.0, 0.0)
            it.defaultFace = FontFace.SERIF
            it.defaultSizePt = size
            it.defaultColor = INK
        }
    }
}
