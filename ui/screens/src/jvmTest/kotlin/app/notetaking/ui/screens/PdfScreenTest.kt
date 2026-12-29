package app.notetaking.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.*
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.pdmodel.*
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.*
import java.io.File
import kotlin.math.abs
import kotlin.test.*

/** PDFs that are only read, and PDFs that become pages of a note. */
class PdfScreenTest {
    /** Millimeters. */
    private fun pdf(vararg pages: Pair<Int, Int>) = File.createTempFile("Read ", ".pdf").apply {
        deleteOnExit(); fun pt(mm: Int) = mm * 72 / 25.4f
        PDDocument().use { d -> pages.forEachIndexed { i, (w, h) -> val p = PDPage(PDRectangle(pt(w), pt(h))); d.addPage(p); PDPageContentStream(d, p).use { s -> s.setNonStrokingColor(java.awt.Color(0x20, 0x30, 0x60)); s.addRect(0f, pt(h) - 60, pt(w), 60f); s.fill(); s.beginText(); s.setNonStrokingColor(java.awt.Color.BLACK); s.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 40f); s.newLineAtOffset(40f, pt(h) / 2); s.showText("Page ${i + 1}"); s.endText() } }; d.save(this) }
    }
    private fun a4(n: Int) = pdf(*Array(n) { 210 to 297 })
    private fun TestApp.lecture(): Id { samples(); val id = named("Lecture 3: Eigenvalues").id; test.runOnIdle { model.go(Place.Inside(id)) }; test.waitForIdle(); return id }
    private fun TestApp.pdfTab() = model.pdfs.getValue((model.nav.place as Place.Pdf).id)
    private fun TestApp.keys(key: Key, ctrl: Boolean = false) { test.onNodeWithTag("window").performKeyInput { if (ctrl) keyDown(Key.CtrlLeft); pressKey(key); if (ctrl) keyUp(Key.CtrlLeft) }; test.waitForIdle() }
    private fun TestApp.addAiPdf(f: File) { platform.picks = listOf(PickedFile("Summary.pdf", f.path)); press("PDF", 1); toast("AI notes added") }
    private fun TestApp.drawn(page: Int) = until("page ${page + 1} drawn") { model.pictures.ready(library.all.getValue(pdfTab().id).file!!.hash, page) != null }

    @Test fun `AI-6 PDF-11 AI notes are a PDF that opens in a tab, and the file stays as it is`() = appTest {
        val lecture = lecture(); val f = a4(5); addAiPdf(f); assertEquals(0, test.onAllNodesWithText("Paste answer").fetchSemanticsNodes().size); sees("5 pages, today", true); picture("ai-pdf-lecture")
        val n = library.children(lecture, NodeType.AiNote).single(); assertEquals("Summary", n.name); assertContentEquals(f.readBytes(), File(services.files.path(n.file!!.hash)!!).readBytes(), "Byte for byte")
        pressTag("row-Summary"); sees("Page 1 of 5"); assertEquals(Place.Pdf(n.id), model.nav.place); drawn(0); picture("pdf-screen"); assertTrue(library.recentNotes.none { it.id == n.id }, "It is not among the notes")
        press("Back to Lecture 3"); assertEquals(Place.Inside(lecture), model.nav.place)
    }

    @Test fun `PDF-11 NAV-8 NAV-9 PDFs and notes are tabs next to each other, and each keeps its place`() = appTest {
        lecture(); addAiPdf(a4(8)); pressTag("row-Summary"); sees("Page 1 of 8"); val pdf = (model.nav.place as Place.Pdf).id
        keys(Key.PageDown); keys(Key.PageDown); keys(Key.PageDown); until("further down") { pdfTab().current >= 1 }; val at = pdfTab().y; val page = pdfTab().current
        press("Open another note"); sees("Open a note or PDF"); assertTrue(test.onAllNodesWithText("Summary").fetchSemanticsNodes().isNotEmpty()); press("Eigenvalues"); until("note") { model.nav.place is Place.Note }; settled(); assertEquals(2, model.nav.tabs.size); draw(0, 3000 to 3000, 6000 to 3500); picture("pdf-tabs")
        keys(Key.Tab, ctrl = true); until("the PDF again") { model.nav.place == Place.Pdf(pdf) }; assertEquals(at, pdfTab().y); sees("Page ${page + 1} of 8")
        keys(Key.Tab, ctrl = true); until("the note again") { model.nav.place is Place.Note }; pressTag("tab-Summary"); until("by pressing") { model.nav.place == Place.Pdf(pdf) }
        until("remembered") { runBlocking { Prefs(store).run { load(); settings.value.navigation.let { it.place == Place.Pdf(pdf) && it.tabs.size == 2 } } } }
        keys(Key.W, ctrl = true); until("closed") { model.nav.place is Place.Note && model.nav.tabs.size == 1 }; assertNotNull(library[pdf], "Closing a tab deletes nothing"); assertTrue(model.pdfs.isEmpty())
    }

    @Test fun `PDF-11 scrolling and zooming with mouse, keys and buttons`() = appTest {
        lecture(); addAiPdf(a4(6)); pressTag("row-Summary"); sees("Page 1 of 6"); val t = pdfTab(); drawn(0); assertTrue(t.place(0).let { it.left >= 0 && it.right <= t.view.width }, "The whole width is visible")
        test.onNodeWithTag("pdf").performMouseInput { moveTo(center); scroll(5f) }; until("the wheel scrolls") { t.y > 100 }
        keys(Key.MoveEnd); until("the last page") { t.current == 5 }; drawn(5); picture("pdf-end"); val end = t.y; test.onNodeWithTag("pdf").performMouseInput { scroll(20f) }; until("still") { t.y == end }; keys(Key.MoveHome); until("first") { t.current == 0 && t.y == 0f }
        // What is under the pointer stays there.
        fun under(at: Offset): Offset { val r = t.place(0); return Offset((at.x - r.left) / r.width, (at.y - r.top) / r.height) }
        val at = Offset(500f, 300f); val before = under(at); test.onNodeWithTag("pdf").performMouseInput { moveTo(at) }; test.onNodeWithTag("window").performKeyInput { keyDown(Key.CtrlLeft) }; test.onNodeWithTag("pdf").performMouseInput { scroll(-6f) }; test.onNodeWithTag("window").performKeyInput { keyUp(Key.CtrlLeft) }
        until("zoomed") { t.zoom > 1.8f }; under(at).let { assertTrue(abs(it.x - before.x) < .01f && abs(it.y - before.y) < .01f, "$before became $it") }; drawn(0); picture("pdf-zoomed")
        // Larger than the window it can also be dragged with the mouse, and never past its edge.
        val x = t.x; test.onNodeWithTag("pdf").performMouseInput { moveTo(Offset(600f, 300f)); press(); moveTo(Offset(500f, 300f)); release() }; assertEquals(x + 100, t.x, 1f); test.onNodeWithTag("pdf").performMouseInput { moveTo(Offset(100f, 300f)); press(); repeat(9) { moveTo(Offset(100f + 120f * (it + 1), 300f)) }; release() }; assertEquals(0f, t.x)
        press("Fit to the width"); assertEquals(1f, t.zoom, .001f); press("Larger"); assertEquals(1.25f, t.zoom, .001f); press("Smaller"); press("Smaller"); assertEquals(.8f, t.zoom, .001f); repeat(12) { press("Smaller") }; assertEquals(PdfTab.SMALLEST, t.zoom)
    }

    @Test fun `PDF-11 one finger scrolls and two fingers zoom on the tablet`() = appTest(tablet = true) {
        lecture(); addAiPdf(a4(4)); pressTag("row-Summary"); sees("Page 1 of 4"); val t = pdfTab()
        test.onNodeWithTag("pdf").performTouchInput { down(center); repeat(10) { moveBy(Offset(0f, -30f)) }; up() }; until("scrolled") { t.y > 150 }; test.waitForIdle(); val y = t.y
        test.onNodeWithTag("pdf").performTouchInput { pinch(center - Offset(60f, 0f), center - Offset(180f, 0f), center + Offset(60f, 0f), center + Offset(180f, 0f)) }; until("zoomed") { t.zoom > 1.5f }; assertTrue(t.y > y)
        test.onNodeWithTag("pdf").performTouchInput { pinch(center - Offset(200f, 0f), center - Offset(20f, 0f), center + Offset(200f, 0f), center + Offset(20f, 0f)) }; until("small") { t.zoom < 1f }; drawn(t.current); picture("pdf-tablet")
    }

    @Test fun `PDF-11 pages of different sizes, the slides of a lecture, and Back`() = appTest {
        lecture(); platform.picks = listOf(PickedFile("Slides.pdf", pdf(254 to 143, 210 to 297, 100 to 100).path)); press("PDF"); press("Choose a PDF"); toast("PDF imported"); pressTag("row-Slides"); sees("Page 1 of 3"); val t = pdfTab()
        val (a, b, c) = (0..2).map(t::place); assertEquals(254f / 100, a.width / c.width, .02f, "Every page in proportion to the others"); assertEquals(a.center.x, c.center.x, 1f); assertTrue(a.bottom < b.top && b.bottom < c.top); drawn(0); picture("pdf-mixed")
        // Deleted while it is open: the tab goes too.
        runBlocking { services.organizer.delete(t.id) }; until("left") { model.nav.place !is Place.Pdf && model.nav.tabs.isEmpty() && model.pdfs.isEmpty() }
    }

    @Test fun `PDF-11 a PDF that is still on its way says so and opens by itself`() = appTest {
        val lecture = lecture(); val f = a4(2); val other = app.notetaking.data.files.HashedFiles(File(folder, "elsewhere"), kotlinx.coroutines.Dispatchers.IO); val ref = runBlocking { other.add(f.path, "pdf") }.copy(pages = 2)
        runBlocking { services.organizer.file(NodeType.AiNote, "Later", lecture, ref) }; pressTag("row-Later"); sees("still waiting for OneDrive", true)
        val part = File(folder, "arriving").apply { writeBytes(f.readBytes()) }; assertTrue(runBlocking { services.files.accept(part.path, ref.hash) }); test.runOnIdle { model.fileArrived(ref.hash) }; sees("Page 1 of 2"); drawn(0)
    }

    @Test fun `PDF-10 AI-6 a damaged PDF gives a message and adds nothing`() = appTest { val l = lecture(); platform.picks = listOf(PickedFile("x.pdf", File.createTempFile("broken", ".pdf").apply { writeText("%PDF-1.4 no") }.path)); press("PDF", 1); toast("This PDF is damaged"); assertTrue(library.children(l, NodeType.AiNote).isEmpty()) }

    @Test fun `PDF-12 a PDF becomes pages that fit to the other pages, and one undo takes them back`() = appTest {
        val id = runBlocking { services.organizer.note("Mine", null, PageType.A4) }; test.runOnIdle { model.go(Place.Note(id)) }; settled(); val f = pdf(254 to 143, 100 to 200); platform.picks = listOf(PickedFile("Exercise.pdf", f.path))
        press("Show all pages"); press("Page"); picture("add-page"); press("Import a PDF as pages"); sees("Add 2 pages from “Exercise”"); sees("210 mm wide, like page 1"); picture("import-pages"); press("Add 2 pages"); press("Show all pages"); until("three") { tab.note.pages.value.size == 3 }; toast("2 pages added")
        val (a, b, c) = tab.note.pages.value; assertEquals(PageType.A4, a.type)
        for (p in listOf(b, c)) { assertEquals(21000, p.rect.width, "As wide as the page before"); assertEquals(p.slide!!.rect, p.rect, "Nothing around it") }
        assertEquals(21000 * 143 / 254, b.rect.height, 25); assertEquals(42000, c.rect.height, 60); assertEquals(listOf(0, 1), listOf(b, c).map { it.slide!!.index }); until("there") { tab.controller.currentPage == 1 }
        until("drawn") { model.pictures.slide(b.slide!!, 0.03) != null }; settled(); draw(1, 3000 to 3000, 9000 to 5000, button = MouseButton.Primary); press("Black pen"); draw(1, 3000 to 4000, 9000 to 6000); until("written on it") { objects(1).size == 1 }; settled(); picture("pdf-pages")
        // Its size was chosen once and stays: nothing to drag, and no other type.
        assertEquals(0, test.onAllNodes(hasContentDescription("edge of the page", substring = true)).fetchSemanticsNodes().size); press("More"); press("Change page type"); toast("Pages of a PDF keep their size.")
        press("Undo"); press("Undo"); until("gone in one step") { tab.note.pages.value.size == 1 }; press("Redo"); until("again") { tab.note.pages.value.size == 3 }
    }

    @Test fun `PDF-12 PDF-2 keeping the size, fitting to a custom page, and an empty note`() = appTest {
        val id = runBlocking { services.organizer.note("Mine", null, PageType.Slide) }; test.runOnIdle { model.go(Place.Note(id)) }; sees("No pages yet"); platform.picks = listOf(PickedFile("A.pdf", pdf(100 to 150).path))
        picture("empty-note"); press("Add a page"); press("Import a PDF as pages"); until("without a question, there is nothing to fit to") { tab.note.pages.value.size == 1 }; assertEquals(10000, tab.note.pages.value[0].rect.width, 10)
        test.runOnIdle { addPage(model, tab, PageType.Custom, rect = IntRect(-1000, 0, 15000, 9000)) }; until("custom") { tab.note.pages.value.size == 2 }
        fun import(vararg clicks: String) { test.runOnIdle { importPages(model, tab) }; sees("Add 1 page from “A”"); clicks.forEach { press(it) }; press("Add 1 page") }
        import("Keep the size of the PDF"); until("as it is") { tab.note.pages.value.size == 3 }; assertEquals(10000, tab.note.pages.value[2].rect.width, 10)
        test.runOnIdle { addPage(model, tab, PageType.Custom, rect = IntRect(-1000, 0, 15000, 9000)) }; until("custom") { tab.note.pages.value.size == 4 }; import(); until("fits") { tab.note.pages.value.size == 5 }; assertEquals(16000, tab.note.pages.value[4].rect.width)
        // Cancelled: nothing at all is imported.
        val files = library.all.size; test.runOnIdle { importPages(model, tab) }; sees("Add 1 page from “A”"); press("Cancel"); assertEquals(files, library.all.size)
    }

    @Test fun `PAGE-8 PDF-12 a custom page begins as A4 also after a changed one, and the next PDF page looks like the others`() = appTest {
        val id = runBlocking { services.organizer.note("Mine", null, PageType.Custom) }; test.runOnIdle { model.go(Place.Note(id)) }; settled(); test.runOnIdle { tab.controller.startResize(tab.note.pages.value[0], "se"); tab.controller.resizeBy(-8000, -9000, false); tab.controller.endResize() }; until("smaller") { tab.note.pages.value[0].rect.width == 13000 }
        test.runOnIdle { addNextPage(model, tab) }; until("next") { tab.note.pages.value.size == 2 }; assertEquals(IntRect(0, 0, 21000, 29700), tab.note.pages.value[1].rect); assertEquals(PageType.Custom, tab.note.pages.value[1].type)
        platform.picks = listOf(PickedFile("A.pdf", pdf(100 to 150, 100 to 100).path)); test.runOnIdle { importPages(model, tab) }; press("Add 2 pages"); until("four") { tab.note.pages.value.size == 4 }; test.runOnIdle { deletePage(model, tab, tab.note.pages.value[3]) }; until("three") { tab.note.pages.value.size == 3 }
        test.runOnIdle { addNextPage(model, tab) }; until("the second page of the PDF again") { tab.note.pages.value.size == 4 }; tab.note.pages.value[3].let { assertEquals(1, it.slide!!.index); assertTrue(it.isFixed); assertEquals(21000, it.rect.width) }
    }

    private fun assertEquals(want: Int, got: Int, tolerance: Int) = assertTrue(abs(want - got) <= tolerance, "$got instead of $want")

    // ---- the bin

    @Test fun `BIN-7 one thing is deleted permanently, after a question, and the rest stays`() = appTest {
        val lecture = lecture(); runBlocking { services.organizer.delete(lecture); services.organizer.delete(named("To do").id) }; press("Home"); press("Bin"); until("both") { model.binItems.size == 2 }; val inside = library.inside(library.all.getValue(lecture)).map { it.id }; assertEquals(2, inside.size); picture("bin-buttons")
        val at = model.binItems.indexOfFirst { it.id == lecture }; press("Delete permanently", at); sees("Delete “Lecture 3: Eigenvalues” permanently?"); picture("bin-question"); press("Cancel"); assertEquals(2, model.binItems.size)
        press("Delete permanently", at); press("Delete permanently"); toast("“Lecture 3: Eigenvalues” deleted permanently"); assertTrue((inside + lecture).none { it in library.all }, "With everything inside"); assertEquals("To do", model.binItems.single().node!!.name)
        press("Restore"); until("the other one is fine") { library[named("To do").id] != null }
    }

    @Test fun `BIN-7 emptying the bin takes exactly what the question was about`() = appTest {
        samples(); runBlocking { services.organizer.delete(named("To do").id); services.organizer.delete(named("Formula sheet").id); services.organizer.delete(named("Geometry").id) }; press("Bin"); until("three") { model.binItems.size == 3 }; press("Empty bin"); sees("Delete all 3 items permanently?")
        // While the question is on the screen, the other device restores one thing and deletes another one.
        runBlocking { services.organizer.restore(named("Formula sheet").id); services.organizer.delete(named("Graph search").id) }; press("Delete permanently"); toast("2 items deleted permanently"); until("the new one is still there") { model.binItems.singleOrNull()?.node?.name == "Graph search" }; assertNotNull(library[named("Formula sheet").id]); assertTrue(library.all.values.none { it.name == "To do" || it.name == "Geometry" })
        press("Empty bin"); sees("Delete “Graph search” permanently?"); press("Delete permanently"); sees("The bin is empty."); assertEquals(0, test.onAllNodesWithText("Empty bin").fetchSemanticsNodes().size)
    }

    @Test fun `BIN-7 INK-9 undo never shows a page again that was deleted permanently`() = appTest {
        val id = runBlocking { services.organizer.note("Mine", null, PageType.A4) }; test.runOnIdle { model.go(Place.Note(id)) }; settled(); press("Black pen"); draw(0, 3000 to 3000, 9000 to 3500); until("first") { objects().size == 1 }
        test.runOnIdle { addPage(model, tab, PageType.A4) }; until("two") { tab.note.pages.value.size == 2 && tab.note.objects(tab.note.pages.value[1].id) != null }; settled(); draw(1, 3000 to 3000, 9000 to 3500); until("second") { objects(1).size == 1 }; val gone = tab.note.pages.value[1]
        test.runOnIdle { deletePage(model, tab, gone) }; until("one") { tab.note.pages.value.size == 1 }; settled(); press("Home"); press("Bin"); sees("Page from Mine"); press("Delete permanently"); press("Delete permanently"); sees("The bin is empty.")
        test.runOnIdle { model.go(Place.Note(id)) }; settled(); assertEquals(1, tab.note.pages.value.size); press("Undo"); until("undo goes on with the page that is left") { objects().isEmpty() }; assertEquals(1, tab.note.pages.value.size); press("Redo"); until("and back") { objects().size == 1 }; assertNull(runBlocking { store.page(gone.id) }?.takeIf { it.exists })
    }

    @Test fun `PAGE-13 a page that is resized snaps to the width of the other pages and to A4`() = appTest {
        val id = runBlocking { services.organizer.note("Mine", null, PageType.Custom) }; test.runOnIdle { model.go(Place.Note(id)) }; settled(); test.runOnIdle { addPage(model, tab, PageType.Custom, rect = IntRect(0, 0, 16040, 9000)) }; until("two") { tab.note.pages.value.size == 2 }; test.runOnIdle { tab.controller.showPage(0) }; settled(); val p = tab.note.pages.value[0].id
        fun drag(side: String, dx: Int, dy: Int, look: () -> Unit = {}) { val h = test.onNodeWithTag("handle-$side-$p").fetchSemanticsNode().boundsInRoot.center; val k = tab.controller.view.scale.toFloat(); test.onNodeWithTag("window").performMouseInput { moveTo(h); press(); moveTo(h + Offset(dx * k / 2, dy * k / 2)); moveTo(h + Offset(dx * k, dy * k)) }; test.waitForIdle(); look(); test.onNodeWithTag("window").performMouseInput { release() }; settled() }
        fun width() = tab.note.pages.value[0].rect.width
        drag("e", -4860, 0) { sees("as wide as page 2", true); picture("resize-snap") }; assertEquals(16040, width(), "Exactly as wide as the other page"); drag("w", 1500, 0); assertTrue(abs(width() - 14540) < 60, "${width()}: elsewhere every size is possible")
        drag("e", 6380, 0) { sees("as wide as A4", true) }; assertEquals(21000, width()); press("Snapping is on"); drag("e", -4860, 0); assertNotEquals(16040, width(), "Nothing pulls when snapping is off")
    }

    @Test fun `PAGE-13 SET-1 a changed setting counts at once in an open note, also while the disk is busy`() = appTest {
        val id = runBlocking { services.organizer.note("Mine", null, PageType.Custom) }; test.runOnIdle { model.go(Place.Note(id)) }; settled(); val busy = java.util.concurrent.CountDownLatch(1); assertTrue(tab.controller.snapping)
        try { writing.executor.execute { busy.await() }; press("Snapping is on"); assertFalse(test.runOnIdle { tab.controller.snapping }, "Before it is saved") } finally { busy.countDown() }
        until("saved") { runBlocking { Prefs(store).run { load(); !settings.value.snap } } }
    }

    @Test fun `PAGE-14 the plus button sits half on an endless page and half below it, is zoomed with it, and makes it longer`() = appTest(tablet = true) {
        val id = runBlocking { services.organizer.note("Long", null, PageType.Endless) }; test.runOnIdle { model.go(Place.Note(id)) }; settled(); test.runOnIdle { addPage(model, tab, PageType.A4) }; until("two") { tab.note.pages.value.size == 2 }; val p = tab.note.pages.value[0].id; val c = tab.controller; fun height() = tab.note.pages.value[0].rect.height
        fun bounds(tag: String) = test.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val canvas = bounds("canvas").top; fun atEdge() { test.runOnIdle { c.showPage(0); c.panBy(0f, (-20000 * c.view.scale).toFloat()) }; settled() }
        for (zoom in listOf(1f, .4f, 5f, .5f)) {
            test.runOnIdle { c.zoomBy(zoom, c.width / 2f, 10f) }; atEdge(); if (zoom != 1f) test.runOnIdle { c.panBy(0f, (c.height / 2f - screen(0, 0, 29700).y)) }; settled(); picture("endless-plus-${(c.zoom * 100).toInt()}")
            val seen = bounds("longer-seen"); assertEquals(1340 * c.view.scale, seen.width.toDouble(), 1.5, "Zoomed with the page"); assertEquals(525 * c.view.scale, seen.height.toDouble(), 1.5)
            // The edge runs through its middle. On the paper only what is seen can be hit, and nothing of the next page.
            val hit = bounds("longer-$p"); val edge = canvas + screen(0, 0, 29700).y; assertEquals(edge, seen.center.y, 1.5f, "Half on the page, half below it"); assertEquals(screen(0, 10500, 0).x, seen.center.x - bounds("canvas").left, 1.5f); assertEquals(seen.top, hit.top, 1f); assertEquals(seen.width, hit.width, 1.5f); assertTrue(hit.bottom <= canvas + screen(1, 0, 0).y, "$hit ends before the next page"); assertTrue(hit.bottom >= seen.bottom - 1)
        }
        atEdge()
        val top = screen(0, 0, 0)
        press("Make this page longer"); until("longer") { height() == 29700 * 3 / 2 }; assertEquals(top, screen(0, 0, 0), "What was on the screen stays there"); assertEquals(PageType.Endless, tab.note.pages.value[0].type); press("Undo"); until("as before") { height() == 29700 }; press("Redo"); until("longer again") { height() == 29700 * 3 / 2 }
        // Only endless pages have it.
        test.runOnIdle { c.showPage(1) }; settled(); assertEquals(0, test.onAllNodesWithTag("longer-${tab.note.pages.value[1].id}").fetchSemanticsNodes().size)
    }

    @Test fun `PAGE-3 the squares for resizing are zoomed with the page, on custom pages and on slides`() = appTest {
        for (type in listOf(PageType.Custom, PageType.Slide)) {
        val id = runBlocking { services.organizer.note("Mine $type", null, type) }; test.runOnIdle { model.go(Place.Note(id)) }
        if (type == PageType.Slide) { sees("No pages yet"); platform.picks = listOf(PickedFile("S.pdf", pdf(254 to 143).path)); test.runOnIdle { importPdf(model) }; press("Choose a PDF"); press("Add slide 1"); until("slide") { tab.note.pages.value.size == 1 }; test.runOnIdle { model.panels.side = null } }
        settled()
        val p = tab.note.pages.value[0].id; val c = tab.controller; val sizes = ArrayList<Int>()
        for (zoom in listOf(1f, 2.5f, .3f, .4f)) {
            // The corner stays where it is while zooming.
            fun corner() = test.onNodeWithTag("handle-nw-$p").fetchSemanticsNode().boundsInRoot.center
            test.runOnIdle { val o = c.layout.pages[0]; c.zoomBy(zoom, c.originX(o) + (o.page.rect.x0 * c.view.scale).toFloat(), c.originY(o) + (o.page.rect.y0 * c.view.scale).toFloat()) }; settled(); val at = corner(); val shot = test.onNodeWithTag("window").captureToImage().toPixelMap(); val b = app.notetaking.ui.design.Colors.Handle
            fun blue(x: Int, y: Int) = shot[x, y].let { abs(it.red - b.red) + abs(it.green - b.green) + abs(it.blue - b.blue) < .3f }
            val x = at.x.toInt(); val y = at.y.toInt(); val wide = (-30..30).filter { blue(x + it, y) }; val size = wide.last() - wide.first() + 1; sizes += size; picture("handles-$type-$zoom"); assertEquals(215 * c.view.scale, size.toDouble(), 2.0, "2 mm of the page at ${c.zoom}"); assertTrue(test.onNodeWithTag("handle-nw-$p").fetchSemanticsNode().boundsInRoot.width >= maxOf(28, size), "Easy to take hold of")
        }
        assertTrue(sizes.max() > 4 * sizes.min(), "$sizes")
        }
    }

    @Test fun `PAGE-2 an endless page has no lines across it`() = appTest {
        val id = runBlocking { services.organizer.note("Long", null, PageType.Slide) }; test.runOnIdle { model.go(Place.Note(id)) }; sees("No pages yet"); test.runOnIdle { addPage(model, tab, PageType.Endless, rect = IntRect(0, 0, 21000, 70000)) }; until("page") { tab.note.pages.value.size == 1 }; settled(); val c = tab.controller
        test.runOnIdle { c.panBy(0f, (-(29700 - 4000) * c.view.scale).toFloat()) }; settled(); picture("endless"); val shot = test.onNodeWithTag("canvas").captureToImage().toPixelMap(); val y = screen(0, 0, 29700).y; val top = test.onNodeWithTag("canvas").fetchSemanticsNode().boundsInRoot.top
        // Between two lines of the grid (5 mm) there is only white, all along the page. An A4 page ends 2 mm above a line of the grid.
        val row = y.toInt(); val x0 = screen(0, 5250, 0).x.toInt(); assertTrue(row in 20 until shot.height - 20, "$row of ${shot.height}, $top"); for (x in x0 until x0 + 5) for (d in -3..3) assertEquals(androidx.compose.ui.graphics.Color.White, shot[x, row + d], "at $x, ${row + d}")
    }

    @Test fun `PAGE-14 PAGE-8 behind the last endless page the plus and the buttons below it never cover each other`() = appTest {
        val id = runBlocking { services.organizer.note("Long", null, PageType.Endless) }; test.runOnIdle { model.go(Place.Note(id)) }; settled(); val c = tab.controller; val p = tab.note.pages.value[0].id
        for (zoom in listOf(.5f, 2f, 3f, 2f)) { test.runOnIdle { c.zoomBy(zoom, c.width / 2f, 10f); c.scrollTo(1f) }; settled(); picture("endless-last-${(c.zoom * 100).toInt()}")
            val plus = test.onNodeWithTag("longer-seen", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot; val add = test.onNodeWithTag("add-page").fetchSemanticsNode().boundsInRoot; assertTrue(plus.bottom + 8 <= add.top, "$plus $add at ${c.zoom}"); assertTrue(add.bottom < 800, "It can be reached: $add"); assertTrue(c.isAtEnd) }
        val before = tab.note.pages.value[0].rect.height; test.onNodeWithTag("longer-$p").performClick(); until("longer") { tab.note.pages.value[0].rect.height > before }
    }
}
