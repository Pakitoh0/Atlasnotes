package com.atlasnotes.ui

import com.atlasnotes.core.model.CanvasItem
import com.atlasnotes.core.model.ConnectorItem
import com.atlasnotes.core.model.ImageItem
import com.atlasnotes.core.model.Labelled
import com.atlasnotes.core.model.ShapeItem
import com.atlasnotes.core.model.TextItem
import com.atlasnotes.core.paper.Paper
import com.atlasnotes.core.text.FlowTable
import com.atlasnotes.core.text.Paragraph
import com.atlasnotes.core.text.Run
import com.atlasnotes.core.text.TextFlow

/** What a board says, top to bottom and left to right, as a text of its own, and its pictures by the paragraph before them. Handwriting is not in it. */
internal fun boardFlow(items: List<CanvasItem>): Pair<TextFlow, List<Pair<ImageItem, Int>>> {
    val flow = TextFlow()
    val figures = ArrayList<Pair<ImageItem, Int>>()
    val grids = items.filter { it.group != null }.groupBy { it.group }.values.mapNotNull(CanvasCards::gridOf)
    val cells = grids.flatten().flatten().toHashSet<CanvasItem>()
    val pieces = items.filter { it !in cells && it !is ConnectorItem }.map { it.bounds() to it as Any } + grids.map { it[0][0].bounds() to it as Any }
    for ((_, piece) in pieces.sortedWith(compareBy({ it.first.top }, { it.first.left }))) when (piece) {
        is TextItem -> flow.paragraphs += piece.content.frozen.deepCopy().paragraphs
        is ImageItem -> piece.latex.let { if (it != null) flow.paragraphs += Paper.codeOf(it) ?: listOf(Paper.display(it)) else figures += piece to flow.paragraphs.lastIndex }
        is Labelled -> piece.label?.text?.takeIf { it.isNotBlank() }?.let { t -> t.split('\n').mapTo(flow.paragraphs) { Paragraph(mutableListOf(Run(it))) } }
        is List<*> -> {
            @Suppress("UNCHECKED_CAST") val grid = piece as List<List<ShapeItem>>
            val table = FlowTable(List(grid[0].size) { 1.0 / grid[0].size })
            for (cell in grid.flatten()) {
                val text = cell.label?.text.orEmpty()
                flow.paragraphs += Paragraph(if (text.isEmpty()) mutableListOf() else mutableListOf(Run(text)), table = table, cellStart = true)
            }
            flow.paragraphs += Paragraph()
        }
    }
    return flow to figures
}
