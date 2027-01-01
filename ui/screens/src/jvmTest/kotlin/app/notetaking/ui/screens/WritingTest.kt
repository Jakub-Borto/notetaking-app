package app.notetaking.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import app.notetaking.application.HistoryPoint
import app.notetaking.application.PickedFile
import app.notetaking.application.Place
import app.notetaking.domain.edit.visibleLines
import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.model.*
import app.notetaking.ui.canvas.*
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.*
import kotlin.test.*

/** Stage 4: everything that happens on the pages, done with mouse and keyboard like a person. */
class WritingTest {
    private fun TestApp.note(type: PageType = PageType.A4, pen: Boolean = true) { val id = runBlocking { services.organizer.note("Test", null, type) }; test.runOnIdle { model.go(Place.Note(id)) }; until("page") { tab.note.pages.value.size == 1 && tab.note.objects(tab.note.pages.value[0].id) != null && tab.controller.view.scale > 0 }; if (pen && !platform.isTablet) press("Black pen") }
    private fun TestApp.line(y: Int, x0: Int = 2000, x1: Int = 9000) = draw(0, *(x0..x1 step 500).map { it to y }.toTypedArray())
    private fun TestApp.lasso(x0: Int, y0: Int, x1: Int, y1: Int) { press("Lasso: select, move, resize or copy"); draw(0, x0 to y0, (x0 + x1) / 2 to y0, x1 to y0, x1 to (y0 + y1) / 2, x1 to y1, (x0 + x1) / 2 to y1, x0 to y1, x0 to (y0 + y1) / 2, x0 to y0 + 50) }
    private fun TestApp.keys(k: Key, times: Int = 1, ctrl: Boolean = false, shift: Boolean = false) { test.onNodeWithTag("window").performKeyInput { if (ctrl) keyDown(Key.CtrlLeft); if (shift) keyDown(Key.ShiftLeft); repeat(times) { pressKey(k) }; if (shift) keyUp(Key.ShiftLeft); if (ctrl) keyUp(Key.CtrlLeft) }; test.waitForIdle() }
    private fun near(a: Int, b: Int, by: Int = 60) = assertTrue(abs(a - b) <= by, "$a is not close to $b")

    @Test fun `SAVE-1 INK-3 INK-8 writing with every pen, undo and redo`() = appTest {
        note(); line(3000); press("Blue pen"); line(4000); press("Red pen"); line(5000)
        until("three strokes") { objects().size == 3 }
        assertEquals(services.prefs.settings.value.pens.map { it.color }, objects().map { it.content!!.ink!!.color }); assertTrue(objects()[2].inkPoints!!.width[0] > objects()[0].inkPoints!!.width[0])
        press("Undo"); until("undone") { objects().size == 2 }; press("Redo"); until("redone") { objects().size == 3 }
        settled(); assertEquals(3, runBlocking { store.objects(tab.note.pages.value[0].id) }.count { it.isShown }, "Everything is on the disk")
    }

    @Test fun `INK-3 pressing the active pen again changes it, and existing ink stays`() = appTest {
        note(); line(3000); press("Black pen, press again to change it"); press("Green pen"); press("Done"); line(4000); until("two") { objects().size == 2 }
        assertNotEquals(objects()[0].content!!.ink!!.color, objects()[1].content!!.ink!!.color)
    }

    @Test fun `INK-4 INK-5 the eraser and the right mouse button remove only what they touch, as one step`() = appTest {
        note(); line(3000); line(6000); press("Eraser: removes only what you touch"); draw(0, 5000 to 2500, 5000 to 3000, 5000 to 3500)
        until("cut") { objects().any { it.erased.count > 0 } }; val o = objects().first { it.erased.count > 0 }; assertEquals(3000, o.inkPoints!!.y[0])
        press("Black pen"); draw(0, 6000 to 5500, 6000 to 6000, 6000 to 6500, button = MouseButton.Secondary); until("both cut") { objects().all { it.erased.count > 0 } }; assertEquals(Tool.Pen::class, tab.controller.tool::class)
        press("Undo"); until("one step") { objects().count { it.erased.count > 0 } == 1 }; press("Undo"); until("all back") { objects().none { it.erased.count > 0 } }
    }

    @Test fun `OBJ-1 OBJ-2 selecting, moving, resizing, turning and deleting`() = appTest {
        note(); line(3000); line(12000)
        // Without a selection nothing moves: this draws.
        lasso(1500, 2300, 9600, 3700); until("selected") { tab.controller.select.selection?.picked?.size == 1 }; assertEquals(0.0, objects()[0].transform.e)
        Thread.sleep(50); draw(0, 5000 to 3000, 5500 to 4000, 6000 to 5000, 6000 to 5000); until("moved") { objects()[0].transform.f != 0.0 }; near(objects()[0].transform.f.toInt(), 2000); near(objects()[0].transform.e.toInt(), 1000, 80); assertEquals(0.0, objects()[1].transform.f)
        val s = tab.controller.select.selection!!; val h = tab.controller.select.handles().first { it.first == "se" }; draw(0, h.second.toInt() to h.third.toInt(), h.second.toInt() + 1500 to h.third.toInt() + 20, h.second.toInt() + 3500 to h.third.toInt() + 40)
        until("scaled") { objects()[0].transform.a > 1.2 }; near(objects()[0].bounds.x0, s.box.x0, 80)
        val t = tab.controller.select.handles().first { it.first == "turn" }; val b = tab.controller.select.selection!!.box; val r = b.centerY - t.third; draw(0, t.second.toInt() to t.third.toInt(), (b.centerX + r * .7).toInt() to (b.centerY - r * .7).toInt(), (b.centerX + r).toInt() to b.centerY)
        until("turned") { objects()[0].bounds.height > objects()[0].bounds.width }; settled(); picture("selection")
        keys(Key.Delete); until("deleted") { objects().size == 1 }; repeat(4) { press("Undo") }; until("all undone") { objects().size == 2 && objects()[0].transform.f == 0.0 }
    }

    @Test fun `OBJ-2 one piece of an erased line can be moved alone`() = appTest {
        note(); line(3000); press("Eraser: removes only what you touch"); draw(0, 5000 to 2500, 5000 to 3500); until("cut") { objects()[0].erased.count == 1 }
        lasso(5400, 2300, 9600, 3700); until("a piece") { tab.controller.select.selection?.picked?.single()?.pieces != null }
        draw(0, 7000 to 3000, 7000 to 4000, 7000 to 6000, 7000 to 6000); until("two objects") { objects().size == 2 }
        assertTrue(objects().any { it.bounds.y0 > 5000 && it.transform.f > 2500 }, objects().joinToString { "${it.bounds} ${it.transform} ${it.erased}" }); assertTrue(objects().any { it.transform.f == 0.0 }); press("Undo"); until("one again") { objects().size == 1 && objects()[0].erased.count == 1 }
    }

