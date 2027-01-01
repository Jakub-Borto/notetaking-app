package app.notetaking.ui.screens

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.model.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** The app in the room of a phone (384 x 832), upright and sideways. The layout only knows the room, not the device. */
@OptIn(ExperimentalTestApi::class)
class PhoneTest {
    /** The room without Android's own bars. */
    private fun phone(sideways: Boolean = false, run: TestApp.() -> Unit) = appTest(tablet = true, width = if (sideways) 800 else 384, height = if (sideways) 360 else 780, run = run)
    private fun TestApp.show(p: Place) { test.runOnIdle { model.go(p) }; test.waitForIdle() }

    /** Everything that can be pressed is completely in the window, or can be scrolled there, and is large enough for a finger. */
    private fun TestApp.fits(what: String, width: Int, height: Int) {
        test.waitForIdle(); val bad = ArrayList<String>()
        for (n in test.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            val b = n.boundsInRoot; val name = n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: "?"
            if (b.width <= 0 || b.height <= 0) continue
            if (n.positionInRoot.x < -1 || n.positionInRoot.x + n.size.width > width + 1) bad += "$name goes from ${n.positionInRoot.x} to ${n.positionInRoot.x + n.size.width}"
            if (n.size.height < 43 || n.size.width < 36) bad += "$name is only ${n.size.width} x ${n.size.height}"
        }
        picture("phone-$what"); assertEquals(emptyList(), bad.distinct(), what)
    }

    @Test fun `LAY-3 LAY-4 every place fits an upright phone, and its name can be read`() = phone {
        samples(); fits("home", 384, 780); val lecture = library.all.values.first { it.type == NodeType.Lecture }; val folder = library.parentOf(lecture)!!
        show(Place.Inside(folder.id)); sees(folder.name); fits("folder", 384, 780); assertTrue(nameIsWhole(folder.name))
        show(Place.Inside(lecture.id)); fits("lecture", 384, 780); assertTrue(nameIsWhole(lecture.name))
        show(Place.Bin); fits("bin", 384, 780); show(Place.Settings); fits("settings", 384, 780); show(Place.Help); fits("help", 384, 780); show(Place.Study); fits("study-empty", 384, 780)
        test.runOnIdle { model.foldersOpen = true }; fits("sidebar", 384, 780)
    }
    @Test fun `AI-8 LAY-3 the window for prompts with its MD files fits an upright phone`() = phone {
        samples(); val l = library.all.values.first { it.type == NodeType.Lecture }; runBlocking { services.organizer.prompts(l.id, listOf(Change.NodePrompt("Short"), PromptFile(PromptOf.NOTES, "A rather long name for a file with instructions.md", "x"))) }
        show(Place.Inside(l.id)); press("Edit prompt"); sees("Replace"); fits("prompts", 384, 780); press("Cancel"); press("Get files for AI"); sees("comes along", true); fits("ai-files", 384, 780)
    }
    /** Not shortened to a few letters. It may take two lines. */
    private fun TestApp.nameIsWhole(name: String) = test.onAllNodesWithText(name).fetchSemanticsNodes().any { val b = it.boundsInRoot; b.top < 72 && b.width * (if (b.height > 40) 2 else 1) > minOf(160, name.length * 7) }

    @Test fun `NOTE-1 NOTE-2 NOTE-3 a note on an upright phone has all its tools, and the open notes behind one button`() = phone {
        samples(); val a = named("To do").id; val b = named("Eigenvalues").id; show(Place.Note(b)); show(Place.Note(a)); settled(); fits("note", 384, 780); sees("To do")
        press("More"); for (t in listOf("Slides", "Snap", "Pages", "Sync note", "PDF")) sees(t); fits("note-more", 384, 780); test.runOnIdle { model.menu = null }
        press("Open tabs: 2"); fits("note-tabs", 384, 780); press("Eigenvalues"); until("changed") { model.nav.place == Place.Note(b) }; press("Open tabs: 2"); press("Close tab To do"); until("closed") { model.nav.tabs == listOf(b) }; press("Done")
        // One button for all pens.
        press("Black pen, press again for the other pens"); fits("note-pens", 384, 780); press("Red pen"); until("red") { services.prefs.settings.value.activePen == 2 && model.dialog == null }; draw(0, 4000 to 4000, 9000 to 5000); settled()
        assertEquals(services.prefs.settings.value.pens[2].color, objects().last().content!!.ink!!.color)
    }

