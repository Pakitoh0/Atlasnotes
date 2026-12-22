package com.atlasnotes.format

import com.atlasnotes.core.FakeImageCodec
import com.atlasnotes.core.FakeTextMeasurer
import com.atlasnotes.core.model.Page
import com.atlasnotes.core.model.PageSize
import com.atlasnotes.core.model.Orientation
import com.atlasnotes.core.text.MarkdownParser
import com.atlasnotes.core.text.TextFlow
import com.atlasnotes.core.vector.PathFlattener
import com.atlasnotes.core.geometry.Pt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Un archivo dañado o preparado no puede agotar la pila, la memoria ni dejar restos en el disco. */
class ReaderLimitsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val notes = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
    private val canvases = CanvasCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun nested(open: String, inside: String, close: String, depth: Int = DEEP) =
        open.repeat(depth) + inside + close.repeat(depth)

    private fun bundle(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            for ((name, data) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
    }.toByteArray()

    private fun flowOf(body: String) = TextFlow().also {
        FlowXml.readInto(it, "<doc><body>$body</body></doc>".toByteArray())
    }

    // --- profundidad ---

    @Test fun aDeepUnknownJsonValueIsSkipped() {
        val p = JsonPull(StringReader("{\"x\":" + nested("[", "", "]") + ",\"y\":" + nested("{\"a\":", "1", "}") + ",\"z\":7}"))
        p.beginObject()
        p.nextName(); p.skipValue()
        p.nextName(); p.skipValue()
        assertEquals("z", p.nextName())
        assertEquals(7, p.nextInt())
        p.endObject()
    }

    @Test fun skippingANameTakesItsValueToo() {
        val p = JsonPull(StringReader("{\"a\":[1,{\"b\":2}],\"c\":3}"))
        p.beginObject()
        p.skipValue()
        assertEquals("c", p.nextName())
        assertEquals(3, p.nextInt())
    }

    @Test fun xmlDepthCountsOnlyOpenElements() {
        assertFalse(xmlTooDeep(("<a>" + "<b/><b x=\"/>\"></b>".repeat(5000) + "</a>").toByteArray()))
        assertFalse(xmlTooDeep(("<a><!--" + "<b>".repeat(5000) + "--><![CDATA[" + "<b>".repeat(5000) + "]]></a>").toByteArray()))
        assertTrue(xmlTooDeep(nested("<b>", "", "</b>").toByteArray()))
        assertTrue(xmlTooDeep(nested("<b>", "", "</b>").toByteArray(Charsets.UTF_16)))
    }

    @Test fun aDeepFlowIsLeftUnread() {
        assertTrue(flowOf(nested("<span>", "x", "</span>")).paragraphs.all { it.plainText().isEmpty() })
    }

    @Test fun aNoteWhoseTextIsTooDeepIsRefusedRatherThanOpenedEmpty() {
        val flow = "<doc><body><p>" + nested("<span>", "x", "</span>") + "</p></body></doc>"
        val note = bundle("manifest.json" to MANIFEST, FlowXml.ENTRY_NAME to flow.toByteArray())
        assertThrows(XNoteFormatException::class.java) { notes.read(ByteArrayInputStream(note)) }
    }

    @Test fun aDeepSvgIsNotDrawn() {
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\">" + nested("<g>", "<rect width=\"1\" height=\"1\"/>", "</g>") + "</svg>"
        assertTrue(SvgReader.parse(svg.toByteArray()).isEmpty)
    }

    @Test fun deepMarkupsAreLeftUnread() {
        val page = Page.blank(PageSize.A4, Orientation.PORTRAIT, 150)
        MarkupsXfdf.readInto(listOf(page), nested("<annots>", "", "</annots>").toByteArray())
        assertTrue(page.markups.isEmpty())
    }

    @Test fun deepMarkdownKeepsItsText() {
        val quotes = MarkdownParser.parse(">".repeat(DEEP) + " hola")
        assertTrue(quotes.joinToString("") { it.plainText() }.contains("hola"))
        val marks = MarkdownParser.parse("*a **b ".repeat(DEEP) + "hola" + "** *".repeat(DEEP))
        assertTrue(marks.joinToString("") { it.plainText() }.contains("hola"))
    }

    @Test fun decimatingALongSpiralDoesNotRecurse() {
        // Cada punto se aparta más que el anterior: el peor reparto posible para el corte por la mitad.
        val pts = List(6000) { Pt(it.toDouble(), if (it % 2 == 0) 0.0 else it.toDouble()) }
        assertEquals(pts, PathFlattener.decimate(pts, 0.01))
    }

    // --- tamaño y espacios ---

    @Test fun repeatedSpacesAreCappedAcrossTheWholeText() {
        val text = flowOf("<p>a<s c=\"2000000000\"/><s c=\"2000000000\"/>b</p>").paragraphs.single().plainText()
        assertTrue(text.startsWith("a ") && text.endsWith(" b"))
        assertTrue(text.length < 2_000_000)
    }

    @Test fun aNegativeSpaceCountIsIgnored() {
        assertEquals("ab", flowOf("<p>a<s c=\"-5\"/>b</p>").paragraphs.single().plainText())
    }

    @Test fun ordinarySpacesSurvive() {
        assertEquals("a" + " ".repeat(5000) + "b", flowOf("<p>a<s c=\"5000\"/>b</p>").paragraphs.single().plainText())
    }

    @Test fun aNoteWithAnEnormousTextIsRefused() {
        val note = bundle("manifest.json" to MANIFEST, FlowXml.ENTRY_NAME to ByteArray(FlowXml.MAX_BYTES + 1) { ' '.code.toByte() })
        assertThrows(XNoteFormatException::class.java) { notes.read(ByteArrayInputStream(note)) }
    }

    // --- restos de una apertura fallida ---

    private val asset = ByteArray(2000) { it.toByte() }

    private fun dir(name: String): File = tmp.newFolder(name)

    @Test fun aNoteThatFailsToOpenLeavesNoTemporaryFiles() {
        val pdfs = dir("pdf")
        val images = dir("img")
        val assets = arrayOf(
            "assets/source.pdf" to asset, "assets/image-0.png" to asset,
            "assets/audio-0.m4a" to asset, "manifest.json" to "{\"format\":\"otra\"}".toByteArray(),
        )
        assertThrows(XNoteFormatException::class.java) { notes.read(ByteArrayInputStream(bundle(*assets)), pdfs, images) }
        assertEquals(emptyList<File>(), pdfs.listFiles()!!.toList() + images.listFiles()!!.toList())
    }

    @Test fun aNoteCutInTheMiddleOfAnAssetLeavesNoTemporaryFiles() {
        val pdfs = dir("pdf")
        val images = dir("img")
        val random = ByteArray(200_000).also { java.util.Random(1).nextBytes(it) }
        val whole = bundle("manifest.json" to MANIFEST, "assets/image-0.png" to asset, "assets/source.pdf" to random)
        assertThrows(Exception::class.java) { notes.read(ByteArrayInputStream(whole.copyOf(whole.size / 2)), pdfs, images) }
        assertEquals(emptyList<File>(), pdfs.listFiles()!!.toList() + images.listFiles()!!.toList())
    }

    @Test fun aCanvasThatFailsToOpenLeavesNoTemporaryFiles() {
        val images = dir("img")
        val broken = bundle("assets/image-0.png" to asset, "assets/audio-0.m4a" to asset, "manifest.json" to "{".toByteArray())
        assertThrows(Exception::class.java) { canvases.read(ByteArrayInputStream(broken), images) }
        assertEquals(emptyList<File>(), images.listFiles()!!.toList())
    }

    private companion object {
        const val DEEP = 60_000
        val MANIFEST = "{\"format\":\"xnote\",\"version\":1,\"pages\":[]}".toByteArray()
    }
}
