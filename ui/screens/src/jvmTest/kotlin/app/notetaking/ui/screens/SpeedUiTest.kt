package app.notetaking.ui.screens

import app.notetaking.application.*
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.testkit.handwriting
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

/**
 * The targets of section 15 that need the whole app. Here everything is drawn by the processor, not by the graphics
 * chip, and other tests run at the same time, so the limits are wide. The measured values are in docs/performance.md.
 */
class SpeedUiTest {
    private fun TestApp.time(what: String, limit: Long, act: () -> Unit, ready: () -> Boolean): Double {
        val s = System.nanoTime(); test.runOnIdle(act); val end = s + 20_000_000_000; while (true) { test.waitForIdle(); if (test.runOnIdle { ready() }) break; if (System.nanoTime() > end) fail("$what never got ready"); Thread.sleep(1); test.mainClock.advanceTimeBy(8) }
        val ms = (System.nanoTime() - s) / 1e6; println("RESULT $what: ${ms.toInt()} ms"); assertTrue(ms < limit, "$what took $ms ms"); return ms
    }

    @Test fun `PERF-4 PERF-6 a note with 100 pages opens at once, and a page gets sharp quickly`() = appTest {
        fun long(name: String) = runBlocking { val n = services.organizer.note(name, null, PageType.A4); var order = store.pages(n)[0].order; repeat(99) { val p = newId(); order = Order.between(order, null, "a"); store.commit(listOf(Draft(n, p, p, Change.PageCreate(order, PageType.A4, Edits.firstRect(PageType.A4))))) }; for ((i, p) in store.pages(n).withIndex()) store.commit(handwriting(n, p.id, i, 20).take(150)); n }
        // The first one warms up the program, like the first note of a day.
        for (name in listOf("First", "Second")) {
            val id = long(name); time("open 100 pages ($name)", 3000, { model.go(app.notetaking.application.Place.Note(id)) }) { model.tabs[id]?.controller?.let { c -> c.layout.pages.size == 100 && c.visiblePages().isNotEmpty() && !c.tiles.isBusy && c.visiblePages().all { p -> tab.note.objects(p.page.id) != null } } == true }
            val c = tab.controller; repeat(3) { i -> time("jump to page ${20 + i * 25} until it is sharp", 2000, { c.showPage(20 + i * 25) }) { !c.tiles.isBusy && c.visiblePages().all { p -> tab.note.objects(p.page.id) != null } } }
            test.runOnIdle { model.go(app.notetaking.application.Place.Home) }; test.waitForIdle()
        }
    }

    @Test fun `IMG-2 an image with 12 megapixels appears quickly`() = appTest {
        val f = File(folder, "big.jpg"); val i = BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB); val r = java.util.Random(1); val g = i.createGraphics(); repeat(3000) { g.color = java.awt.Color(r.nextInt(0xFFFFFF)); g.fillRect(r.nextInt(4000), r.nextInt(3000), r.nextInt(300), r.nextInt(300)) }; g.dispose(); ImageIO.write(i, "jpg", f)
        samples(); test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("To do").id)) }; settled()
        repeat(2) { n -> f.appendBytes(byteArrayOf(n.toByte())); platform.paste = PickedFile("big.jpg", File(folder, "copy$n.jpg").also { f.copyTo(it) }.path); val before = objects().size; time("paste 12 megapixels until something is visible", 4000, { paste(model, tab) }) { objects().size > before && objects().mapNotNull { it.content?.image?.file }.lastOrNull()?.let { model.pictures.image(it, 300) != null } == true } }
    }
}