    @Test fun `OBJ-2 OBJ-3 copy, cut and paste, also into another note, with a picture for other apps`() = appTest {
        note(); line(3000); lasso(1500, 2300, 9600, 3700); until("selected") { tab.controller.select.selection != null }
        keys(Key.C, ctrl = true); until("picture") { platform.picture != null }; assertTrue(ImageIO.read(platform.picture!!.inputStream()).width > 100)
        keys(Key.V, ctrl = true); until("pasted") { objects().size == 2 }; keys(Key.X, ctrl = true); until("cut") { objects().size == 1 }
        val second = runBlocking { services.organizer.note("Other", null, PageType.A4) }; test.runOnIdle { model.go(Place.Note(second)) }; until("other page") { tab.note.id == second && tab.note.pages.value.isNotEmpty() }; keys(Key.V, ctrl = true); until("pasted there") { objects().size == 1 }
    }

    @Test fun `OBJ-10 a selection is duplicated next to itself, can be moved at once, and leaves the clipboard alone`() = appTest {
        note(); line(3000); lasso(1500, 2300, 9600, 3700); until("selected") { tab.controller.select.selection != null }; keys(Key.C, ctrl = true); until("copied") { platform.picture != null }; val clip = model.clip; val picture = platform.picture; val o = objects()[0]
        press("Duplicate"); until("two") { objects().size == 2 }; val d = objects().first { it.id != o.id }; assertEquals(o.content, d.content); assertEquals(o.transform.e + 500 to o.transform.f + 500, d.transform.e to d.transform.f); assertEquals(d.id, tab.controller.select.selection!!.single!!.id); settled(); picture("duplicate")
        val b = d.bounds; draw(0, b.centerX to b.centerY, b.centerX + 300 to b.centerY + 2000, b.centerX + 300 to b.centerY + 5000); until("moved") { objects().first { it.id == d.id }.transform.f > 4500 }; assertEquals(o.transform, objects().first { it.id == o.id }.transform, "The original stays")
        keys(Key.D, ctrl = true); until("three") { objects().size == 3 }; assertSame(clip, model.clip); assertSame(picture, platform.picture); press("Undo"); until("one step") { objects().size == 2 }; press("Undo"); press("Undo"); until("only the original") { objects().map { it.id } == listOf(o.id) }
    }

    @Test fun `OBJ-10 OBJ-2 several things and pieces of erased lines are duplicated as they look, and again and again`() = appTest {
        note(); line(3000); line(3600); press("Eraser: removes only what you touch"); draw(0, 5000 to 2500, 5000 to 3300); until("cut") { objects().count { it.erased.count == 1 } == 1 }; val before = objects().size
        lasso(5400, 2300, 9600, 3300); until("a piece") { tab.controller.select.selection?.picked?.single()?.pieces != null }; press("Duplicate"); until("a copy of the piece") { objects().size == before + 1 }; assertTrue(objects().last().visibleLines().all { l -> l.x.all { it > 4500 } }, "Only the piece")
        press("Undo"); until("gone") { objects().size == before }; keys(Key.A, ctrl = true); until("all") { tab.controller.select.selection?.picked?.size == 2 }; repeat(3) { n -> keys(Key.D, ctrl = true); until("copy ${n + 1}") { objects().size == before + 2 * (n + 1) } }; assertEquals(4, objects().map { it.bounds.y0 }.toSet().size / 2, "None lies on another one"); assertEquals(2, tab.controller.select.selection!!.picked.size)
        // Nothing is selected: the key does nothing.
        test.runOnIdle { tab.controller.select.clear() }; keys(Key.D, ctrl = true); test.waitForIdle(); assertEquals(before + 6, objects().size)
    }

    @Test fun `OBJ-4 OBJ-7 placing shapes goes exactly where the pen goes, and reshaping a corner snaps`() = appTest {
        note(); snapping(false); press("Shapes"); picture("shapes"); press("Rectangle"); draw(0, 3000 to 3000, 5000 to 4000, 7000 to 6000); until("placed") { objects().size == 1 }
        assertEquals("rectangle", objects()[0].shape!!.kind); near(objects()[0].bounds.x0, 3000, 80)
        press("Line"); draw(0, 9000 to 9000, 11000 to 9060, 14000 to 9100); until("a line") { objects().size == 2 }; val l = objects()[1].shape!!.corners; near(l[1], 9000, 30); near(l[3], 9100, 30); assertNotEquals(l[1], l[3], "Without snapping nothing pulls"); snapping(true)
        press("Line"); draw(0, 9000 to 12000, 12000 to 12900, 15000 to 14000); until("free line") { objects().size == 3 }; val f = objects()[2].shape!!.corners; near(f[3], 14000, 60)
        // Other shapes never snap while they are drawn, not even next to the rectangle.
        press("Circle"); draw(0, 3060 to 8000, 4000 to 9000, 5000 to 10000); until("circle") { objects().size == 4 }; near(objects()[3].shape!!.corners[0], 3060, 30); assertNotEquals(objects()[0].shape!!.corners[0], objects()[3].shape!!.corners[0]); assertTrue(tab.controller.select.guides.isEmpty())
        press("Lasso: select, move, resize or copy"); draw(0, 3000 to 4500, 3000 to 4500); until("selected by pressing") { tab.controller.select.selection?.single?.shape?.kind == "rectangle" }
        draw(0, 7000 to 6000, 7600 to 6800, 8400 to 7700); until("reshaped") { objects()[0].shape!!.corners[4] > 7900 }; assertEquals(3, objects()[0].shape!!.corners.chunked(2).count { it[0] < 7500 }, "Only one corner moved"); settled(); picture("shapes-placed")
        // The end of a line that is moved afterwards becomes level.
        press("Lasso: select, move, resize or copy"); draw(0, 11500 to 9050, 11500 to 9050); until("the line") { tab.controller.select.selection?.single?.id == objects()[1].id }; draw(0, 14000 to 9100, 14500 to 9500, 15000 to 9080); until("level") { objects()[1].shape!!.corners.let { it[1] == it[3] && it[2] > 14900 } }
    }

    @Test fun `OBJ-5 a selection becomes one of My shapes and can be placed`() = appTest {
        note(); line(3000); line(3600); lasso(1500, 2300, 9600, 4300); until("two") { tab.controller.select.selection?.picked?.size == 2 }; press("Save to My shapes"); toast("Saved to")
        press("Shapes"); press("My shape"); draw(0, 3000 to 9000, 5000 to 9500, 8000 to 10000); until("placed ${tab.controller.tool}") { objects().size == 4 }; near(objects()[2].bounds.x0, 3000, 200)
    }

    @Test fun `INK-10 holding still turns a stroke into a clean shape, and one undo brings back the stroke`() = appTest {
        note(); val c = tab.controller; val p = (0..40).map { val a = 2 * PI * it / 41; (8000 + 2500 * cos(a)).toInt() to (8000 + 2450 * sin(a)).toInt() }
        test.onNodeWithTag("canvas").performMouseInput { moveTo(screen(0, p[0].first, p[0].second)); press(); for ((x, y) in p) moveTo(screen(0, x, y)) }
        val end = System.currentTimeMillis() + 4000; while (c.quick == null && System.currentTimeMillis() < end) { Thread.sleep(60); test.mainClock.advanceTimeBy(100); test.waitForIdle() }
        assertNotNull(c.quick, "The shape appears while the pen is still down"); test.onNodeWithTag("canvas").performMouseInput { release() }
        until("a circle") { objects().singleOrNull()?.shape?.kind == "circle" }; press("Undo"); until("the stroke") { objects().singleOrNull()?.content?.ink != null }; press("Undo"); until("nothing") { objects().isEmpty() }
    }