    @Test fun `NOTE-4 the panels of a note come up from the bottom`() = phone {
        samples(); val a = named("To do").id; show(Place.Note(a)); settled()
        test.runOnIdle { model.panels.side = "shapes" }; fits("note-shapes", 384, 780); val b = test.onNodeWithTag("bottom-panel").fetchSemanticsNode().boundsInRoot; assertEquals(384f, b.width); assertTrue(b.top > 300 && b.bottom >= 779, "$b"); assertTrue(test.onNodeWithTag("canvas").fetchSemanticsNode().boundsInRoot.height > 200)
        press("Close"); test.runOnIdle { model.panels.pages = true }; fits("note-pages", 384, 780); press("Close"); until("closed") { !model.panels.pages }
    }

    @Test fun `LAY-3 sideways everything fits too, and nothing changes on a tablet`() {
        phone(true) { samples(); fits("side-home", 800, 360); val l = library.all.values.first { it.type == NodeType.Lecture }; show(Place.Inside(l.id)); sees(l.name); fits("side-lecture", 800, 360); show(Place.Note(named("To do").id)); settled(); press("More"); test.runOnIdle { model.menu = null }; fits("side-note", 800, 360); show(Place.Settings); fits("side-settings", 800, 360) }
        // The Tab S10+ upright and sideways: tabs, pens next to each other, panels at the side.
        for ((w, h) in listOf(1000 to 1560, 1600 to 960)) appTest(tablet = true, width = w, height = h) {
            samples(); val l = library.all.values.first { it.type == NodeType.Lecture }; show(Place.Inside(l.id)); picture("tablet-lecture-$w"); assertTrue(nameIsWhole(l.name), "The name of the lecture at $w"); show(Place.Note(named("To do").id)); settled(); assertTrue(test.onAllNodesWithContentDescription("Red pen").fetchSemanticsNodes().isNotEmpty()); test.onNodeWithTag("tab-To do").assertExists()
            test.runOnIdle { model.panels.side = "shapes" }; test.waitForIdle(); test.onNodeWithTag("bottom-panel").assertDoesNotExist(); picture("tablet-note-$w")
        }
    }

    private fun TestApp.study(): NodeState { val l = easyLecture(); val f = library.parentOf(l)!!; val two = easyLecture(2, f.id); runBlocking { services.study.mark(f.id, true); services.study.add(listOf(l.id, two.id)) }; test.runOnIdle { model.launchHere { model.refreshStudy() } }; until("queue") { library.queue(f.id).size == 2 }; return l }

    @Test fun `LAY-3 Study, a subject and a lecture with questions fit an upright phone`() = phone {
        val l = study(); val f = library.parentOf(l)!!; show(Place.Home); fits("home-study", 384, 780); show(Place.Study); fits("study", 384, 780); show(Place.Subject(f.id)); fits("subject", 384, 780); assertTrue(nameIsWhole(f.name))
        press("More for Lecture 1"); press("Move down"); until("moved") { library.queue(f.id).last().id == l.id }
        show(Place.Inside(l.id)); for (d in listOf("Quiz", "Cards")) test.onNodeWithTag("deck-$d").performScrollTo(); fits("lecture-decks", 384, 780); test.onAllNodesWithText("Flashcards").fetchSemanticsNodes().first().let { assertTrue(it.boundsInRoot.width > 80, "The word is not cut") }
    }

