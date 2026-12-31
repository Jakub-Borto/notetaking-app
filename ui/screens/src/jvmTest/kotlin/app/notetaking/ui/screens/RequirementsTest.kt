package app.notetaking.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.*
import app.notetaking.ui.design.Colors
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.*

/** Requirements that no other test names. */
@OptIn(ExperimentalTestApi::class)
class RequirementsTest {
    private val root = File(System.getProperty("repo.root"))
    private fun sources() = listOf("core", "data", "ui", "app").flatMap { File(root, it).walkTopDown().onEnter { d -> d.name != "build" }.filter { it.extension == "kt" && "Main" in it.path || it.extension == "kt" && "jvmShared" in it.path || it.extension == "kt" && "/main/" in it.path.replace('\\', '/') } }
    private fun TestApp.note(name: String) { test.runOnIdle { model.go(app.notetaking.application.Place.Note(named(name).id)) }; settled() }

    @Test fun `AI-7 QS-9 GRADE-1 DATA-5 the app talks to Microsoft and the releases page only, and to Anthropic from one place`() {
        val hosts = sources().flatMap { f -> Regex("https?://([A-Za-z0-9.-]+)").findAll(f.readText()).map { it.groupValues[1] } }.toSet()
        assertEquals(setOf("graph.microsoft.com", "login.microsoftonline.com", "localhost", "api.anthropic.com"), hosts - "github.com")
        assertEquals(listOf("HaikuGrader.kt"), sources().filter { "api.anthropic.com" in it.readText() }.map { it.name })
    }

    @Test fun `UI-1 UI-2 UI-4 the colors of the SPEC, always dark, with enough contrast`() {
        val spec = File(root, "docs/SPEC.md").readText(); fun hex(c: Color) = "#%02X%02X%02X".format((c.red * 255 + .5).toInt(), (c.green * 255 + .5).toInt(), (c.blue * 255 + .5).toInt())
        for (c in listOf(Colors.Sidebar, Colors.SidebarSelected, Colors.Screen, Colors.Card, Colors.Toolbar, Colors.Desk, Colors.Line, Colors.Text, Colors.Quiet, Colors.Highlight, Colors.OnHighlight, Colors.Active, Colors.OnActive, Colors.Ok, Colors.Bad, Colors.Page, Colors.Grid)) assertTrue(hex(c) in spec, hex(c))
        fun light(c: Color): Double { fun x(v: Float) = if (v <= .03928) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
            return .2126 * x(c.red) + .7152 * x(c.green) + .0722 * x(c.blue) }
        fun contrast(a: Color, b: Color) = (max(light(a), light(b)) + .05) / (min(light(a), light(b)) + .05)
        for (back in listOf(Colors.Sidebar, Colors.SidebarSelected, Colors.Screen, Colors.Card, Colors.Toolbar, Colors.Desk, Colors.Hover)) for (t in listOf(Colors.Text, Colors.Quiet, Colors.Bad)) assertTrue(contrast(t, back) >= 4.5, "${hex(t)} on ${hex(back)}: ${contrast(t, back)}")
        assertTrue(contrast(Colors.OnHighlight, Colors.Highlight) >= 4.5); assertTrue(contrast(Colors.OnActive, Colors.Active) >= 4.5)
        // No light mode anywhere.
        assertTrue(sources().none { "isSystemInDarkTheme" in it.readText() })
    }

    @Test fun `UI-3 font, icons and libraries come with their licenses`() {
        val l = File(root, "ui/design/src/commonMain/composeResources/files/licenses"); assertTrue("SIL OPEN FONT LICENSE" in File(l, "figtree.txt").readText().uppercase()); assertTrue("ISC" in File(l, "lucide.txt").readText()); val all = File(l, "libraries.txt").readText(); for (x in listOf("ktor", "javafx-media", "tink", "pdfbox", "msal", "zxing", "sqlite-jdbc", "Apache License", "GNU GENERAL PUBLIC LICENSE")) assertTrue(x in all, x); assertFalse("UNKNOWN" in all)
    }

    @Test fun `UI-4 everything that can be pressed is large enough for a finger and has a name`() = appTest(tablet = true) {
        samples(); val small = LinkedHashSet<String>(); fun check(where: String) {
            test.waitForIdle(); for (n in test.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
                val b = n.boundsInRoot; if (b.width < 1 || b.height < 1 || b.bottom > 799 || b.top < 1 || b.right > 1279) continue
                val name = n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { emptyList() }.joinToString() + n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString { it.text }
                assertTrue(name.isNotBlank() || n.config.contains(androidx.compose.ui.semantics.SemanticsProperties.TestTag), "Something without a name in $where at $b"); if (b.height < 43.5f || b.width < 43.5f) small += "“$name” in $where: ${b.width} × ${b.height}"
            }
        }
        check("Home"); press("Settings"); check("Settings"); press("Home"); press("Bin"); check("Bin"); test.runOnIdle { model.go(app.notetaking.application.Place.Inside(named("Lecture 3: Eigenvalues").id)) }; check("a lecture"); note("Eigenvalues"); check("a note"); press("Show all pages"); check("the page overview"); assertEquals("", small.joinToString("\n"))
    }

