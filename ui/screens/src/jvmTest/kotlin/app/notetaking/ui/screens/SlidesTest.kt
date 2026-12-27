package app.notetaking.ui.screens

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.geometry.*
import app.notetaking.domain.model.*
import app.notetaking.testkit.handwriting
import app.notetaking.testkit.textBox
import app.notetaking.ui.canvas.*
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.*
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.*
import org.apache.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.math.abs
import kotlin.test.*

/** Stage 5: PDFs and slides. */
class SlidesTest {
    private fun pdf(pages: Int, portrait: Boolean = false) = File.createTempFile("Lecture 3 ", ".pdf").apply {
        deleteOnExit()
        PDDocument().use { d -> repeat(pages) { i -> val p = PDPage(if (portrait) PDRectangle.A4 else PDRectangle(720f, 405f)); d.addPage(p); PDPageContentStream(d, p).use { s -> s.setNonStrokingColor(java.awt.Color(0xEA, 0xF0, 0xFB)); s.addRect(0f, 0f, 900f, 900f); s.fill(); s.setNonStrokingColor(java.awt.Color(0x20, 0x30, 0x60)); s.addRect(0f, 330f, 900f, 75f); s.fill(); s.beginText(); s.setNonStrokingColor(java.awt.Color.BLACK); s.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 48f); s.newLineAtOffset(80f, 180f); s.showText("Slide ${i + 1}"); s.endText() } }; d.save(this) }
    }
    private fun TestApp.lecture() { runBlocking { services.organizer.lecture("Lecture 3: Eigenvalues", null) }; test.runOnIdle { model.go(Place.Inside(named("Lecture 3: Eigenvalues").id)) }; sees("No slides yet") }
    private fun TestApp.import(f: File) { platform.picks = listOf(PickedFile("Slides.pdf", f.path)); press("PDF"); press("Choose a PDF"); until("imported") { library.all.values.any { it.type == NodeType.Pdf } } }

    @Test fun `PDF-1 PDF-2 PDF-3 PDF-5 PAGE-2 choosing slides one by one and all at once, and writing on them`() = appTest {
        lecture(); val f = pdf(5); import(f); sees("5 slides"); assertContentEquals(f.readBytes(), File(services.files.path(named("Slides").file!!.hash)!!).readBytes(), "The original, byte for byte")
        press("Note"); type("Name", "Eigen"); press("Slides"); press("Create note"); until("note") { model.nav.place is Place.Note }; sees("No pages yet"); assertTrue(tab.note.pages.value.isEmpty(), "A new note of type Slides starts with no pages"); sees("Lecture 3 slides")
        press("Add slide 3"); until("one page") { tab.note.pages.value.size == 1 }; val p = tab.note.pages.value[0]; assertEquals(2, p.slide!!.index); assertEquals(IntRect(-3100, -600, 17400, p.slide!!.height + 10000), p.rect); sees("Added")
        until("slide drawn") { model.pictures.slide(p.slide!!, 0.05) != null }; settled(); Thread.sleep(500); settled(); picture("slides")
        press("Black pen"); draw(0, 2000 to 3000, 4000 to 3500, 8000 to 5000); until("written on the slide") { objects().size == 1 }; assertTrue(p.slide!!.rect.contains(objects()[0].bounds))
        press("Add slide 1"); until("two") { tab.note.pages.value.map { it.slide!!.index } == listOf(2, 0) }; press("Add all slides"); until("all") { tab.note.pages.value.map { it.slide!!.index } == listOf(2, 0, 1, 3, 4) }; toast("3 slides added, each on its own page"); press("Add all slides"); toast("All slides are already in this note")
    }

    @Test fun `PAGE-4 PAGE-8 a slide page stops at the slide, keeps the ink in place, and the next page is the next slide`() = appTest {
        lecture(); import(pdf(3)); press("Note"); type("Name", "E"); press("Slides"); press("Create note"); until("note") { model.nav.place is Place.Note }; press("Add slide 1"); until("page") { objects().isEmpty() && tab.note.pages.value.size == 1 && tab.note.objects(tab.note.pages.value[0].id) != null }; settled(); press("Black pen"); draw(0, 1000 to 1000, 4000 to 1500); until("ink") { objects().size == 1 }
        val before = objects()[0].bounds; val id = tab.note.pages.value[0].id; val h = test.onNodeWithTag("handle-nw-$id").fetchSemanticsNode().boundsInRoot.center
        test.onNodeWithTag("window").performMouseInput { moveTo(h); press(); moveTo(h + androidx.compose.ui.geometry.Offset(200f, 100f)); moveTo(h + androidx.compose.ui.geometry.Offset(400f, 300f)); release() }; until("stopped at the slide") { tab.note.pages.value[0].rect.let { it.x0 == 0 && it.y0 == 0 } }; assertEquals(before, objects()[0].bounds); assertTrue(objects()[0].erased.isEmpty)
        test.runOnIdle { addNextPage(model, tab) }; until("next slide") { tab.note.pages.value.map { it.slide!!.index } == listOf(0, 1) }
    }

    @Test fun `PDF-6 writing on a whole PDF gives one page per PDF page in its own size`() = appTest {
        platform.picks = listOf(PickedFile("Slides.pdf", pdf(4, portrait = true).path)); press("New"); press("Import a PDF"); press("Choose a PDF"); until("note") { model.nav.place is Place.Note && tab.note.pages.value.size == 4 }; val r = tab.note.pages.value[0].rect; assertTrue(abs(r.width - 21000) < 20 && abs(r.height - 29700) < 20, "$r"); assertEquals(r, tab.note.pages.value[0].slide!!.rect)
    }

    @Test fun `PDF-2 PDF-4 outside a lecture the panel asks for a PDF, and several PDFs can be chosen from`() = appTest {
        val a = pdf(2); val b = pdf(3); platform.picks = listOf(PickedFile("First.pdf", a.path)); press("New"); press("Note"); type("Name", "Free"); press("Slides"); press("Create note"); sees("This note isn’t in a lecture. Import a PDF to choose slides from it."); press("Import a PDF"); press("Choose a PDF"); until("there") { library.all.values.any { it.name == "First" } }
        platform.picks = listOf(PickedFile("Second.pdf", b.path)); test.runOnIdle { importPdf(model) }; press("Choose a PDF"); press("Second"); until("three slides") { test.onAllNodesWithContentDescription("Add slide 3").fetchSemanticsNodes().isNotEmpty() }; press("Add slide 3"); until("added") { tab.note.pages.value.singleOrNull()?.slide?.file == named("Second").file!!.hash }
    }

    @Test fun `PDF-10 a damaged PDF gives a message and no error pop-up`() = appTest { lecture(); platform.picks = listOf(PickedFile("x.pdf", File.createTempFile("broken", ".pdf").apply { writeText("%PDF-1.4 no") }.path)); press("PDF"); press("Choose a PDF"); toast("This PDF is damaged"); assertTrue(library.all.values.none { it.type == NodeType.Pdf }) }

    @Test fun `PDF-7 PDF-9 the export dialog with all its choices`() = appTest {
        val id = runBlocking { services.organizer.note("Mixed: a?b", null, PageType.A4) }; test.runOnIdle { model.go(Place.Note(id)) }; until("open") { tab.note.pages.value.size == 1 }; test.runOnIdle { addPage(model, tab, PageType.Endless, rect = IntRect(0, 0, 21000, 70000)); addPage(model, tab, PageType.Custom, rect = IntRect(0, 0, 12000, 8000)) }; until("three") { tab.note.pages.value.size == 3 }
        fun export(vararg clicks: String): PDDocument { platform.delivered.clear(); press("Export as PDF"); clicks.forEach { press(it) }; picture("export"); press("Export PDF"); until("delivered") { platform.delivered.size == 1 }; assertEquals("Mixed- a-b.pdf", platform.delivered[0].name); return Loader.loadPDF(File(platform.delivered[0].path)) }
        fun mm(points: Float) = (points * 25.4 / 72).toInt()
        export().use { d -> assertEquals(listOf(297, 297, 297, 297, 80), d.pages.map { mm(it.mediaBox.height + .5f) }) }
        export("Split endless pages into A4 pages").use { d -> assertEquals(listOf(210 to 297, 210 to 700, 120 to 80), d.pages.map { mm(it.mediaBox.width + .5f) to mm(it.mediaBox.height + .5f) }, "Every page keeps its own size") }
        export("This page").use { d -> assertEquals(1, d.numberOfPages) }
        assertEquals(setOf(0, 1, 2, 4), pageNumbers("1-3, 5", 6)); assertEquals(setOf(4, 5), pageNumbers("5-", 6)); assertEquals(emptySet(), pageNumbers("abc, 9", 6))
    }

    @Test fun `PDF-8 INK-7 the exported PDF looks the same as the screen`() = appTest {
        lecture(); import(pdf(2)); val lec = named("Lecture 3: Eigenvalues").id; val id = runBlocking { services.organizer.note("Same", lec, PageType.A4) }; test.runOnIdle { model.go(Place.Note(id)) }; until("open") { tab.note.pages.value.size == 1 }
        val p = tab.note.pages.value[0]; val png = File.createTempFile("pic", ".png").apply { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(200, 100, 1).also { it.createGraphics().run { color = java.awt.Color(200, 80, 40); fillRect(0, 0, 200, 100); dispose() } }, "png", this) }
        val image = runBlocking { services.files.add(png.path, "png") }; val h = model.texts!!.height(RichText("Symmetric matrix: eigenvectors with different eigenvalues are perpendicular."), 7400)
        runBlocking { store.commit(handwriting(id, p.id, 3) + listOf(
            textBox(12000, 14000, "Symmetric matrix: eigenvectors with different eigenvalues are perpendicular.", 7400).let { c -> c.copy(text = c.text!!.copy(height = h)) }, Content(image = Image(image, IntRect(2000, 16000, 8000, 19000))),
            Content(shape = Shape("cube", app.notetaking.domain.shape.ShapeLibrary.place(app.notetaking.domain.shape.ShapeLibrary.kind("cube")!!, 11000, 19000, 15000, 23000), 0xFFD0342C.toInt(), 60)), Content(shape = Shape("ellipse", listOf(3000, 21000, 9000, 24000), 0xFF2456D6.toInt(), 80)),
        ).mapIndexed { i, c -> Draft(id, p.id, "extra$i", Change.ObjectAdd(1000L + i, c)) }) }
        until("shown") { objects().any { it.id == "extra3" } }; val target = File(folder, "same.pdf"); runBlocking { model.writePdf(id, target.path, true, true) }
        val width = 1240; val screen = ObjectPainter({ model.pictures }, { model.texts }).let { painter -> until("image ready") { model.pictures.image(image, 400) != null }; painter.picture(p, objects(), p.rect, width) }
        val paper = runBlocking { services.pdf.render(target.path, 0, width)!! }
        val a = screen.toPixelMap(); var different = 0; var sum = 0L
        File(System.getProperty("repo.root"), "build/pictures/same-pdf.png").writeBytes(pictureOf(paper).toPng()); File(System.getProperty("repo.root"), "build/pictures/same-screen.png").writeBytes(screen.toPng())
        for (y in 2 until minOf(screen.height, paper.height) - 2) for (x in 2 until minOf(width, paper.width) - 2) {
            // One pixel to the side is allowed: both programs round the edges of letters and lines in their own way.
            fun gray(c: Int) = ((c shr 16 and 255) + (c shr 8 and 255) + (c and 255)) / 3
            val want = gray(paper.argb[y * paper.width + x]); val c = a.buffer; var best = 255
            for (dy in -1..1) for (dx in -1..1) best = minOf(best, abs(gray(c[(y + dy) * a.width + x + dx + a.bufferOffset]) - want))
            if (best > 60) different++; sum += best
        }
        val share = different.toDouble() / (width * screen.height); println("PDF and screen: ${"%.4f".format(share * 100)}% of all pixels differ, on average by ${"%.2f".format(sum.toDouble() / (width * screen.height))} of 255"); assertTrue(share < .001, "$share of the pixels differ")
        Loader.loadPDF(target).use { d -> assertContains(PDFTextStripper().getText(d).replace('\n', ' ').replace("\r", ""), "eigenvectors") }
    }

    /** Test 15 of PLAN.md. The picture was taken from the running tablet app with scripts/shoot_look.py. */
    @Test fun `INK-7 the tablet, Windows and the PDF show the same page alike`() = appTest {
        val shot = javax.imageio.ImageIO.read(File(System.getProperty("repo.root"), "ui/screens/src/jvmTest/resources/tablet-look.png")); fun gray(c: Int) = ((c shr 16 and 255) + (c shr 8 and 255) + (c and 255)) / 3
        val id = runBlocking { services.organizer.note("Look", null, PageType.A4) }; test.runOnIdle { model.go(Place.Note(id)) }; settled(); val p = tab.note.pages.value[0]; runBlocking { store.commit(app.notetaking.testkit.lookPage(id, p.id)) }; until("there") { objects().any { it.id == "look5" } }
        val target = File(folder, "look.pdf"); runBlocking { model.writePdf(id, target.path, true, true) }
        // The page on the tablet: white between the dark desk on both sides, below the toolbar.
        val row = shot.height / 2; val left = (0 until shot.width).first { gray(shot.getRGB(it, row)) > 200 }; val right = (shot.width - 1 downTo 0).first { gray(shot.getRGB(it, row)) > 200 }; val width = right - left + 1; val top = (shot.height / 2 downTo 0).first { gray(shot.getRGB(left + 3, it)) < 60 } + 1
        val paper = runBlocking { services.pdf.render(target.path, 0, width)!! }; val screen = ObjectPainter({ model.pictures }, { model.texts }).picture(p, objects(), p.rect, width).toPixelMap(); val height = minOf(shot.height - top - 260, paper.height); assertTrue(height > 900, "$height")
        fun compare(name: String, other: (Int, Int) -> Int) { var different = 0; for (y in 3 until height - 3) for (x in 3 until width - 3) { val want = gray(shot.getRGB(left + x, top + y)); var best = 255; for (dy in -2..2) for (dx in -2..2) best = minOf(best, abs(gray(other(x + dx, y + dy)) - want)); if (best > 60) different++ }; val share = 100.0 * different / (width * height); println("RESULT tablet and $name: ${"%.4f".format(share)}% of $width x $height pixels differ"); assertTrue(share < .15, "$share%") }
        compare("PDF") { x, y -> paper.argb[y * paper.width + x] }; compare("Windows") { x, y -> screen.buffer[y * screen.width + x + screen.bufferOffset] }
    }
}