    /** Draws, holds still until the shape is there, moves on and lifts. */
    private fun TestApp.held(drawn: List<Pair<Int, Int>>, vararg then: Pair<Int, Int>, look: () -> Unit = {}) {
        val before = objects().size; val c = tab.controller
        test.onNodeWithTag("canvas").performMouseInput { moveTo(screen(0, drawn[0].first, drawn[0].second)); press(); for ((x, y) in drawn) moveTo(screen(0, x, y)) }
        val end = System.currentTimeMillis() + 4000; while (c.quick == null && System.currentTimeMillis() < end) { Thread.sleep(60); test.mainClock.advanceTimeBy(100); test.waitForIdle() }
        assertNotNull(c.quick); test.onNodeWithTag("canvas").performMouseInput { for ((x, y) in then) moveTo(screen(0, x, y)) }; test.waitForIdle(); look()
        test.onNodeWithTag("canvas").performMouseInput { release() }; until("one more") { objects().size == before + 1 }; test.runOnIdle { assertTrue(c.select.guides.isEmpty()) }
    }
    private fun straight(x0: Int, y0: Int, x1: Int, y1: Int) = List(21) { x0 + (x1 - x0) * it / 20 to y0 + (y1 - y0) * it / 20 }
    private fun ring(x: Int, y: Int, r: Int) = (0..160).map { val a = 2 * PI * it / 161; (x + r * cos(a)).toInt() to (y + r * .98 * sin(a)).toInt() }

    @Test fun `OBJ-7 with snapping, lines and arrows from the panel become level, upright or diagonal`() = appTest {
        note(); snapping(true); fun last() = objects().last().shape!!.corners
        for ((n, x) in listOf(Triple("line", 9000 to 9100, 14000 to 9200), Triple("arrow", 3000 to 12000, 3100 to 16000), Triple("arrow-both", 9000 to 12000, 12000 to 15100)).withIndex()) {
            test.runOnIdle { tab.controller.tool = Tool.Place(x.first) }; draw(0, x.second, x.second.first + 500 to x.second.second + 700, x.third); until("line ${n + 1}") { objects().size == n + 1 }; val (x0, y0, x1, y1) = last()
            when (n) { 0 -> { assertEquals(y0, y1); near(x1, 14000, 20) }; 1 -> { assertEquals(x0, x1); near(y1, 16000, 20) }; else -> { near(x1 - x0, y1 - y0, 2); near(x1, 12050, 80) } }
        }
        press("Shapes"); press("Line"); draw(0, 3000 to 5000, 6000 to 5900, 8000 to 6500); until("free") { objects().size == 4 }; near(last()[3], 6500, 20); settled(); picture("lines-snapped"); assertTrue(tab.controller.select.guides.isEmpty())
    }

    @Test fun `INK-10 OBJ-7 with snapping, a held line becomes level, upright or diagonal, and lets go again`() = appTest {
        note(); snapping(true); held(straight(3000, 3000, 9000, 4500), 11000 to 3200) { tab.controller.quick!!.shape!!.corners.let { near(it[3], it[1], 1) } }; objects()[0].shape!!.corners.let { near(it[3], it[1], 1); near(it[2], 11000, 20) }
        held(straight(3000, 8000, 9000, 8150)); objects()[1].shape!!.corners.let { near(it[3], it[1], 1) }; held(straight(3000, 10000, 7000, 13000), 7000 to 14100); objects()[2].shape!!.corners.let { near(it[2] - it[0], it[3] - it[1], 2) }
        held(straight(12000, 10000, 12100, 15000), 12000 to 10100, 17000 to 12500); objects()[3].shape!!.corners.let { near(it[2], 17000, 20); near(it[3], 12500, 20) }
        // Off means off, also in the middle of a note.
        snapping(false); held(straight(12000, 5000, 18000, 5150)); objects()[4].shape!!.corners.let { near(it[3] - it[1], 150, 30) }
    }

    @Test fun `INK-10 OBJ-7 without snapping, a held line follows the pen exactly`() = appTest {
        note(); snapping(false); held(straight(3000, 3000, 9000, 4500), 9500 to 6000, 12000 to 9000); val l = objects()[0].shape!!; assertEquals("line", l.kind); near(l.corners[0], 3000); near(l.corners[1], 3000); near(l.corners[2], 12000); near(l.corners[3], 9000)
        // Neither when it is almost level, nor near another thing.
        held(straight(3000, 12000, 9000, 13500), 11000 to 12200); objects()[1].shape!!.corners.let { near(it[1], 12000); near(it[3], 12200); near(it[2], 11000) }
        held(straight(3000, 16000, 9000, 17500), 12060 to 19000) { assertTrue(tab.controller.select.guides.isEmpty(), "No guide"); picture("held-line") }; near(objects()[2].shape!!.corners[2], 12060, 15)
        press("Undo"); until("the drawn stroke") { objects().size == 3 && objects().count { it.content?.ink != null } == 1 }
    }

    @Test fun `INK-10 a held circle grows with the pen, and only resting changes nothing`() = appTest {
        note(); held(ring(8000, 8000, 2000)); val a = objects()[0].shape!!.corners; near(a[0], 6000, 120); near(a[2], 10000, 120)
        press("Undo"); press("Undo"); until("empty") { objects().isEmpty() }
        val p = ring(8000, 8000, 2000); held(p, 11000 to p.last().second, 13000 to p.last().second); val b = objects()[0].shape!!; assertEquals("circle", b.kind); near(b.corners[0], 6000, 120); near(b.corners[2], 13000, 200); near(b.corners[2] - b.corners[0], b.corners[3] - b.corners[1], 3)
    }