    @Test fun `LAY-3 every type of question and the cards can be done with one hand`() = phone {
        val l = study(); show(Place.Inside(l.id)); val types = HashSet<Int>()
        test.runOnIdle { model.launchHere { val all = store.items(l.id).filter { it.deck == Deck.Quiz }.distinctBy { it.made!!.value.type }; model.openSession("Lecture 1, quiz", Deck.Quiz, l.id, null, all.map { it.id }) } }; until("open") { model.session?.ask != null }
        while (model.session != null && types.size < 6) { val a = model.session!!.ask!!; if (!types.add(a.type)) break; fits("quiz-${a.type}", 384, 780)
            // The button for the thumb: the whole width, at the bottom.
            val b = test.onNodeWithText("Check answer").fetchSemanticsNode().boundsInRoot; assertTrue(b.width > 330 && b.bottom > 740, "$b")
            test.runOnIdle { model.session!!.run { val t = turn; m.launchHere { m.s.study.answer(a.item, app.notetaking.domain.study.Outcome.Right) }; check(t == turn); goOn() } }; until("next") { model.session == null || model.session!!.ask !== a } }
        assertEquals(6, types.size); test.runOnIdle { model.session = null; model.dialog = null }
        test.runOnIdle { model.launchHere { model.openSession("Lecture 1, flashcards", Deck.Cards, l.id, null, store.items(l.id).filter { it.deck == Deck.Cards }.map { it.id }) } }; until("cards") { model.session?.ask != null }; fits("card", 384, 780); press("Show answer"); fits("card-turned", 384, 780)
        val r = (1..4).map { test.onNodeWithTag("rate-$it").fetchSemanticsNode().boundsInRoot }; assertTrue(r.all { it.top > 390 }, "Two by two, in reach of the thumb: $r"); assertTrue(r[0].top == r[1].top && r[2].top > r[1].top)
    }

    @Test fun `LAY-3 a card and a question fit when the phone is held sideways`() = phone(true) {
        val l = study(); test.runOnIdle { model.launchHere { model.openSession("Lecture 1, flashcards", Deck.Cards, l.id, null, store.items(l.id).filter { it.deck == Deck.Cards }.map { it.id }) } }; until("cards") { model.session?.ask != null }; press("Show answer"); fits("side-card", 800, 360)
        assertTrue(test.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot.height > 90); test.runOnIdle { model.session = null; model.dialog = null; model.launchHere { model.openSession("Lecture 1, quiz", Deck.Quiz, l.id, null, store.items(l.id).filter { it.deck == Deck.Quiz }.map { it.id }) } }; until("quiz") { model.session?.ask != null }; fits("side-quiz", 800, 360)
    }

    @Test fun `LAY-3 a PDF gets the whole height sideways, and pressing it brings the bars back`() = phone(true) {
        val l = study(); val slides = library.children(l.id, NodeType.Pdf).first(); show(Place.Pdf(slides.id)); until("pages") { model.pdfs[slides.id]?.pages != null }; test.waitForIdle()
        fun height() = test.onNodeWithTag("pdf").fetchSemanticsNode().boundsInRoot.height
        assertTrue(height() > 350, "${height()}"); picture("phone-side-pdf"); test.onNodeWithTag("pdf").performClick(); until("bars") { height() < 280 }; sees("100%"); fits("side-pdf-bars", 800, 360); test.onNodeWithTag("pdf").performClick(); until("hidden again") { height() > 350 }
    }

    @Test fun `NOTE-5 the line that is being typed stays above the keyboard`() {
        // The window gets smaller by the keyboard, as on Android.
        val keyboard = androidx.compose.runtime.mutableStateOf(0); appTest(tablet = true, width = 384, height = 780, keyboard = keyboard) {
            samples(); show(Place.Note(named("To do").id)); settled(); press("Text box"); draw(0, 4000 to 24000, 4000 to 24000); until("editor") { tab.text != null }; test.onNodeWithTag("text-editor").performTextInput("Something far down"); test.waitForIdle()
            keyboard.value = 330; test.waitForIdle(); until("above the keyboard") { val c = test.onNodeWithTag("canvas").fetchSemanticsNode().boundsInRoot; val e = test.onNodeWithTag("text-editor").fetchSemanticsNode().boundsInRoot; c.bottom < 460 && e.bottom <= c.bottom && e.top >= c.top }; picture("phone-keyboard")
            test.onNodeWithTag("text-editor").performTextInput("\nand one more line\nand another one"); until("still above") { val c = test.onNodeWithTag("canvas").fetchSemanticsNode().boundsInRoot; test.onNodeWithTag("text-editor").fetchSemanticsNode().boundsInRoot.bottom <= c.bottom + 30 }
        }
    }
}
