package app.notetaking.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.abs
import kotlin.test.*

/** The scroll bar, and that nothing works silently. */
class ProgressUiTest {
    private fun TestApp.note(pages: Int = 6): Id { val id = runBlocking { services.organizer.note("Long", null, PageType.A4) }; test.runOnIdle { model.go(Place.Note(id)) }; until("page") { tab.note.pages.value.size == 1 }; repeat(pages - 1) { test.runOnIdle { addPage(model, tab, PageType.A4) }; until("page ${it + 2}") { tab.note.pages.value.size == it + 2 } }; test.runOnIdle { tab.controller.showPage(0) }; settled(); return id }
    private val TestApp.bar get() = test.onNodeWithTag("scroll-bar")
    private fun TestApp.hasBar() = test.onAllNodesWithTag("scroll-bar").fetchSemanticsNodes().isNotEmpty()

    @Test fun `NAV-15 the scroll bar of a note is always there, and pulling it goes through the whole note`() = appTest {
        note(); val c = tab.controller; assertEquals(0f, c.scrolled); assertTrue(hasBar()); picture("scroll-top"); val h = bar.fetchSemanticsNode().size.height.toFloat()
        // By the handle: it follows the mouse and does not jump at the start.
        bar.performMouseInput { moveTo(Offset(9f, 20f)); press() }; test.waitForIdle(); assertEquals(0f, c.scrolled, "Only holding it moves nothing")
        bar.performMouseInput { moveTo(Offset(9f, h / 2)) }; test.waitForIdle(); assertTrue(abs(c.scrolled - .5f) < .1f, "${c.scrolled}"); picture("scroll-middle"); bar.performMouseInput { moveTo(Offset(9f, h + 200)) }; test.waitForIdle(); assertEquals(1f, c.scrolled, .001f); assertTrue(c.isAtEnd); assertEquals(5, c.currentPage)
        bar.performMouseInput { release() }; bar.performMouseInput { moveTo(Offset(9f, 50f)) }; test.waitForIdle(); assertEquals(1f, c.scrolled, .001f, "Released it stays")
        // Next to the handle: there at once.
        bar.performMouseInput { click(Offset(9f, h * .3f)) }; test.waitForIdle(); assertTrue(c.scrolled in .1f..<.4f, "${c.scrolled}"); settled()
        // The wheel moves it too, and it says where it is.
        val before = c.scrolled; test.onNodeWithTag("canvas").performMouseInput { moveTo(center); scroll(10f) }; until("moved by the wheel") { c.scrolled > before }; assertEquals(c.scrolled, bar.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current, .01f)
        bar.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(0f) }; test.waitForIdle(); assertEquals(0f, c.scrolled)
        // Drawn on nothing: no stroke came from all this.
        assertTrue(objects().isEmpty())
    }

    @Test fun `NAV-15 it stays when everything fits, is missing on a whiteboard, and PDFs have it too`() = appTest {
        note(1); val c = tab.controller; test.runOnIdle { c.zoomBy(.1f, 10f, 10f) }; until("everything fits") { c.shownPart == 1f }; assertTrue(hasBar()); bar.performMouseInput { click(Offset(9f, 400f)) }; test.waitForIdle(); assertEquals(0f, c.scrolled)
        val board = runBlocking { services.organizer.board("Board", null) }; test.runOnIdle { model.go(Place.Note(board)) }; until("board") { tab.controller.isBoard }; settled(); assertFalse(hasBar())
        val f = File(folder, "Long.pdf"); org.apache.pdfbox.pdmodel.PDDocument().use { d -> repeat(9) { d.addPage(org.apache.pdfbox.pdmodel.PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4)) }; d.save(f) }
        val lecture = runBlocking { services.organizer.lecture("Lecture", null) }; val pdf = runBlocking { services.organizer.file(NodeType.Pdf, "Long", lecture, services.files.add(f.path, "pdf").copy(pages = 9)) }
        test.runOnIdle { model.go(Place.Pdf(pdf)) }; until("PDF") { hasBar() }; val t = model.pdfs.getValue(pdf); bar.performMouseInput { click(Offset(9f, bar.fetchSemanticsNode().size.height - 5f)) }; until("the end") { t.current == 8 }; assertEquals(1f, t.scrolled, .02f); picture("scroll-pdf")
    }

    @Test fun `NAV-15 the tablet has no scroll bar`() = appTest(tablet = true) { note(3); assertFalse(hasBar()); picture("scroll-tablet") }

    @Test fun `SYNC-12 the status line, the message and the details show how far sending is`() { val sync = FakeSync(); appTest(sync = sync) {
        samples(); sync.isConnected.value = true; sync.state.value = SyncState.Uploading(12, 48); sees("Saving to OneDrive… 12 of 48"); picture("sending-home")
        val wait = CompletableDeferred<Unit>(); sync.wait = wait; press("Sync all"); toast("Sending your changes… 12 of 48"); sync.state.value = SyncState.Uploading(3, 17, Moved.Files, 45_000_000, 120_000_000); toast("Sending files… 3 of 17, 45 of 120 MB"); picture("sending-files")
        // A short message comes in front of it and goes again. The work is still there.
        test.runOnIdle { model.toasts.show("Something else") }; toast("Something else"); test.mainClock.advanceTimeBy(4000); toast("Sending files… 3 of 17")
        press("Hide"); until("hidden") { model.toasts.work == null }; assertTrue(model.syncing); press("Sync all"); until("again") { model.toasts.work != null }; pressTag("status"); sees("Where your notes are"); picture("sending-details"); press("Close")
        test.runOnIdle { model.go(Place.Note(named("To do").id)) }; settled(); sees("Sent 3 of 17"); picture("sending-note")
        sync.state.value = SyncState.UpToDate(0); wait.complete(Unit); toast("Synced."); assertFalse(model.syncing); assertNull(model.toasts.work)
    } }

    @Test fun `SYNC-12 closing in the middle of a large upload asks first, a small one does not`() { val sync = FakeSync(); appTest(sync = sync) {
        var closed = 0; samples(); sync.state.value = SyncState.Uploading(); test.runOnIdle { assertTrue(mayClose(model) { closed++ }) }; sync.state.value = SyncState.UpToDate(0); test.runOnIdle { assertTrue(mayClose(model) { closed++ }) }; assertNull(model.dialog)
        sync.state.value = SyncState.Uploading(12, 48); test.runOnIdle { assertFalse(mayClose(model) { closed++ }) }; sees("OneDrive is not finished yet"); picture("closing"); press("Keep the app open"); assertEquals(0, closed)
        test.runOnIdle { mayClose(model) { closed++ } }; press("Close now"); assertEquals(1, closed); assertNull(model.dialog)
        test.runOnIdle { mayClose(model) { closed++ } }; press("Close when it’s done"); sees("The app closes by itself", true); test.mainClock.advanceTimeBy(6000); test.waitForIdle(); assertEquals(1, closed)
        sync.state.value = SyncState.UpToDate(0); test.waitForIdle(); test.mainClock.advanceTimeBy(1000); test.waitForIdle(); assertEquals(1, closed, "Between two steps nothing closes"); until("closed") { closed == 2 }
    } }

    @Test fun `UI-8 work that takes longer stays visible until it is over, short work shows nothing`() = appTest {
        val go = CompletableDeferred<Unit>(); test.runOnIdle { model.launchHere { model.toasts.during("Looking for a new version…") { go.await() } } }; toast("Looking for a new version…"); test.mainClock.advanceTimeBy(20_000); toast("Looking for a new version…"); go.complete(Unit); until("gone") { model.toasts.work == null }
        val quick = CompletableDeferred<Unit>(); test.runOnIdle { model.launchHere { model.toasts.during("Deleting…", 400) { quick.await() } } }; test.mainClock.advanceTimeBy(200); test.waitForIdle(); assertNull(model.toasts.work); test.mainClock.advanceTimeBy(400); toast("Deleting…"); quick.complete(Unit); until("over") { model.toasts.work == null }
        // It also goes when the work fails or is stopped.
        val job = test.runOnIdle { model.launchHere { model.toasts.during("Stopped") { awaitCancellation() } } }; toast("Stopped"); test.runOnIdle { job.cancel() }; until("cancelled") { model.toasts.work == null }
    }

    @Test fun `UI-8 importing, files for AI and the big export say what they do and how far they are`() = appTest {
        samples(); val said = ArrayList<String>(); val parts = ArrayList<Float>(); val lecture = named("Lecture 3: Eigenvalues")
        val files = List(2) { File(folder, "Recording $it.m4a").apply { writeBytes(ByteArray(400_000)) } }
        runBlocking { withContext(Dispatchers.Default) { model.importing(files.map { PickedFile(it.name, it.path) }) { f, at -> services.files.add(f.path, "m4a") { p -> at(p); model.toasts.work?.let { w -> said += w.text; w.part?.let(parts::add) } } } } }
        assertEquals(listOf("Importing 1 of 2: “Recording 0.m4a”", "Importing 2 of 2: “Recording 1.m4a”"), said.distinct()); assertTrue(parts.max() > .9f && parts.min() < .3f); assertNull(model.toasts.work)
        val ai = ArrayList<Pair<String, Float>>(); runBlocking { withContext(Dispatchers.Default) { model.prepareForAi(lecture, library.children(lecture.id, NodeType.Note)) { t, p -> synchronized(ai) { ai += t to p } } } }
        assertEquals(ai.map { it.second }.sorted(), ai.map { it.second }, "Never backwards"); assertTrue(ai.any { "Page 1 of 1" in it.first }, "$ai"); assertEquals(1f, ai.last().second, .001f); assertTrue(ai.any { it.first.startsWith("Packing") })
        val out = ArrayList<Pair<String, Float>>(); runBlocking { withContext(Dispatchers.Default) { model.exportEverything { t, p -> synchronized(out) { out += t to p } } } }
        assertEquals(out.map { it.second }.sorted(), out.map { it.second }, "Never backwards"); assertTrue(out.first().first.startsWith("1 of 19: "), out.first().first); assertTrue(out.any { it.first.startsWith("19 of 19: ") }); assertEquals(1f, out.last().second, .001f)
        press("Settings"); press("Export"); sees("Makes one zip", true); press("Export", 1); until("exported") { platform.delivered.size == 1 }
    }

    @Test fun `UI-8 a picture that has not arrived says so in its place, and a PDF shows what OneDrive does`() { val sync = FakeSync(); appTest(sync = sync) {
        val missing = FileRef("a".repeat(64), 5_000_000, "png"); val f = File(folder, "here.png").apply { writeBytes(javax.imageio.ImageIO.getImageReadersBySuffix("png").let { val o = java.io.ByteArrayOutputStream(); javax.imageio.ImageIO.write(java.awt.image.BufferedImage(50, 50, 1), "png", o); o.toByteArray() }) }; val here = runBlocking { services.files.add(f.path, "png") }
        assertEquals("Waiting for this picture", model.pictures.imageText(missing)); assertNull(model.pictures.imageText(here))
        val id = note(1); val page = tab.note.pages.value[0]; test.runOnIdle { tab.note.edit(listOf(Draft(id, page.id, "i", Change.ObjectAdd(1, Content(image = Image(missing, IntRect(3000, 3000, 15000, 11000)))))) ) }; until("on the page") { objects().size == 1 }; settled(); picture("picture-waiting")
        sync.state.value = SyncState.Downloading(3, 17, Moved.Files, 45_000_000, 120_000_000); val lecture = runBlocking { services.organizer.lecture("Lecture", null) }; val pdf = runBlocking { services.organizer.file(NodeType.Pdf, "Far away", lecture, FileRef("b".repeat(64), 5, "pdf", 3)) }
        test.runOnIdle { model.go(Place.Pdf(pdf)) }; sees("This PDF is still waiting for OneDrive", true); sees("Getting files… 3 of 17, 45 of 120 MB"); picture("pdf-waiting")
    } }

    @Test fun `PERF-4 IMG-1 the small picture of a page has its images in it, also when one arrives later`() = appTest {
        fun png(color: Int) = File.createTempFile("color", ".png", folder).also { f -> val b = java.awt.image.BufferedImage(1200, 900, 1); for (y in 0 until 900) for (x in 0 until 1200) b.setRGB(x, y, color); javax.imageio.ImageIO.write(b, "png", f) }
        val red = runBlocking { services.files.add(png(0xC02020).path, "png") }; val blue = png(0x2020C0); val later = runBlocking { app.notetaking.data.files.HashedFiles(File(folder, "elsewhere"), Dispatchers.IO).add(blue.path, "png") }
        val id = runBlocking { services.organizer.note("Pictures", null, PageType.A4) }; val page = runBlocking { store.pages(id)[0].id }
        runBlocking { store.commit(listOf(Draft(id, page, "r", Change.ObjectAdd(1, Content(image = Image(red, IntRect(0, 0, 21000, 5000))))), Draft(id, page, "b", Change.ObjectAdd(2, Content(image = Image(later, IntRect(0, 6000, 21000, 11000))))))) }
        fun color(y: Int): Int { val i = model.previews.of(page) ?: return 0; return i.toPixelMap()[i.width / 2, i.width * y / 21000].let { (it.red * 255).toInt() shl 16 or ((it.green * 255).toInt() shl 8) or (it.blue * 255).toInt() } }
        until("a preview") { model.previews.of(page) != null }; test.waitForIdle(); assertEquals(0xC02020, color(2500), "%06X".format(color(2500))); assertEquals(0xE4E9F2, color(9800), "Not here yet")
        val part = File(folder, "part").also { blue.copyTo(it) }; assertTrue(runBlocking { services.files.accept(part.path, later.hash) }); test.runOnIdle { model.fileArrived(later.hash) }; until("the other one is in it too") { color(9800) == 0x2020C0 }; assertEquals(0xC02020, color(2500))
    }
}
