package app.notetaking.data.pdf

import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File

internal fun openPdf(path: String): PDDocument = PDDocument.load(File(path), MemoryUsageSetting.setupTempFileOnly())
internal fun newPdf() = PDDocument(MemoryUsageSetting.setupTempFileOnly())

/** Fonts, pictures and original pages of the file that is being written. Each is stored once, however often it is used. */
internal class PdfBoxParts(private val doc: PDDocument, private val fonts: (bold: Boolean, italic: Boolean) -> ByteArray, private val fallbacks: List<File>, private val asPng: (String) -> ByteArray) : PdfParts, AutoCloseable {
    private val layers = LayerUtility(doc)
    private val sources = HashMap<String, PDDocument>()
    private val forms = HashMap<Pair<String, Int>, PDFormXObject>(); private val images = HashMap<String, PDImageXObject>()
    private val loaded = HashMap<Any, PDFont?>()
    private var resources = PDResources(); private val fontNames = HashMap<String, PDFont>()

    fun begin() { resources = PDResources(); fontNames.clear() }

    fun add(width: Float, height: Float, content: ByteArray) {
        val page = PDPage(PDRectangle(width, height)); page.resources = resources
        page.setContents(PDStream(doc, content.inputStream(), COSName.FLATE_DECODE)); doc.addPage(page)
    }

    override fun slide(path: String, index: Int): PdfSlide {
        val f = forms.getOrPut(path to index) { layers.importPageAsForm(sources.getOrPut(path) { openPdf(path) }, index) }
        // Where the page ends up after the library has turned it and moved its crop box.
        val b = f.bBox; val m = f.matrix
        val corners = listOf(b.lowerLeftX to b.lowerLeftY, b.upperRightX to b.lowerLeftY, b.lowerLeftX to b.upperRightY, b.upperRightX to b.upperRightY).map { (x, y) -> m.transformPoint(x, y) }
        val x0 = corners.minOf { it.x.toFloat() }; val y0 = corners.minOf { it.y.toFloat() }
        return PdfSlide(resources.add(f).name, x0, y0, corners.maxOf { it.x.toFloat() } - x0, corners.maxOf { it.y.toFloat() } - y0)
    }

    override fun picture(path: String): String = resources.add(images.getOrPut(path) {
        val f = File(path); val head = f.inputStream().use { it.readNBytes(12) }
        val jpeg = head.size > 2 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte()
        // Photos stay exactly as they are. Everything else, and photos that a camera has stored sideways, are converted.
        if (jpeg && Exif.isUpright(f)) f.inputStream().use { com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromStream(doc, it) }
        else PDImageXObject.createFromByteArray(doc, asPng(path), "picture")
    }).name

    private fun font(key: Any, load: () -> PDFont?) = loaded.getOrPut(key) { load()?.also(::register) }
    /** Only its own page writer tells the library that a font has to be reduced to the used letters when saving. */
    private fun register(f: PDFont) = PDPageContentStream(doc, PDPage()).use { it.beginText(); it.setFont(f, 1f); it.endText() }
    private fun own(bold: Boolean, italic: Boolean) = font(bold to italic) { fonts(bold, italic).inputStream().use { PDType0Font.load(doc, it, true) } }!!
    private fun other(i: Int) = font(i) { try { PDType0Font.load(doc, fallbacks[i]) } catch (e: java.io.IOException) { null } }
    private fun PDFont.has(s: String) = try { encode(s); true } catch (e: IllegalArgumentException) { false } catch (e: java.io.IOException) { false }

    override fun encode(text: String, bold: Boolean, italic: Boolean): List<Pair<String, ByteArray>> {
        val out = ArrayList<Pair<PDFont, StringBuilder>>(); val own = own(bold, italic)
        var i = 0
        while (i < text.length) {
            val s = String(Character.toChars(text.codePointAt(i))); i += s.length
            // Greek letters and symbols that the app's own font does not have come from a font of the system.
            val f = if (own.has(s)) own else fallbacks.indices.firstNotNullOfOrNull { k -> other(k)?.takeIf { it.has(s) } }
            val (font, letter) = if (f != null) f to s else own to "?"
            // The file only gets the letters that are used, and has to know them to make the text selectable.
            if (font.willBeSubset()) font.addToSubset(letter.codePointAt(0))
            if (out.lastOrNull()?.first === font) out.last().second.append(letter) else out += font to StringBuilder(letter)
        }
        return out.map { (f, s) -> val name = resources.add(f).name; fontNames[name] = f; name to f.encode(s.toString()) }
    }

    override fun widthOf(font: String, letters: ByteArray): Float {
        val f = fontNames.getValue(font); val input = letters.inputStream(); var w = 0f
        while (input.available() > 0) w += f.getWidth(f.readCode(input))
        return w / 1000f
    }

    override fun close() = sources.values.forEach { it.close() }
}