    /** Seen with a pasted photo on a long endless page: it lined up with pictures a meter above instead of the one right over it. */
    @Test fun `OBJ-7 what is on the screen wins over what is scrolled away`() = appTest {
        note(PageType.Endless); snapping(true); val p = tab.note.pages.value[0]; val c = tab.controller
        fun box(x0: Int, y0: Int, x1: Int, y1: Int) = Draft(p.note, p.id, app.notetaking.application.newId(), Change.ObjectAdd(c.nextZ(), Content(shape = Shape("rectangle", listOf(x0, y0, x1, y0, x1, y1, x0, y1), 0xFF000000.toInt(), 45)), pageRect = p.rectOp))
        // Far above: one whose left edge and one whose middle are closer than the edge of the box that can be seen.
        test.runOnIdle { tab.note.edit(listOf(box(4060, 1000, 9060, 2000), box(4840, 2500, 8840, 3000), box(4000, 25000, 12000, 27000), box(9000, 27400, 13000, 28400))) }; test.runOnIdle { c.panBy(0f, -(20000 * c.view.scale).toFloat()) }; settled(); assertTrue(screen(0, 0, 3000).y < 0, "Scrolled away")
        press("Lasso: select, move, resize or copy"); draw(0, 11000 to 28400, 11000 to 28400); until("selected") { c.select.selection != null }; val near = (8 * c.density / c.view.scale).toInt(); assertTrue(near > 130, "$near")
        draw(0, 11000 to 28000, 9000 to 28020, 11000 - 5000 + 55 to 28060); settled(); fun moved() = objects().maxBy { it.snapBox.y0 }.snapBox
        assertEquals(4000, moved().x0, "The box right above it"); picture("snap-near")
        // Where nothing on the screen is close, it still lines up with what is scrolled away (the middle of 4060 to 9060 is 6560).
        draw(0, moved().centerX to moved().y0 + 300, moved().centerX + 300 to moved().y0 + 300, moved().centerX + 560 + 20 to moved().y0 + 300); settled(); assertEquals(6560, moved().centerX)
    }

    @Test fun `OBJ-7 things line up with what is scrolled away and with the page before`() = appTest {
        note(); val c = tab.controller; press("Shapes"); press("Rectangle"); draw(0, 4000 to 2000, 6000 to 3000, 8000 to 4000); until("first") { objects().size == 1 }; val left = objects()[0].shape!!.corners[0]
        fun scroll(to: Int) { test.runOnIdle { c.panBy(0f, (-to * c.view.scale - c.view.y).toFloat()) }; settled() }
        scroll(9000); assertTrue(c.visiblePart(c.layout.pages[0])!!.y0 > 4200, "The rectangle is not on the screen")
        /** Moves the rectangle on [page] whose left edge is at [from] by its line, and puts it down almost below the first one. */
        fun move(page: Int, from: Int, y: Int) { press("Lasso: select, move, resize or copy"); draw(page, from to y, from to y); until("selected") { tab.controller.select.selection?.page == tab.note.pages.value[page].id }; draw(page, from to y, from - 500 to y + 100, left + 60 to y + 200); test.runOnIdle { tab.controller.select.clear() } }
        press("Rectangle"); draw(0, left + 1500 to 12000, 8000 to 13000, 10500 to 14000); until("second") { objects().size == 2 }; move(0, objects()[1].shape!!.corners[0], 13000); until("the same left edge") { objects()[1].snapBox.x0 == objects()[0].snapBox.x0 }
        // The page below, with the first page completely out of view.
        test.runOnIdle { addNextPage(model, tab) }; until("two pages") { tab.note.pages.value.size == 2 && tab.note.objects(tab.note.pages.value[1].id) != null }; scroll(29700 + 1200 + 4000); assertEquals(listOf(1), c.visiblePages().map { c.layout.pages.indexOf(it) })
        press("Rectangle"); draw(1, left + 1500 to 9000, 8000 to 10000, 10500 to 11000); until("on page 2") { objects(1).size == 1 }; move(1, objects(1)[0].shape!!.corners[0], 10000); until("the same left edge as on page 1") { objects(1)[0].snapBox.x0 == objects()[0].snapBox.x0 }
    }

    @Test fun `TXT-1 only the text is visible, and what is behind it shows through`() = appTest {
        note(); line(4500, 2000, 12000); press("Text box"); draw(0, 3000 to 4400, 3000 to 4400); until("editor") { tab.text != null }; test.onNodeWithTag("text-editor").performTextInput("Hi"); press("Black pen"); until("closed") { tab.text == null && objects().size == 2 }; settled()
        val o = objects().single { it.content?.text != null }; val b = o.box!!; val area = app.notetaking.domain.geometry.IntRect(b.x0 - 300, b.y0 - 300, b.x1 + 300, b.y1 + 300)
        fun look(all: List<ObjectState>) = ImageIO.read(ObjectPainter({ model.pictures }, { model.texts }).picture(tab.note.pages.value[0], all, area, 900).toPng().inputStream())
        val with = look(objects()); val without = look(objects() - o); val k = 900.0 / area.width; var changed = 0; var beyond = 0
        for (x in 0 until with.width) for (y in 0 until with.height) if (with.getRGB(x, y) != without.getRGB(x, y)) { changed++; if (x > (300 + 1400) * k) beyond++ }
        assertTrue(changed > 50, "The text is there"); assertEquals(0, beyond, "Beside the two letters nothing covers the paper or the line"); picture("text-without-box")
    }

    @Test fun `INK-11 the laser pointer fades by itself, lights up again and leaves nothing behind`() = appTest {
        note(); line(3000); until("ink") { objects().size == 1 }; val c = tab.controller; press("Laser pointer: disappears by itself");
        fun saved() = runBlocking { store.objects(tab.note.pages.value[0].id) }.size
        settled(); val before = saved()
        test.mainClock.autoAdvance = false
        fun wait(ms: Long) { test.mainClock.advanceTimeBy(ms); test.waitForIdle() }
        line(6000); wait(100); assertEquals(1, c.laser.size); assertEquals(1f, c.laserLight); picture("laser"); wait(1000); assertEquals(1f, c.laserLight, "It stays for a moment")
        wait(1500); val dim = c.laserLight; assertTrue(dim in 0.2f..0.9f, "It fades slowly: $dim"); picture("laser-fading")
        test.onNodeWithTag("canvas").performMouseInput { moveTo(screen(0, 3000, 8000)); press(); moveTo(screen(0, 5000, 8500)) }; assertEquals(1f, c.laserLight, "Everything lights up again")
        wait(6000); assertEquals(1f, c.laserLight, "It stays as long as the pen is down"); assertEquals(1, c.laser.size); test.onNodeWithTag("canvas").performMouseInput { release() }; wait(100); assertEquals(2, c.laser.size)
        wait(1600); assertEquals(2, c.laser.size); wait(2500); assertTrue(c.laser.isEmpty(), "All gone"); test.mainClock.autoAdvance = true
        settled(); assertEquals(1, objects().size); assertEquals(before, saved(), "Nothing was saved"); press("Undo"); until("undo is about the ink") { objects().isEmpty() }
        press("Black pen"); line(9000); until("the pen writes again") { objects().size == 1 }
    }

    @Test fun `NAV-14 the laptop starts with the lasso and the tablet with the pen`() { appTest { note(pen = false); assertEquals(Tool.Lasso, tab.controller.tool) }; appTest(tablet = true) { note(); assertEquals(Tool.Pen::class, tab.controller.tool::class) } }

