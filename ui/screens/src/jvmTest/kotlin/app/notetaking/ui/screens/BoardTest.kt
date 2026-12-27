package app.notetaking.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import java.io.File
import kotlin.math.abs
import kotlin.test.*

/** The whiteboard (PAGE-15). */
class BoardTest {
    private fun TestApp.board(): Id { if (model.nav.place != Place.Home) press("Home"); press("New"); press("Whiteboard"); type("Name", "Ideas"); picture("board-new"); press("Create whiteboard"); until("open") { model.nav.place is Place.Note && tab.controller.board != null && tab.controller.view.scale > 0 }; settled(); return named("Ideas").id }
    private fun TestApp.see(x: Int, y: Int) { test.runOnIdle { val c = tab.controller; val p = c.board!!; c.panBy(c.width / 2f - c.originX(p) - (x * c.view.scale).toFloat(), c.height / 2f - c.originY(p) - (y * c.view.scale).toFloat()) }; settled() }
    private fun TestApp.line(x: Int, y: Int) = draw(0, x to y, x + 2000 to y + 500, x + 4000 to y)
    private fun TestApp.none(text: String) = assertEquals(0, test.onAllNodes(hasContentDescription(text) or hasText(text)).fetchSemanticsNodes().size, text)

    @Test fun `PAGE-15 NAV-10 writing in every direction, far away, and finding everything again`() = appTest {
        val id = board(); val c = tab.controller; assertEquals(1.0, c.zoom, .01); for (t in listOf("Add lecture slides", "Show all pages", "Page 1 of 1", "Other page type")) none(t); press("Black pen")
        line(-2000, -1000); until("in the middle") { objects().size == 1 }
        // Up and to the left, where a page would have ended.
        see(-300_000, -200_000); line(-300_000, -200_000); until("far away") { objects().size == 2 }; val far = objects().last().bounds; assertTrue(abs(far.x0 + 300_000) < 150 && abs(far.y0 + 200_000) < 150, "Exactly where the pen was: $far"); see(250_000, 180_000); line(250_000, 180_000); until("on the other side") { objects().size == 3 }; settled(); picture("board-far")
        press("Show everything"); until("all of it") { c.visiblePart(c.board!!)!!.contains(Edits.used(objects())) }; assertTrue(c.zoom < .1); settled(); picture("board-all"); test.onNodeWithTag("board-bar").assertExists()
        press("Larger"); press("Larger"); val z = c.zoom; press("Smaller"); assertTrue(c.zoom < z); repeat(40) { press("Smaller") }; assertEquals(.03, c.zoom, .001); settled()
        // Erasing, selecting and undo work out there too.
        see(-300_000, -200_000); test.runOnIdle { c.zoomBy((1 / c.zoom).toFloat(), c.width / 2f, c.height / 2f) }; see(-300_000, -200_000); press("Eraser: removes only what you touch"); draw(0, -298_000 to -200_500, -298_000 to -199_000); until("cut") { objects().any { it.erased.count == 1 } }; press("Undo"); until("whole") { objects().all { it.erased.isEmpty } }
        // Everything is still there after closing the note, and it opens with everything in view.
        settled(); press("Close tab Ideas"); until("closed") { model.tabs.isEmpty() }; test.runOnIdle { model.go(Place.Note(id)) }; until("open again") { tab.controller.board != null && tab.controller.view.scale > 0 && objects().size == 3 }; assertTrue(tab.controller.visiblePart(tab.controller.board!!)!!.contains(Edits.used(objects())))
    }