    @Test fun `NAV-4 a folder shows its prompt, lectures, subfolders and notes`() = appTest { samples(); test.runOnIdle { model.go(app.notetaking.application.Place.Inside(named("Algebra").id)) }; for (t in listOf("This folder’s own prompt", "Lecture 1: Vectors", "Old exams", "Formula sheet")) sees(t, true) }

    @Test fun `NAV-7 NAV-9 folders slide in over a note, and Back, Slides and Sync belong to the open tab`() = appTest {
        samples(); note("Formula sheet"); test.onAllNodesWithTag("folders-panel").assertCountEquals(0); val before = tab.controller.view; press("Folders"); test.onNodeWithTag("folders-panel").assertExists(); assertEquals(before, tab.controller.view); picture("folders-in-note")
        // This list has the notes too.
        press("Expand Personal"); sees("To do"); test.runOnIdle { model.foldersOpen = false; model.go(app.notetaking.application.Place.Note(named("Eigenvalues").id)) }; settled()
        press("Add lecture slides"); sees("Lecture 3 slides"); test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("Formula sheet").id)) }; settled(); seesNot("Lecture 3 slides"); sees("Slides")
    }

    @Test fun `BIN-6 a deleted stroke does not go to the bin, and undo brings it back`() = appTest {
        samples(); note("To do"); press("Black pen"); val n = objects().size; draw(0, 3000 to 14300, 9000 to 14400); until("drawn") { objects().size == n + 1 }; press("Lasso: select, move, resize or copy"); draw(0, 2000 to 13800, 11000 to 13800, 11000 to 14900, 2000 to 14900, 2000 to 13800); until("selected") { tab.controller.select.selection != null }
        test.runOnIdle { tab.controller.select.delete() }; until("deleted") { objects().size == n }; settled(); assertTrue(model.binItems.isEmpty()); press("Undo"); until("back") { objects().size == n + 1 }
    }

    @Test fun `PAGE-1 a white page with a grid of 5 mm that belongs to the content`() = appTest {
        press("New"); press("Note"); type("Name", "Grid"); press("Custom size"); press("Create note"); until("open") { model.nav.place is app.notetaking.application.Place.Note }; settled()
        fun gridAt(): Triple<Int, Int, Int> { val c = tab.controller; val p = c.layout.pages[0]; val x = c.originX(p).toInt(); val y = c.originY(p).toInt() + 40; val m = test.onNodeWithTag("canvas").captureToImage().toPixelMap(); val lines = (x + 3 until min(m.width, x + (12_000 * c.view.scale).toInt())).filter { m[it, y].let { q -> q.red < .97f && q.red > .7f } }; val white = (x + 3 until x + 200).count { m[it, y] == Color.White }; return Triple(lines.zipWithNext { a, b -> b - a }.filter { it > 2 }.average().toInt(), (500 * c.view.scale).toInt(), white) }
        val (step, want, white) = gridAt(); assertTrue(step in want - 1..want + 1, "Lines every $step pixels instead of $want"); assertTrue(white > 100)
        // Making the page larger at the left does not move the grid under the ink: lines stay at multiples of 5 mm of the content.
        val p = tab.note.pages.value[0]; assertEquals(0, p.rect.x0); test.runOnIdle { tab.note.edit(app.notetaking.domain.edit.Edits.resize(p, emptyList(), IntRect(-730, 0, p.rect.x1, p.rect.y1), store.seen)) }; until("larger") { tab.note.pages.value[0].rect.x0 == -730 }; settled(); test.waitForIdle()
        val c = tab.controller; val m = test.onNodeWithTag("canvas").captureToImage().toPixelMap(); val y = c.originY(c.layout.pages[0]).toInt() + 40; val zero = c.originX(c.layout.pages[0]) + 500 * c.view.scale; assertTrue((-2..2).any { m[(zero + it).toInt(), y].red < .97f })
    }

    @Test fun `PAGE-12 PAGE-15 a whiteboard can be chosen for a new note in a folder and in a lecture`() = appTest {
        samples(); for ((place, button) in listOf("Algebra" to "New note", "Lecture 3: Eigenvalues" to "Note")) {
            val id = named(place).id; test.runOnIdle { model.go(app.notetaking.application.Place.Inside(id)) }; press(button); type("Name", "Board in $place"); press("Whiteboard"); sees("A whiteboard has no pages."); picture("new-note-board"); press("Create whiteboard")
            until("open") { model.nav.place is app.notetaking.application.Place.Note && tab.controller.isBoard }; assertEquals(id, library.parentOf(named("Board in $place"))!!.id); assertTrue(runBlocking { store.pages(named("Board in $place").id) }.single().isBoard)
        }
        // Another choice takes it back.
        test.runOnIdle { newNoteDialog(model) }; press("Whiteboard"); press("A4"); sees("You can mix page types in one note."); sees("Create note"); press("Cancel")
    }

    @Test fun `PAGE-12 a new note asks for a name and the first page`() = appTest { press("New"); press("Note"); for (t in listOf("A4", "Endless A4", "Custom size", "Slides")) sees(t, true); type("Name", "My note"); press("Endless A4"); press("Create note"); until("open") { model.nav.place is app.notetaking.application.Place.Note }; settled(); assertEquals(PageType.Endless, tab.note.pages.value.single().type); assertEquals("My note", library[tab.note.id]!!.name) }

    @Test fun `OBJ-8 moving a shape leaves what touches it where it is`() = appTest {
        samples(); note("To do"); val page = tab.note.pages.value[0]; fun shape(id: Id, y: Int) = Draft(tab.note.id, page.id, id, Change.ObjectAdd(9_000_000_000_000, Content(shape = Shape("rectangle", listOf(3000, y, 6000, y + 2000), 1, 40))))
        runBlocking { store.commit(listOf(shape("r1", 20000), shape("r2", 22000))) }; test.runOnIdle { tab.controller.tool = app.notetaking.ui.canvas.Tool.Lasso; tab.controller.select.selectAll(page.id) }; val o = runBlocking { store.objects(page.id) }; val before = o.first { it.id == "r2" }.bounds
        runBlocking { store.commit(app.notetaking.domain.edit.Edits.transform(listOf(o.first { it.id == "r1" }), app.notetaking.domain.geometry.Affine.move(3000.0, 0.0), page)) }; assertEquals(before, runBlocking { store.objects(page.id).first { it.id == "r2" }.bounds })
    }

    @Test fun `SET-4 PERF-5 drawing detail simplifies only while something moves`() = appTest {
        samples(); note("To do"); val c = tab.controller; press("Home"); press("Settings"); press("Sharpest"); until("sharpest") { c.coarseness == 0f }; press("Fastest"); until("fastest") { c.coarseness > 0f }; val fast = c.coarseness; press("Balanced"); until("balanced") { c.coarseness in .01f..fast - .01f }
        note("To do"); val stored = objects().map { it.content?.ink?.points }; test.runOnIdle { c.panBy(0f, -300f); assertTrue(c.tiles.coarse > 0) }; until("sharp again") { c.tiles.coarse == 0f }; settled(); assertEquals(stored, objects().map { it.content?.ink?.points })
    }

    @Test fun `SET-4 a device with the old standard gets Sharpest once, keeps everything else, and its own choice from then on`() = appTest {
        runBlocking { store.setSetting("settings", """{"detail":"Balanced","snap":false,"eraserSize":700,"activePen":2}"""); val p = app.notetaking.application.Prefs(store); p.load(); p.settings.value.let { assertEquals(app.notetaking.application.Detail.Sharpest, it.detail); assertFalse(it.snap); assertEquals(700, it.eraserSize); assertEquals(2, it.activePen) }
            p.update { it.copy(detail = app.notetaking.application.Detail.Balanced) }; val again = app.notetaking.application.Prefs(store); again.load(); assertEquals(app.notetaking.application.Detail.Balanced, again.settings.value.detail); assertEquals(700, again.settings.value.eraserSize) }
    }

    /** A flick runs out over seconds, by less than a pixel at the end. The writing stayed simplified until then, although nothing seemed to move. */
    @Test fun `PERF-5 SET-4 after a flick the writing is sharp as soon as it is slow, not only when it stands`() = appTest(tablet = true) {
        val id = runBlocking { services.organizer.note("Long page", null, PageType.Endless) }; test.runOnIdle { model.go(app.notetaking.application.Place.Note(id)) }; until("page") { tab.note.pages.value.isNotEmpty() && tab.controller.view.scale > 0 }; val c = tab.controller; val p = tab.note.pages.value[0]
        test.runOnIdle { tab.note.edit(listOf(app.notetaking.domain.model.pageDraft(p, Change.PageRect(app.notetaking.domain.geometry.IntRect(0, 0, 21000, 200000), tab.note.seen)))); c.coarseness = 1f }; settled(); test.mainClock.autoAdvance = false
        test.runOnUiThread { c.zoomBy(.9f, 300f, 100f); c.fling(0f, -9000f) }; var fast = 0; var slowAndRough = 0; var steps = 0; var y = c.view.y
        repeat(300) { test.mainClock.advanceTimeBy(16); val way = kotlin.math.abs(c.view.y - y); y = c.view.y; if (way > 40 * c.density) { fast++; steps = 0; assertTrue(c.tiles.coarse > 0, "Simplified while it is fast") } else if (way > 0 && ++steps > 8 && c.tiles.coarse > 0) slowAndRough++ }
        test.mainClock.autoAdvance = true; assertTrue(fast > 3, "$fast"); assertEquals(0, slowAndRough, "It crept on and was still simplified")
    }

    @Test fun `PERF-2 PERF-4 only pages near the view are kept, and a page that is not ready shows its preview`() = appTest {
        val id = runBlocking { val n = services.organizer.note("Long", null, PageType.A4); var last = store.pages(n)[0]; repeat(29) { i -> val p = newId(); store.commit(listOf(Draft(n, p, p, Change.PageCreate(Order.between(last.order, null, "a"), PageType.A4, app.notetaking.domain.edit.Edits.firstRect(PageType.A4))))); last = store.page(p)!! }; for ((i, p) in store.pages(n).withIndex()) store.commit(app.notetaking.testkit.handwriting(n, p.id, i)); n }
        test.runOnIdle { model.go(app.notetaking.application.Place.Note(id)) }; settled(); val c = tab.controller; val start = c.tiles.tileCount; repeat(12) { test.runOnIdle { c.panBy(0f, -2500f) }; settled() }; assertTrue(c.currentPage > 10, "${c.currentPage}"); assertTrue(c.tiles.tileCount <= start * 3 + 20, "$start tiles became ${c.tiles.tileCount}")
        val loaded = tab.note.pages.value.count { tab.note.objects(it.id) != null }; assertTrue(loaded <= 8, "$loaded of 30 pages are in memory"); until("previews") { tab.note.pages.value.take(5).all { model.previews.of(it.id) != null } }
    }

    @Test fun `QS-6 a slide whose PDF is not here yet says so and still shows the ink`() = appTest {
        val slide = SlideRef("c".repeat(64), 11, 14300, 8044); val n = runBlocking { val n = services.organizer.note("Far", null, PageType.Slide); store.commit(listOf(Draft(n, "sp", "sp", Change.PageCreate("i", PageType.Slide, app.notetaking.domain.edit.Edits.firstRect(PageType.Slide, slide), slide)), Draft(n, "sp", "ink", Change.ObjectAdd(1, app.notetaking.testkit.stroke(1000, 1000, 60, 9000, 5000, 60))))); n }
        test.runOnIdle { model.go(app.notetaking.application.Place.Note(n)) }; settled(); assertEquals("Slide 12, waiting for OneDrive", model.pictures.slideText(slide)); assertEquals(1, objects().size); picture("slide-missing")
    }

    @Test fun `REC-1 REC-4 REC-5 no recording, no transcripts, and every stroke knows when it was written`() = appTest {
        samples(); note("To do"); press("Black pen"); val t = System.currentTimeMillis(); draw(0, 3000 to 14300, 9000 to 14400); settled(); assertTrue(objects().maxOf { it.content?.ink?.writtenMs ?: 0 } in t - 1000..System.currentTimeMillis()); assertTrue(sources().none { "SpeechRecognizer" in it.readText() })
        // Neither the permission nor the code for the microphone is left.
        assertTrue(File(root, "app").walk().filter { it.name == "AndroidManifest.xml" && "build" !in it.path.split(File.separator) }.none { "RECORD_AUDIO" in it.readText() || "microphone" in it.readText() }); assertTrue(sources().none { "MediaRecorder" in it.readText() })
    }

    @Test fun `INST-3 INST-4 INST-8 private storage, own development builds, and releases only from a tag`() {
        val android = File(root, "app/android/build.gradle.kts").readText(); val manifest = File(root, "app/android/src/main/AndroidManifest.xml").readText(); assertTrue("applicationId = \"app.notetaking.personal\"" in android); assertEquals(2, Regex("applicationIdSuffix = \"\\.dev\"").findAll(android).count()); assertTrue("android:allowBackup=\"false\"" in manifest); assertFalse("EXTERNAL_STORAGE" in manifest); assertTrue("if (release) \"Notetaking App\" else \"Notetaking App (dev)\"" in File(root, "app/desktop/build.gradle.kts").readText())
        val release = File(root, ".github/workflows/release.yml").readText(); val build = File(root, ".github/workflows/build.yml").readText(); assertTrue("tags:" in release && "pull_request" !in release); assertFalse("secrets." in build); assertFalse("contents: write" in build)
        // Every action is pinned to a full commit.
        for (w in listOf(release, build)) for (u in Regex("uses: (\\S+)").findAll(w)) assertTrue(Regex(".+@[0-9a-f]{40}").matches(u.groupValues[1]), u.value)
    }
}