    @Test fun `TXT-4 TXT-1 lists with Tab and Enter, buttons for the tablet, neat lines and the same in a PDF`() = appTest {
        note(); press("Text box"); draw(0, 3000 to 3000, 3000 to 3000); until("editor") { tab.text != null }
        fun write(t: String) { for (part in Regex("\\n|>|<|- |[^\\n<>]+").findAll(t).map { it.value }) when (part) { "- " -> { test.onNodeWithTag("text-editor").performTextInput("-"); test.onNodeWithTag("text-editor").performTextInput(" ") }; "\n" -> keys(Key.Enter); ">" -> keys(Key.Tab); "<" -> keys(Key.Tab, shift = true); else -> test.onNodeWithTag("text-editor").performTextInput(part) }; test.waitForIdle() }
        fun now() = tab.text!!.text.text
        write("- first point that is so long that it needs a second line in this box\n>deeper\n>deepest\n<back\n<"); assertEquals("• first point that is so long that it needs a second line in this box\n\t◦ deeper\n\t\t› deepest\n\t◦ back\n• ", now())
        picture("list-typing"); write("\nplain"); assertTrue(now().endsWith("\nplain"), now())
        press("Lists and levels"); press("Numbers"); test.onNodeWithTag("text-editor").assertIsFocused(); assertTrue(now().endsWith("\n1. plain")); press("One level deeper"); assertTrue(now().endsWith("\n\ta. plain"), now()); press("One level back"); press("Letters"); assertTrue(now().endsWith("\na) plain")); picture("list-buttons"); press("Letters"); assertTrue(now().endsWith("\nplain"))
        test.onNodeWithTag("text-editor").performKeyInput { keyDown(Key.CtrlLeft); pressKey(Key.B); keyUp(Key.CtrlLeft) }; write(" bold"); assertTrue(tab.text!!.text.spans.any { it.bold && now().substring(it.from, it.to) == " bold" }, "${tab.text!!.text.spans}")
        val text = tab.text!!.text; val w = tab.text!!.box.width; press("Black pen"); until("closed") { tab.text == null }; settled(); picture("list")
        // The second line of the first item begins below its first word, and deeper items are further to the right.
        val texts = model.texts!!; val l = texts.layout(text, w); val word = l.getHorizontalPosition(2, true); assertEquals(word, l.getLineLeft(1), 6f); val deeper = text.text.indexOf("deeper"); assertTrue(l.getHorizontalPosition(deeper, true) > word + 300); assertTrue(l.getHorizontalPosition(text.text.indexOf("deepest"), true) > l.getHorizontalPosition(deeper, true) + 300)
        assertEquals(text.text.count { it == '\n' } + 2, l.lineCount, "No empty lines in between"); val heights = List(l.lineCount) { l.getLineBottom(it) - l.getLineTop(it) }; assertTrue(heights.max() - heights.min() < 3f, "All lines are equally high: $heights"); val runs = texts.runs(text, app.notetaking.domain.geometry.IntRect(0, 0, w, 100)); assertTrue(runs.none { '\t' in it.text || '\n' in it.text || '◦' in it.text }); assertEquals(listOf(false, true, true), runs.filter { it.text.startsWith("•") }.map { it.outline > 0 }, "Full, empty, empty"); assertEquals(l.getHorizontalPosition(deeper, true) + TextBox.PAD_X, runs.single { it.text == "deeper" }.x, 1f)
    }

    @Test fun `OBJ-9 holding a finger offers to paste a selection, a text or a picture right there`() = appTest(tablet = true) {
        note(); fun hold(x: Int, y: Int) { val at = screen(0, x, y); test.runOnIdle { tab.controller.fingerHold(at.x, at.y) } }
        line(3000); lasso(1500, 2300, 9600, 3700); until("selected") { tab.controller.select.selection != null }; press("Copy"); until("copied") { platform.picture != null }
        hold(10000, 12000); sees("Paste"); picture("paste-here"); press("Paste here"); until("pasted") { objects().size == 2 }; seesNot("Paste"); near(objects()[1].bounds.centerY, 12000, 100); near(objects()[1].bounds.centerX, 10000, 100)
        platform.ownsClipboard = false; platform.pasteText = "From a website\r\nSecond line"; hold(8000, 16000); press("Paste here"); until("text") { objectsWithText().singleOrNull() == "From a website\nSecond line" }; near(objects().last().bounds.centerY, 16000, 100)
        platform.paste = PickedFile("p.png", png(100, 50).path); hold(16000, 12000); press("Paste here"); until("picture") { objects().any { it.content?.image != null } }; settled()
        // It goes away by itself as soon as something else happens.
        hold(8000, 8000); sees("Paste"); press("Black pen"); seesNot("Paste"); hold(8000, 8000); sees("Paste"); line(9000); seesNot("Paste")
        platform.paste = null; platform.pasteText = "x".repeat(20_001); hold(8000, 8000); press("Paste here"); toast("too long for one text box"); assertEquals(5, objects().size)
    }

    @Test fun `UI-7 the tab bar and the toolbar leave most of the height to the page`() = appTest(tablet = true) { note(); val top = test.onNodeWithTag("canvas").fetchSemanticsNode().boundsInRoot.top; assertTrue(top <= 96f, "$top"); settled(); picture("bars") }

    @Test fun `TXT-1 TXT-2 TXT-3 typing, formatting, saving by itself and editing again`() = appTest {
        note(); press("Text box"); draw(0, 3000 to 4000, 3000 to 4000); until("editor") { tab.text != null }
        test.onNodeWithTag("text-editor").performTextInput("Hello"); until("saved without leaving") { objectsWithText().singleOrNull() == "Hello" }
        press("Bold"); test.onNodeWithTag("text-editor").performTextInput(" world"); until("both") { objectsWithText().singleOrNull() == "Hello world" }; picture("text")
        draw(0, 3000 to 15000, 3000 to 15000); until("closed") { tab.text == null }; val o = tab.note.objects(tab.note.pages.value[0].id)!!.shown.single(); assertEquals(listOf(Span(5, 11, bold = true)), o.text.sorted.single().value.spans); assertTrue(o.box!!.height in 900..1400, "${o.box}")
        draw(0, 4000 to 4000, 4000 to 4000); until("the same box again") { tab.text?.id == o.id }; test.onNodeWithTag("text-editor").performTextInput("!"); press("Black pen"); until("saved") { objectsWithText().singleOrNull()?.contains('!') == true }
        press("Undo"); until("undo the second time of typing") { objectsWithText().singleOrNull() == "Hello world" }; press("Undo"); until("undo the box") { objectsWithText().isEmpty() }
        // An empty box leaves nothing behind.
        press("Text box"); draw(0, 3000 to 9000, 3000 to 9000); until("editor") { tab.text != null }; press("Black pen"); until("closed") { tab.text == null }; assertTrue(objects().isEmpty())
    }
    private fun TestApp.typed(text: String, x: Int = 3000, y: Int = 3000) { press("Text box"); draw(0, x to y, x to y); until("editor") { tab.text != null }; test.onNodeWithTag("text-editor").performTextInput(text); until("saved") { objectsWithText().any { it == text } } }
    private fun TestApp.snapping(on: Boolean) { if (tab.controller.snapping != on) test.onNodeWithContentDescription(if (on) "Snapping is off" else "Snapping is on").performClick(); until("snapping") { tab.controller.snapping == on } }
    private fun TestApp.box() = tab.note.objects(tab.note.pages.value[0].id)!!.shown.single { it.content?.text != null }.let { it.transform.bounds(it.box!!) }
    private val long = "Some words that need more than one line in a box, so that its height changes with its width."