    @Test fun `PAGE-15 PERF-5 the board looks the same far from the middle, and the grid gets wider from far away`() = appTest {
        board(); val c = tab.controller; press("Black pen")
        fun shot(x: Int, y: Int): androidx.compose.ui.graphics.PixelMap { see(x, y); line(x - 2000, y); settled(); test.runOnIdle { c.hoverEnd() }; Thread.sleep(150); settled(); return test.onNodeWithTag("canvas").captureToImage().toPixelMap() }
        // Steps of 5 mm that also are whole pixels at this size would be luck, so small differences at edges are allowed.
        val near = shot(0, 0); val far = shot(4_000_000, -4_000_000); var different = 0; for (x in 0 until near.width step 3) for (y in 0 until near.height step 3) { val a = near[x, y]; if ((-1..1).none { dx -> (-1..1).none { dy -> val b = far[(x + dx).coerceIn(0, near.width - 1), (y + dy).coerceIn(0, near.height - 1)]; abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) < .5f }.not() }) different++ }
        assertTrue(different < near.width * near.height / 9 / 200, "$different of ${near.width * near.height / 9} places look different")
        fun lines(): Int { settled(); val p = test.onNodeWithTag("canvas").captureToImage().toPixelMap(); val y = p.height / 3; return (1 until p.width).count { p[it, y] != androidx.compose.ui.graphics.Color.White && p[it - 1, y] == androidx.compose.ui.graphics.Color.White } }
        test.runOnIdle { c.zoomBy(.2f, 600f, 300f) }; see(1_000_000, 1_000_000); val n = lines(); assertTrue(n in 10..110, "$n lines of the grid"); picture("board-grid")
    }

    @Test fun `PAGE-15 moving with the mouse wheel and pulling never adds a page or ends`() = appTest(tablet = true) {
        board(); val c = tab.controller; val before = c.docY(0f); test.onNodeWithTag("canvas").performMouseInput { moveTo(center); repeat(5) { scroll(10f) } }; test.waitForIdle(); assertTrue(c.docY(0f) > before + 10_000); assertFalse(c.isAtEnd)
        test.runOnIdle { repeat(3000) { c.panBy(-4000f, -4000f) } }; assertTrue(c.docX(c.width.toFloat()) <= c.board!!.rect.x1 + 1 && c.docY(c.height.toFloat()) <= c.board!!.rect.y1 + 1, "Even 50 meters away it only stops"); assertFalse(c.isAtEnd); assertEquals(1, tab.note.pages.value.size)
        press("Show everything"); until("back") { c.visiblePart(c.board!!)!!.contains(0.0, 0.0) }; press("More"); none("Change page type"); none("Copy this page"); none("Delete this page"); sees("Move whiteboard to bin")
    }

    @Test fun `PAGE-15 PDF-7 AI-2 SAVE-6 pictures, PDFs and files show what is on the board`() = appTest {
        val id = board(); press("Black pen"); line(-3000, -1000); see(60_000, 1000); line(60_000, 1000); until("two") { objects().size == 2 }; settled()
        press("Export as PDF"); sees("One page, as large as everything", true); none("Choose pages"); picture("board-export"); press("Export PDF"); until("delivered") { platform.delivered.size == 1 }; val used = Edits.used(objects())
        Loader.loadPDF(File(platform.delivered[0].path)).use { d -> assertEquals(1, d.numberOfPages); val m = d.getPage(0).mediaBox; assertEquals(used.width / 100.0, m.width * 25.4 / 72, .5); assertEquals(used.height / 100.0, m.height * 25.4 / 72, .5) }
        // Larger than PDF programs can open: made smaller, with everything on it.
        see(2_000_000, 0); line(2_000_000, 0); until("three") { objects().size == 3 }; settled(); val big = File(folder, "big.pdf"); runBlocking { model.writePdf(id, big.path, false, true) }
        Loader.loadPDF(big).use { d -> val m = d.getPage(0).mediaBox; assertTrue(m.width <= 14400 && m.width > 14000, "${m.width}"); assertEquals(Edits.used(objects()).let { it.width.toFloat() / it.height }, m.width / m.height, 2f) }
        val image = runBlocking { services.pdf.render(big.path, 0, 4000)!! }; fun ink(from: Int, to: Int) = (0 until image.height).any { y -> (from until to).any { x -> image.argb[y * image.width + x] and 0xFF < 254 } }
        assertTrue(ink(0, 200) && ink(3900, 4000), "The first and the last line are there")
        val json = noteJson("Ideas", runBlocking { store.pages(id).map { it to store.objects(it.id) } }) { it }; assertContains(json, "\"type\":\"whiteboard\"")
        // The card on Home shows the whole board, and the lecture names it.
        press("Home"); until("preview") { model.previews.of(store.let { s -> runBlocking { s.pages(id)[0].id } }) != null }; Thread.sleep(300); picture("board-home")
    }

    @Test fun `PAGE-15 OBJ-2 TXT-1 the lasso, text and copying from a page to a board`() = appTest {
        val a = runBlocking { services.organizer.note("Page", null, PageType.A4) }; test.runOnIdle { model.go(Place.Note(a)) }; settled(); press("Black pen"); draw(0, 3000 to 3000, 6000 to 3500); until("ink") { objects().size == 1 }; press("Lasso: select, move, resize or copy"); test.onNodeWithTag("window").performKeyInput { keyDown(Key.CtrlLeft); pressKey(Key.A); pressKey(Key.C); keyUp(Key.CtrlLeft) }; until("copied") { model.clip != null }
        val id = board(); see(-90_000, 40_000); test.onNodeWithTag("window").performKeyInput { keyDown(Key.CtrlLeft); pressKey(Key.V); keyUp(Key.CtrlLeft) }; until("pasted") { objects().size == 1 }; assertTrue(abs(objects()[0].bounds.centerX + 90_000) < 25_000, "${objects()[0].bounds}")
        press("Text box"); draw(0, -95_000 to 45_000, -95_000 to 45_000); until("editor") { tab.text != null }; test.onNodeWithTag("text-editor").performTextInput("Far away"); press("Black pen"); until("text") { objects().any { it.text.sorted.firstOrNull()?.value?.text == "Far away" } }; settled(); picture("board-text")
        // A page cannot be copied into it.
        test.runOnIdle { model.go(Place.Note(a)) }; settled(); test.runOnIdle { copyPage(model, tab, tab.note.pages.value[0], model.tabs.getValue(id)) }; toast("A whiteboard has no pages"); assertEquals(1, runBlocking { store.pages(id) }.size)
    }
}
