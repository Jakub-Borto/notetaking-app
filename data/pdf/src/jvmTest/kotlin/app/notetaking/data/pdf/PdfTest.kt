package app.notetaking.data.pdf

import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.domain.geometry.*
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.model.SlideRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.*
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.*
import org.apache.pdfbox.pdmodel.font.*
import org.apache.pdfbox.text.PDFTextStripper
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.math.*
import kotlin.test.*

/** Slides with a dark bar on top, a text and a red corner at the top left, so that every wrong turn is visible. */
fun samplePdf(file: File, pages: Int, size: (Int) -> PDRectangle = { PDRectangle(720f, 405f) }, rotation: (Int) -> Int = { 0 }, crop: (Int) -> PDRectangle? = { null }): File {
    PDDocument().use { d ->
        repeat(pages) { i ->
            val seen = size(i); val turn = rotation(i); val c = crop(i); val media = c?.let { PDRectangle(0f, 0f, it.upperRightX + 40, it.upperRightY + 60) } ?: if (turn % 180 != 0) PDRectangle(seen.height, seen.width) else seen
            val p = PDPage(media); p.rotation = turn; if (c != null) p.cropBox = c; d.addPage(p)
            PDPageContentStream(d, p).use { s ->
                val w = c?.width ?: seen.width; val h = c?.height ?: seen.height
                if (c != null) s.transform(org.apache.pdfbox.util.Matrix.getTranslateInstance(c.lowerLeftX, c.lowerLeftY))
                when (turn) { 90 -> s.transform(org.apache.pdfbox.util.Matrix(0f, 1f, -1f, 0f, h, 0f)); 180 -> s.transform(org.apache.pdfbox.util.Matrix(-1f, 0f, 0f, -1f, w, h)); 270 -> s.transform(org.apache.pdfbox.util.Matrix(0f, -1f, 1f, 0f, 0f, w)) }
                s.setNonStrokingColor(Color(0xEA, 0xF0, 0xFB)); s.addRect(0f, 0f, w, h); s.fill(); s.setNonStrokingColor(Color(0x20, 0x30, 0x60)); s.addRect(0f, h * .8f, w, h * .2f); s.fill()
                s.setNonStrokingColor(Color.RED); s.addRect(0f, h * .9f, w * .1f, h * .1f); s.fill()
                s.beginText(); s.setNonStrokingColor(Color.BLACK); s.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), h * .12f); s.newLineAtOffset(w * .1f, h * .4f); s.showText("Slide ${i + 1} text"); s.endText()
            }
        }
        d.save(file)
    }
    return file
}