    @Test fun `TXT-5 an open text box gets wider, narrower, taller and shorter with its frame`() = appTest {
        note(); snapping(false); typed(long); val b = box(); val e = tab.text!!; settled(); picture("text-frame")
        draw(0, b.x1 to b.centerY, b.x1 + 4000 to b.centerY); until("wider") { box().let { it.x0 == b.x0 && it.y0 == b.y0 && it.width in b.width + 3800..b.width + 4200 && it.height < b.height } }; assertSame(e, tab.text, "It stays open"); val wide = box()
        draw(0, wide.x1 to wide.centerY, wide.x1 - 7000 to wide.centerY); until("narrower") { box().let { it.width in wide.width - 7200..wide.width - 6800 && it.height > b.height } }; settled(); val narrow = box()
        draw(0, narrow.centerX to narrow.y1, narrow.centerX to narrow.y1 + 3000); until("taller") { box().height in narrow.height + 2800..narrow.height + 3200 }; val tall = box(); picture("text-frame-tall")
        // Typing does not make it shorter again, and it is still that tall when it is opened again.
        test.onNodeWithTag("text-editor").performTextInput("!"); until("typed") { objectsWithText().single().endsWith("!") }; assertEquals(tall, box()); press("Black pen"); until("closed") { tab.text == null }; press("Text box"); draw(0, tall.x0 + 600 to tall.y0 + 600, tall.x0 + 600 to tall.y0 + 600); until("open again") { tab.text != null }; until("as tall") { tab.text!!.shown == tall.height }
        draw(0, tall.centerX to tall.y1, tall.centerX to tall.y1 - 9000); until("as short as the text") { box().height in narrow.height - 10..narrow.height + 700 && box().y0 == tall.y0 }
        // A corner changes both, and the opposite one stays.
        val c = box(); draw(0, c.x0 to c.y0, c.x0 - 1000 to c.y0 - 1500); until("the corner") { box().let { it.x1 == c.x1 && it.y1 == c.y1 && it.x0 in c.x0 - 1200..c.x0 - 800 && it.y0 in c.y0 - 1700..c.y0 - 1300 } }
    }

    @Test fun `TXT-5 it moves with its frame and with the handle below, and each is one step for undo`() = appTest {
        note(); snapping(false); typed("Hello"); val b = box()
        draw(0, b.x0 + 1500 to b.y0 - 150, b.x0 + 2500 to b.y0 + 1850); until("the frame") { box().let { it.x0 in b.x0 + 950..b.x0 + 1050 && it.y0 in b.y0 + 1950..b.y0 + 2050 && it.width == b.width } }; val first = box(); assertNotNull(tab.text)
        draw(0, first.centerX to first.y1 + 950, first.centerX + 3000 to first.y1 + 4950); until("the handle") { box().let { it.x0 in first.x0 + 2950..first.x0 + 3050 && it.y0 in first.y0 + 3950..first.y0 + 4050 } }; val second = box(); settled(); picture("text-moved")
        // What is typed now is a step of its own.
        test.onNodeWithTag("text-editor").performTextInput(" you"); until("typed") { objectsWithText().single() == "Hello you" }; assertEquals(second, box()); press("Undo"); until("the typing") { objectsWithText().singleOrNull() == "Hello" }; assertEquals(second, box()); press("Undo"); until("the handle back") { box() == first }; press("Undo"); until("the frame back") { box() == b }; press("Undo"); until("the text") { objectsWithText().isEmpty() }
        press("Redo"); press("Redo"); until("again") { objectsWithText().size == 1 && box() == first }
    }

    @Test fun `TXT-5 dragging inside selects text, a press outside closes it, and an empty box can be moved before typing`() = appTest {
        note(); snapping(false); typed("Hello world"); val b = box(); draw(0, b.x0 + 400 to b.centerY, b.x0 + 3500 to b.centerY); assertEquals(b, box()); assertFalse(tab.text!!.field.selection.collapsed); draw(0, 15000 to 15000, 15000 to 15000); until("closed") { tab.text == null }; assertEquals(b, box())
        draw(0, 3000 to 12000, 3000 to 12000); until("a new one") { tab.text != null }; test.waitForIdle(); val e = tab.text!!; val was = e.box; draw(0, was.centerX to was.y0 + e.shown + 950, was.centerX + 2000 to was.y0 + e.shown + 2950); until("moved") { e.box.x0 in was.x0 + 1950..was.x0 + 2050 && e.box.y0 in was.y0 + 1950..was.y0 + 2050 }; assertEquals(1, objectsWithText().size, "Nothing is saved without text")
        draw(0, e.box.x1 to e.box.y0 + e.shown / 2, e.box.x1 - 3000 to e.box.y0 + e.shown / 2); val placed = e.box; assertTrue(placed.width in was.width - 3200..was.width - 2800); test.onNodeWithTag("text-editor").performTextInput("New"); until("there") { objectsWithText().size == 2 }; val o = tab.note.objects(tab.note.pages.value[0].id)!!.shown.first { it.text.sorted[0].value.text == "New" }; assertEquals(placed.x0 to placed.y0, o.box!!.x0 to o.box!!.y0); assertEquals(placed.width, o.box!!.width)
    }

    @Test fun `TXT-5 OBJ-7 it snaps to other things, with a guide`() = appTest {
        note(); snapping(true); typed("One", 3000, 3000); press("Black pen"); until("closed") { tab.text == null }; typed("Two", 6000, 9000); val (one, two) = tab.note.objects(tab.note.pages.value[0].id)!!.shown.sortedBy { it.box!!.y0 }.map { it.box!! }
        val near = (4 * tab.controller.density / tab.controller.view.scale).toInt(); draw(0, two.x0 + 1500 to two.y0 - 150, two.x0 + 1500 + (one.x0 - two.x0) + near to two.y0 + 850); until("the same left edge") { tab.note.objects(tab.note.pages.value[0].id)!!.shown.maxOf { it.transform.bounds(it.box!!).y0 } > two.y0 + 500 }
        assertEquals(one.x0, tab.note.objects(tab.note.pages.value[0].id)!!.shown.maxBy { it.transform.bounds(it.box!!).y0 }.let { it.transform.bounds(it.box!!).x0 }); assertTrue(tab.controller.select.guides.isEmpty(), "The guide goes away")
    }