class PdfTest {
    private val folder = Files.createTempDirectory("pdf").toFile()
    @AfterTest fun clean() { folder.deleteRecursively() }
    private val root = File(System.getProperty("repo.root"))
    private val tools = PdfBoxTools(Dispatchers.IO, { b, i -> File(root, "ui/design/src/commonMain/composeResources/font/figtree_${if (b && i) "bold_italic" else if (b) "bold" else if (i) "italic" else "regular"}.ttf").readBytes() }, listOf("segoeui.ttf", "seguisym.ttf").map { File("C:/Windows/Fonts", it) }.filter { it.exists() }, { path -> java.io.ByteArrayOutputStream().also { ImageIO.write(ImageIO.read(File(path)), "png", it) }.toByteArray() })
    private fun file(n: String) = File(folder, n)
    private fun picture(f: File, page: Int, width: Int = 700): BufferedImage = runBlocking { tools.render(f.path, page, width)!! }.let { p -> BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, p.width, p.height, p.argb, 0, p.width) } }
    private fun save(i: BufferedImage, n: String) { val f = File(root, "build/pictures/$n.png"); f.parentFile.mkdirs(); ImageIO.write(i, "png", f) }
    private fun BufferedImage.at(x: Double, y: Double) = Color(getRGB((x * (width - 1)).toInt(), (y * (height - 1)).toInt()))
    private fun near(a: Color, r: Int, g: Int, b: Int) = abs(a.red - r) + abs(a.green - g) + abs(a.blue - b) < 40
    private val wave = InkPoints(IntArray(120) { 1500 + it * 90 }, IntArray(120) { (5200 + 700 * sin(it * .15)).toInt() }, IntArray(120) { 50 + (it % 40) })

    @Test fun `PDF-8 slides keep their direction, crop box, size and text, with vector ink on top`() = runBlocking {
        val turns = listOf(0, 90, 180, 270)
        val source = samplePdf(file("s.pdf"), 6, { if (it == 5) PDRectangle(300f, 500f) else PDRectangle(720f, 405f) }, { if (it < 4) turns[it] else 0 }, { if (it == 4) PDRectangle(50f, 30f, 640f, 360f) else null })
        source.copyTo(File(root, "build/sample.pdf"), true)
        val sizes = tools.pages(source.path); assertEquals(6, sizes.size); assertEquals(25400, sizes[1].width, "A rotated page has the size that one sees"); assertTrue(sizes[5].height > sizes[5].width)
        val pages = sizes.mapIndexed { i, s -> val h = 14300 * s.height / s.width; PdfPage(IntRect(-3100, -600, 17400, h + 4000), true, SlideRef("x", i, 14300, h), source.path, listOf(PdfItem.Lines(0xFF2456D6.toInt(), listOf(wave), true, Affine.IDENTITY))) }
        tools.write(pages, "Test", file("out.pdf").path)
        val original = List(6) { picture(source, it) }
        Loader.loadPDF(file("out.pdf")).use { d ->
            assertEquals(6, d.numberOfPages); assertEquals(20500 * POINTS, d.getPage(0).mediaBox.width.toDouble(), .1); assertNotEquals(d.getPage(0).mediaBox.height, d.getPage(5).mediaBox.height, "Sizes are mixed")
            val text = PDFTextStripper().getText(d); for (i in 1..6) assertContains(text, "Slide $i text")
            assertTrue(d.getPage(0).resources.xObjectNames.none { d.getPage(0).resources.isImageXObject(it) }, "No picture anywhere: everything is vector")
        }
        for (i in 0..5) {
            val out = picture(file("out.pdf"), i, 900); save(out, "pdf-$i"); val r = pages[i].rect; val s = pages[i].slide!!
            fun at(u: Double, v: Double) = out.at((u * s.width - r.x0) / r.width, (v * s.height - r.y0) / r.height)
            assertTrue(near(at(.05, .05), 255, 0, 0), "Page ${i + 1}: the red corner must be at the top left, there is ${at(.05, .05)}"); assertTrue(near(at(.5, .15), 0x20, 0x30, 0x60), "Page ${i + 1}: bar"); assertTrue(near(at(.95, .95), 0xEA, 0xF0, 0xFB))
            for ((u, v) in listOf(.05 to .05, .5 to .15, .9 to .9)) { val a = original[i].at(u, v); assertTrue(near(at(u, v), a.red, a.green, a.blue), "Same as the original page") }
            assertTrue(near(out.at((wave.x[60] - r.x0.toDouble()) / r.width, (wave.y[60] - r.y0.toDouble()) / r.height), 0x24, 0x56, 0xD6), "The ink is on the slide"); assertTrue(near(out.at(.02, .97), 255, 255, 255) || near(out.at(.02, .97), 0xDC, 0xE4, 0xEE))
        }
    }

    @Test fun `PDF-8 typed text can be selected, also Greek letters, and images are included`() = runBlocking {
        val png = file("i.png"); ImageIO.write(BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().run { color = Color.GREEN; fillRect(0, 0, 40, 20); dispose() } }, "png", png)
        val runs = listOf(PdfTextRun("Symmetric matrix: ", 2330f, 3000f, 430f, false, false, 0xFF1B2233.toInt()), PdfTextRun("bold λ₁ = 3", 2330f, 3700f, 430f, true, false, 0xFFD0342C.toInt()))
        tools.write(listOf(PdfPage(IntRect(0, 0, A4_WIDTH, A4_HEIGHT), true, null, null, listOf(PdfItem.Text(IntRect(2000, 2300, 9400, 4100), 0xB9C4D6, runs, Affine.IDENTITY), PdfItem.Picture(png.path, IntRect(3000, 9000, 7000, 11000), Affine.rotate(.3, 5000.0, 10000.0))))), "T", file("t.pdf").path)
        Loader.loadPDF(file("t.pdf")).use { d -> val t = PDFTextStripper().getText(d); assertContains(t, "Symmetric matrix"); assertContains(t, "bold"); if (File("C:/Windows/Fonts/segoeui.ttf").exists()) assertContains(t, "λ"); assertEquals(A4_WIDTH * POINTS, d.getPage(0).mediaBox.width.toDouble(), .01) }
        val i = picture(file("t.pdf"), 0, 1000); save(i, "pdf-text"); assertTrue(near(i.at(5000.0 / A4_WIDTH, 10000.0 / A4_HEIGHT), 0, 255, 0))
    }

    @Test fun `PDF-8 TXT-4 an empty bullet is only an outline, and what follows is filled again`() = runBlocking {
        val black = 0xFF000000.toInt(); fun bullet(x: Float, line: Float) = PdfTextRun("•", x, 9000f, 8000f, false, false, black, line)
        tools.write(listOf(PdfPage(IntRect(0, 0, A4_WIDTH, A4_HEIGHT), false, null, null, listOf(PdfItem.Text(IntRect(2000, 2300, 20000, 9400), 0, listOf(bullet(3000f, 440f), bullet(11000f, 0f)), Affine.IDENTITY)))), "T", file("b.pdf").path)
        val i = picture(file("b.pdf"), 0, 1000); save(i, "pdf-bullets"); fun dark(x0: Int, x1: Int) = (x0 until x1).flatMap { x -> (100 until 500).filter { y -> i.getRGB(x, y) and 0xFF < 128 }.map { x to it } }
        val empty = dark(100, 480); val full = dark(480, 950); fun middle(p: List<Pair<Int, Int>>) = (p.minOf { it.first } + p.maxOf { it.first }) / 2 to (p.minOf { it.second } + p.maxOf { it.second }) / 2
        assertTrue(empty.size > 200 && middle(empty) !in empty, "The middle is empty"); assertTrue(middle(full) in full, "The next one is full")
    }

    @Test fun `PDF-1 the original file is never changed`() = runBlocking {
        val s = samplePdf(file("s.pdf"), 3); val before = s.readBytes(); tools.pages(s.path); tools.render(s.path, 1, 300); tools.write(listOf(PdfPage(IntRect(0, 0, 14300, 8044), false, SlideRef("x", 0, 14300, 8044), s.path, emptyList())), "t", file("o.pdf").path); assertContentEquals(before, s.readBytes())
    }

    @Test fun `PDF-10 protected and damaged files give a plain message`() = runBlocking {
        val s = samplePdf(file("s.pdf"), 1); Loader.loadPDF(s).use { d -> d.protect(StandardProtectionPolicy("owner", "secret", AccessPermission())); d.save(file("locked.pdf")) }
        assertContains(assertFailsWith<ExpectedProblem> { tools.pages(file("locked.pdf").path) }.userMessage, "password")
        file("broken.pdf").writeText("%PDF-1.7\nnothing useful"); assertContains(assertFailsWith<ExpectedProblem> { tools.pages(file("broken.pdf").path) }.userMessage, "damaged")
        file("cut.pdf").writeBytes(s.readBytes().copyOf(300)); assertFailsWith<ExpectedProblem> { tools.pages(file("cut.pdf").path) }; Unit
    }

    @Test fun `PDF-8 200 pages with ink`() = runBlocking {
        val s = samplePdf(file("big.pdf"), 200); val start = System.nanoTime(); var last = 0
        val ink = List(60) { k -> PdfItem.Lines(0xFF1B2233.toInt(), listOf(InkPoints(IntArray(40) { 500 + k % 6 * 2200 + it * 45 }, IntArray(40) { 9000 + k / 6 * 700 + (150 * sin(it * .9)).toInt() }, IntArray(40) { 45 })), true, Affine.IDENTITY) }
        tools.write(List(200) { PdfPage(IntRect(-3100, -600, 17400, 18044), true, SlideRef("x", it, 14300, 8044), s.path, ink) }, "Big", file("big-out.pdf").path) { last = it }
        println("200 pages: ${(System.nanoTime() - start) / 1_000_000} ms, ${file("big-out.pdf").length() / 1000} KB"); assertEquals(200, last); assertEquals(200, tools.pages(file("big-out.pdf").path).size)
    }

    @Test fun `AI-4 joining and splitting keeps every page`() = runBlocking {
        val a = samplePdf(file("a.pdf"), 130); val b = samplePdf(file("b.pdf"), 5)
        tools.join(listOf(Triple(a.path, 100, 129), Triple(b.path, 0, 4)), file("j.pdf").path); Loader.loadPDF(file("j.pdf")).use { d -> assertEquals(35, d.numberOfPages); assertContains(PDFTextStripper().getText(d), "Slide 130 text") }
    }

    @Test fun `PDF-8 photos that a camera stored sideways are recognized`() {
        fun jpeg(orientation: Int): File { val t = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0, 34) + "Exif".toByteArray() + byteArrayOf(0, 0, 'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, 0, 0, 0, 0); return file("$orientation.jpg").apply { writeBytes(t) } }
        for (o in 1..8) assertEquals(o, Exif.orientation(jpeg(o))); assertEquals(0, Exif.orientation(file("x").apply { writeText("no") }))
    }
}