    @Test fun `TXT-5 a box that was turned or made larger with the lasso keeps that`() = appTest {
        note(); snapping(false); typed(long, 6000, 9000); press("Black pen"); until("closed") { tab.text == null }; val p = tab.note.pages.value[0]; val o = tab.note.objects(p.id)!!.shown.single(); val turned = Affine.scale(1.3, 1.3, 6000.0, 9000.0).then(Affine.rotate(.4, 6000.0, 9000.0))
        test.runOnIdle { tab.note.edit(listOf(objectDraft(o, Change.ObjectMove(turned, p.rectOp)))) }; settled()
        fun now() = tab.note.objects(p.id)!!.shown.single()
        fun at(x: Int, y: Int) = now().transform.let { m -> m.x(x.toDouble(), y.toDouble()).toInt() to m.y(x.toDouble(), y.toDouble()).toInt() }
        val b = o.box!!; press("Text box"); draw(0, at(b.centerX, b.centerY), at(b.centerX, b.centerY)); until("open") { tab.text != null }; settled(); picture("text-turned"); val from = at(b.x1, b.centerY); val to = at(b.x1 + 2000, b.centerY); draw(0, from, to); until("wider") { now().box!!.width in b.width + 1900..b.width + 2100 }; assertEquals(turned, now().transform); assertEquals(b.x0 to b.y0, now().box!!.let { it.x0 to it.y0 })
        val q = now().box!!; val grip = at(q.centerX, q.y1 + 950); draw(0, grip, grip.first + 1000 to grip.second - 2000); until("moved") { now().transform.let { it.e - turned.e in 950.0..1050.0 && it.f - turned.f in -2050.0..-1950.0 } }; assertEquals(listOf(turned.a, turned.b, turned.c, turned.d), now().transform.let { listOf(it.a, it.b, it.c, it.d) }); assertEquals(q, now().box)
    }

    @Test fun `TXT-5 UI-5 a finger drags the frame on the tablet, also when the page is small, and the page stays`() = appTest(tablet = true) {
        note(); snapping(false); typed("Hello"); val b = box(); val c = tab.controller; test.runOnIdle { c.zoomBy(.6f, c.width / 2f, 100f) }; settled(); val y = c.view.y; val p = c.layout.pages[0]
        fun px(x: Int, y: Int) = androidx.compose.ui.geometry.Offset(c.originX(p) + (x * c.view.scale).toFloat(), c.originY(p) + (y * c.view.scale).toFloat())
        val from = px(b.centerX, b.y1 + 950); val to = px(b.centerX + 3000, b.y1 + 4950)
        test.onNodeWithTag("canvas").performMouseInput { exit() }; test.onNodeWithTag("canvas").performTouchInput { down(from); for (i in 1..10) moveTo(from + (to - from) * (i / 10f)); up() }; until("moved") { box().let { it.x0 in b.x0 + 2900..b.x0 + 3100 && it.y0 in b.y0 + 3900..b.y0 + 4100 } }; assertEquals(y, c.view.y); picture("text-frame-small")
    }

    private fun TestApp.objectsWithText() = tab.note.objects(tab.note.pages.value[0].id)?.shown.orEmpty().filter { it.content?.text != null }.map { it.text.sorted[0].value.text }

    private fun png(w: Int, h: Int) = File.createTempFile("test", ".png").apply { deleteOnExit(); ImageIO.write(BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().run { color = java.awt.Color.ORANGE; fillRect(0, 0, w, h); color = java.awt.Color.BLUE; fillRect(0, 0, w / 2, h / 2); dispose() } }, "png", this) }

    @Test fun `TXT-3 SAVE-1 typing without any pause is saved while typing`() = appTest {
        note(); press("Text box"); draw(0, 4000 to 4000, 4000 to 4000); until("editor") { tab.text != null }
        // A letter every fifth of a second, for eight seconds.
        test.mainClock.autoAdvance = false
        repeat(40) { test.onNodeWithTag("text-editor").performTextInput("a"); test.mainClock.advanceTimeBy(200) }
        test.mainClock.autoAdvance = true; val written = runBlocking { store.objects(tab.note.pages.value[0].id) }.singleOrNull { it.content?.text != null }?.text?.sorted?.first()?.value?.text.orEmpty()
        assertTrue(written.length >= 25, "After 40 letters only ${written.length} were on the disk")
    }

    @Test fun `MERGE-5 a version that arrives while typing in the same text box is not replaced`() = appTest {
        note(); press("Text box"); draw(0, 4000 to 4000, 4000 to 4000); until("editor") { tab.text != null }; test.onNodeWithTag("text-editor").performTextInput("Hello"); val page = tab.note.pages.value[0]
        fun box() = objects().single { it.content?.text != null }
        until("saved") { box().text.sorted.first().value.text == "Hello" }; settled()
        val c = Change.TextSet(RichText("from the tablet"), box().text.versions.keys.toList())
        runBlocking { store.merge(listOf(Op(OpId("tablet", 1), System.currentTimeMillis() shl 16, "g", page.note, box().id, Change.kindOf(c), Change.encode(c), page = page.id))) }
        until("it is here") { box().text.sorted.any { it.value.text == "from the tablet" } }
        test.onNodeWithTag("text-editor").performTextInput(" you"); until("saved") { box().text.sorted.any { it.value.text == "Hello you" } }; press("Black pen")
        assertEquals(setOf("Hello you", "from the tablet"), box().text.sorted.map { it.value.text }.toSet())
    }

    @Test fun `IMG-1 IMG-2 an image from a file and from the clipboard, stored unchanged`() = appTest {
        note(); val f = png(4000, 3000); platform.picks = listOf(PickedFile("photo.png", f.path)); press("Add an image"); val start = System.nanoTime(); press("Choose an image"); until("on the page") { objects().size == 1 }
        val ms = (System.nanoTime() - start) / 1_000_000; val o = objects()[0]; assertContentEquals(f.readBytes(), File(services.files.path(o.content!!.image!!.file.hash)!!).readBytes(), "Byte for byte the same"); assertEquals(4.0 / 3, o.bounds.width.toDouble() / o.bounds.height, .01)
        println("12 megapixels: $ms ms"); settled(); Thread.sleep(500); settled(); picture("image")
        platform.paste = PickedFile("p.png", png(100, 50).path); platform.ownsClipboard = false; keys(Key.V, ctrl = true); until("pasted") { objects().size == 2 }
        platform.picks = listOf(PickedFile("broken.png", File.createTempFile("broken", ".png").apply { writeText("no image") }.path)); press("Add an image"); press("Choose an image"); toast("is not an image that can be read"); assertEquals(2, objects().size)
    }

    @Test fun `PAGE-3 PAGE-5 PAGE-6 dragging an edge cuts, one undo brings everything back`() = appTest {
        note(PageType.Custom); line(3000, 2000, 19000); val id = tab.note.pages.value[0].id; val before = tab.controller.originX(tab.controller.layout.pages[0]); val h = test.onNodeWithTag("handle-e-$id").fetchSemanticsNode().boundsInRoot.center
        test.onNodeWithTag("window").performMouseInput { moveTo(h); press(); moveTo(h - Offset(50f, 0f)); moveTo(h - Offset(200f, 0f)) }; test.waitForIdle(); sees("× 297 mm", true); picture("resize")
        assertEquals(before, tab.controller.originX(tab.controller.layout.pages[0]), "The opposite edge stays in place while dragging"); assertTrue(objects()[0].erased.isEmpty, "Nothing is deleted while dragging")
        test.onNodeWithTag("window").performMouseInput { release() }; toast("Everything outside the page was deleted."); assertTrue(objects()[0].erased.count == 1); val w = tab.note.pages.value[0].rect.width; assertTrue(w < 17000)
        press("Undo", 1); until("back") { tab.note.pages.value[0].rect.width == 21000 && objects()[0].erased.isEmpty }
        test.onNodeWithTag("handle-s-$id").requestFocus(); keys(Key.DirectionUp, 2); until("arrow keys") { tab.note.pages.value[0].rect.height == 28700 }
    }

    @Test fun `PAGE-7 PAGE-8 PAGE-9 PAGE-10 PAGE-11 adding, changing, copying, reordering and deleting pages`() = appTest {
        note(); line(3000); sees("Page 1 of 1"); press("Show all pages"); press("Page"); press("Endless A4"); until("two") { tab.note.pages.value.map { it.type } == listOf(PageType.A4, PageType.Endless) }; sees("Page 2 of 2")
        press("Page 1, A4"); until("jumped") { tab.controller.currentPage == 0 }; press("More"); press("Copy this page"); until("copied") { tab.note.pages.value.size == 3 }; assertEquals(PageType.A4, tab.note.pages.value[1].type); until("its content") { test.runOnIdle { tab.controller.showPage(1) }; tab.note.objects(tab.note.pages.value[1].id)?.shownCount == 1 }
        val endless = tab.note.pages.value[2].id; test.runOnIdle { movePage(model, tab, tab.note.pages.value[2], 0) }; until("first now") { tab.note.pages.value[0].id == endless }
        test.runOnIdle { tab.controller.showPage(1) }; press("More"); press("Delete this page"); until("deleted") { tab.note.pages.value.size == 2 }; toast("Page moved to the bin"); until("listed") { model.binItems.size == 1 }
        press("Home"); press("Bin"); sees("Page from Test"); picture("bin-page"); press("Restore"); until("restored") { model.binItems.isEmpty() }; test.runOnIdle { model.go(Place.Note(named("Test").id)) }; until("at its place") { tab.note.pages.value.size == 3 && tab.note.pages.value[1].type == PageType.A4 }
        test.runOnIdle { tab.controller.showPage(1) }; press("More"); press("Change page type"); press("Custom size"); until("changed") { tab.note.pages.value[1].type == PageType.Custom }
    }

    @Test fun `PAGE-2 an endless page grows while writing near its end`() = appTest { note(PageType.Endless); val h = tab.note.pages.value[0].rect.height; test.runOnIdle { tab.controller.panBy(0f, -5000f) }; settled(); draw(0, 3000 to 26000, 5000 to 26000, 7000 to 26000); until("grown") { tab.note.pages.value[0].rect.height > h }; press("Undo"); until("back") { tab.note.pages.value[0].rect.height == h && objects().isEmpty() } }

    @Test fun `SAVE-2 SAVE-4 saving marks a point, and going back restores exactly that and can be undone`() = appTest {
        note(); line(3000); line(4000); keys(Key.S, ctrl = true); toast("Saved on this device"); val then = objects().map { it.id }.toSet()
        press("Eraser: removes only what you touch"); draw(0, 5000 to 2500, 5000 to 4500); until("cut") { objects().all { it.erased.count == 1 } }; press("Black pen"); line(9000); until("three") { objects().size == 3 }
        press("More"); press("Version history"); sees("Saved by you"); picture("history"); pressFirst("Preview"); sees("Restore this version"); Thread.sleep(300); picture("history-preview"); press("Restore this version")
        until("restored") { objects().map { it.id }.toSet() == then && objects().all { it.erased.isEmpty } }; toast("The note is back to that version"); press("Undo", 0); until("undone") { objects().size == 3 && objects().count { it.erased.count == 1 } == 2 }
        assertTrue(runBlocking { store.history(tab.note.id) }.any { it.reason == HistoryPoint.Reason.BeforeRestore })
    }

    @Test fun `SAVE-4 the version from before writing has nothing newer in it, also when it is kept late`() = appTest {
        // A slow computer: the note is open and the user writes, saves and writes again, and only then the app gets to it.
        note(); settled(); val id = tab.note.id; runBlocking { while (store.history(id).isEmpty()) kotlinx.coroutines.delay(5) }; val open = Opening(store.seen, services.nowMs() + 1, (services.nowMs() + 1) shl 16); Thread.sleep(5)
        line(3000); keys(Key.S, ctrl = true); toast("Saved on this device"); until("kept") { runBlocking { store.history(id) }.size == 2 }; line(4000); settled(); runBlocking { model.keepOpening(id, open) }
        val h = runBlocking { store.history(id) }; assertEquals(listOf(HistoryPoint.Reason.SavedByUser, HistoryPoint.Reason.SessionStart), h.take(2).map { it.reason }); assertEquals(open.seen.devices, h[1].seen.devices)
        // Nothing has changed since the last one: no second one.
        runBlocking { model.keepOpening(id, Opening(store.seen, services.nowMs() + 1, 0)) }; assertEquals(h.size, runBlocking { store.history(id) }.size)
    }

    @Test fun `NAV-13 INK-9 Ctrl+Tab, Ctrl+W, zoom, and undo that belongs to each note`() = appTest {
        note(); line(3000); val a = tab.note.id; val other = runBlocking { services.organizer.note("Second", null, PageType.A4) }; test.runOnIdle { model.go(Place.Note(other)) }; until("open") { tab.note.id == other && tab.note.pages.value.isNotEmpty() }; press("Black pen"); line(5000); until("written") { objects().size == 1 }
        keys(Key.Tab, ctrl = true); until("first") { tab.note.id == a }; keys(Key.Z, ctrl = true); until("only here") { objects().isEmpty() }; keys(Key.Tab, ctrl = true); until("second") { tab.note.id == other }; assertEquals(1, objects().size)
        val s = tab.controller.view.scale; test.onNodeWithTag("canvas").performMouseInput { moveTo(center) }; test.onNodeWithTag("window").performKeyInput { keyDown(Key.CtrlLeft) }; test.onNodeWithTag("canvas").performMouseInput { scroll(-3f) }; test.onNodeWithTag("window").performKeyInput { keyUp(Key.CtrlLeft) }; until("zoomed") { tab.controller.view.scale > s }
        keys(Key.W, ctrl = true); until("closed") { model.nav.place == Place.Note(a) }
    }

    @Test fun `PERF-6 when saving fails the note stays in memory, the error opens, and trying again saves it`() = appTest {
        note(); val broken = tab.note; line(3000); settled(); runBlocking { (store as app.notetaking.data.storage.SqlStore).breakWrites = true }
        draw(0, 2000 to 5000, 5000 to 5000); test.waitUntil(timeoutMillis = 8000) { errors.shown.value != null }; assertContains(errors.shown.value!!.report.what, "couldn't be saved"); assertTrue(broken.hasUnsaved); assertEquals(2, objects().size, "It is still on the page")
        (store as app.notetaking.data.storage.SqlStore).breakWrites = false; test.onNodeWithText("Try again").performClick(); until("saved") { !broken.hasUnsaved }; assertEquals(2, runBlocking { store.objects(broken.pages.value[0].id) }.count { it.isShown })
    }
}
