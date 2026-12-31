package app.notetaking.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.model.*
import app.notetaking.domain.study.*
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import java.io.File
import kotlin.test.*

internal val subjectFiles = File(System.getProperty("repo.root"), "testdata/study/test-subject")

/** A lecture of the test subject with its PDFs and questions, as after an import. [nr]: 1 to 3. */
internal fun TestApp.easyLecture(nr: Int = 1, parent: Id? = null, questions: Boolean = true): NodeState {
    val stem = "Lecture $nr ${listOf("Addition", "Subtraction", "Multiplication")[nr - 1]}"
    val id = runBlocking { val f = parent ?: services.organizer.folder("Easy math", null, "yellow"); val l = services.organizer.lecture(stem.replaceFirst(Regex(" (\\D)"), ": $1").replace("Lecture: ", "Lecture "), f)
        for ((name, type) in listOf("Slides" to NodeType.Pdf, "AI note" to NodeType.AiNote)) { val p = File(subjectFiles, "$stem - $name.pdf"); val pages = Loader.loadPDF(p).use { it.numberOfPages }; services.organizer.file(type, name, l, services.files.add(p.path, "pdf").copy(pages = pages)) }
        if (questions) services.study.run { addAll(listOf("Quiz", "Flashcards").map { check(l, "$it.zip", services.unpacker.open(File(subjectFiles, "$stem - $it.zip").path)) }) }; l }
    until("the lecture") { library[id] != null && model.book?.lecture(id) != null && (!questions || model.book!!.items(id).size == 16) }; return library[id]!!
}
internal fun TestApp.go(n: NodeState) { test.runOnIdle { model.go(Place.Inside(n.id)) }; test.waitForIdle() }

class StudySessionTest {
    private fun TestApp.ask() = model.session!!.ask!!
    private fun TestApp.key(k: Key, shift: Boolean = false) { test.onNodeWithTag("window").performKeyInput { if (shift) withKeyDown(Key.ShiftLeft) { pressKey(k) } else pressKey(k) }; test.waitForIdle() }
    private fun TestApp.answers(l: NodeState) = runBlocking { store.items(l.id).flatMap { store.answers(it.id) } }
    /** Answers what is on the screen with the mouse, as the file says, or wrong. */
    private fun TestApp.answer(right: Boolean = true) {
        val a = ask(); val c = a.content; val turn = model.session!!.turn; fun nth(tag: String, i: Int) { test.onAllNodesWithTag(tag)[i].performScrollTo().performClick(); test.waitForIdle() }
        when (a.type) {
            ItemType.SINGLE -> nth("option", a.options.indexOf(if (right) c.correct[0] else c.options.indices.first { it !in c.correct }))
            ItemType.MULTIPLE -> for (k in if (right) c.correct else c.correct.take(1)) nth("option", a.options.indexOf(k))
            ItemType.ORDER -> if (right) for (want in a.steps.indices) while (ask().steps.indexOf(want) > want) { val at = ask().steps.indexOf(want); test.onAllNodesWithContentDescription("Move up")[at].performScrollTo().performClick(); test.waitForIdle() }
            ItemType.MATCH -> for (t in c.pairs.indices) { nth("term", t); nth("meaning", a.meanings.indexOf(if (right) t else (t + 1) % c.pairs.size)) }
            ItemType.TYPED -> type("Your answer", if (!right) "99" else c.number?.let { plain(it.value) } ?: c.accept[0].uppercase())
            ItemType.OPEN -> { type("Your answer", "Because it is the same"); press("Check answer"); sees("Model answer"); test.onNodeWithContentDescription(if (right) "9 of 10 points" else "3 of 10 points").performScrollTo().performClick(); until("scored") { ask().isChecked }; return }
        }
        press("Check answer"); until("checked") { model.session?.turn == turn && ask().isChecked }
    }
    private fun TestApp.next() { val t = model.session!!.turn; test.onNode(hasText("Next") or hasText("Finish")).performClick(); until("the next one") { model.session == null || model.session!!.turn > t } }

    @Test fun `SES-3 SES-4 LEARN-5 PLACE-3 GRADE-9 a whole quiz with every type of question`() = appTest {
        val l = easyLecture(); go(l); test.onNodeWithTag("start-Quiz").performClick(); until("open") { model.session?.ask != null }; sees("Lecture 1, quiz"); sees("Question 1 of 11"); val seen = HashSet<Int>(); var n = 0
        while (model.session != null) { val a = ask(); if (seen.add(a.type)) picture("quiz-${a.type}"); answer(); n++; if (seen.size > 0 && n <= 11) picture("quiz-${a.type}-checked"); sees(if (a.type == ItemType.OPEN) "9 of 10" else "Right"); assertEquals(Progress(true, false, 1, model.book!!.today + 2, false), ask().after); sees("It comes back in 2 days.", true); next() }
        assertEquals(11, n); assertEquals(6, seen.size); sees("Quiz done"); sees("You did 11 questions. All of them were right at once."); picture("quiz-done"); press("Close"); until("counted") { model.book!!.ofLecture(l.id, Deck.Quiz).known.percent == 100 }; sees("Nothing due today", true)
        val given = answers(l); assertEquals(11, given.size); assertTrue(given.any { it.made!!.value.given == "Because it is the same" && it.score == 9 }); assertTrue(given.all { it.made!!.value.tookMs >= 0 })
        // Nothing is due, so it asks. Practicing early changes nothing (LEARN-2).
        test.onNodeWithTag("start-Quiz").performClick(); sees("Nothing is due today"); press("Practice all 11"); until("open") { model.session != null }; if (ask().type != ItemType.OPEN) { answer(); assertEquals(1, ask().after!!.right) }; press("Close the quiz"); assertNull(model.session)
    }

    @Test fun `SES-3 LEARN-1 a wrong answer comes back at the end, and the next start goes on with what is left`() = appTest {
        val l = easyLecture(); go(l); test.onNodeWithTag("start-Quiz").performClick(); until("open") { model.session?.ask != null }; while (ask().type == ItemType.OPEN) { answer(); next() }; val first = ask().item.id; answer(false); sees("Not right"); sees("It comes back at the end of this session and tomorrow."); picture("quiz-wrong"); next(); answer(); next()
        // Closed in the middle: everything answered is saved.
        val done = model.session!!.done; press("Close the quiz"); assertNull(model.session); until("counted") { model.book!!.due(l.id, Deck.Quiz).size == 11 - done }; test.onNodeWithTag("start-Quiz").performClick(); until("open") { model.session?.ask != null }; assertEquals(11 - done, model.session!!.total)
        var last: Id? = null; while (model.session != null) { val id = ask().item.id; answer(id != first); last = id; next() }; assertEquals(first, last, "Three misses: it leaves the session"); assertEquals(3, answers(l).count { it.item == first }); press("Close"); until("tomorrow") { model.book!!.progress(model.book!!.items(l.id).first { it.id == first }).due == model.book!!.today + 1 }; sees("Nothing due today", true)
    }

    @Test fun `CARD-1 flashcards are turned and rated, and the buttons say what really happens`() = appTest {
        val l = easyLecture(); go(l); test.onNodeWithTag("start-Cards").performClick(); until("open") { model.session?.ask != null }; sees("0 of 5 done"); seesNot("Hard"); assertEquals(0, test.onAllNodesWithText("Show slide", substring = true).fetchSemanticsNodes().size, "Pages only on the back"); picture("card-front"); press("Show answer")
        until("the four buttons") { test.onAllNodesWithText("In 2 days", useUnmergedTree = true).fetchSemanticsNodes().size == 1 }; assertEquals(1, test.onAllNodesWithText("This session, tomorrow", useUnmergedTree = true).fetchSemanticsNodes().size); assertEquals(1, test.onAllNodesWithText("Learned", useUnmergedTree = true).fetchSemanticsNodes().size - 2); picture("card-back"); val first = ask().item.id
        press("What do the four buttons mean?"); sees("The four buttons"); sees("First time: back in 2 days. Right again then or later: learned"); seesNot("You already missed this card today, so it comes back tomorrow, whichever button you press now."); picture("card-help"); press("Back to the card"); assertTrue(ask().isTurned && ask().item.id == first)
        press("1 Didn’t know it"); for (r in listOf("2 Hard", "3 Knew it", "4 Easy", "4 Easy")) { press("Show answer"); press(r) }; until("the missed one again") { ask().item.id == first }; press("Show answer"); until("all say tomorrow") { test.onAllNodesWithText("Tomorrow", useUnmergedTree = true).fetchSemanticsNodes().size == 3 }; press("What do the four buttons mean?"); sees("You already missed this card today", true); press("Back to the card"); press("4 Easy"); sees("Flashcards done")
        val b = runBlocking { services.study.book() }; val p = b.items(l.id).filter { it.deck == Deck.Cards }.map { b.progress(it) }; assertEquals(2, p.count { it.learned }); assertEquals(3, p.count { it.known }); assertEquals(b.today + 1, b.progress(b.items(l.id).first { it.id == first }).due); press("Start 11 questions"); until("the quiz") { model.session?.deck == Deck.Quiz }; press("Close the quiz")
    }

    @Test fun `SRC-1 SRC-2 SRC-3 SRC-4 the slides open on the right page over the quiz, and nothing in it changes`() = appTest {
        val l = easyLecture(); go(l); test.onNodeWithTag("start-Quiz").performClick(); until("open") { model.session?.ask != null }; while (ask().type == ItemType.OPEN || ask().item.made!!.value.sources[0].page < 2) { answer(); next() }
        seesNot("No source found"); val page = ask().item.made!!.value.sources[0].page + 1; val note = ask().item.made!!.value.sources[1].page + 1; answer(); test.onNodeWithText("Show slide $page").performScrollTo().performClick(); until("the page") { model.session!!.slides?.tabs?.get(0)?.let { it.pages != null && it.current == page - 1 } == true }; sees("Slide $page of 5"); until("drawn") { model.pictures.version > 0 }; test.waitForIdle(); picture("slide-window")
        // The whole PDF can be scrolled, and a button leads back.
        test.onNodeWithTag("pdf").performMouseInput { moveTo(center); scroll(-30f) }; until("away") { model.session!!.slides!!.tabs[0]!!.current != page - 1 }; press("Back to slide $page"); until("back") { model.session!!.slides!!.tabs[0]!!.current == page - 1 }; test.onAllNodesWithText("AI note, page $note").onLast().performClick(); sees("Page $note of 2"); val a = ask(); key(Key.Escape); assertNull(model.session!!.slides); assertSame(a, ask()); assertTrue(a.isChecked)
        // A PDF that is in the bin or gone does not stop the quiz (SRC-4).
        val pdf = library.children(l.id, NodeType.Pdf).single(); runBlocking { services.organizer.delete(pdf.id) }; test.onNodeWithText("Show slide $page").performScrollTo().performClick(); sees("This PDF is in the bin."); key(Key.Escape); next(); assertNotNull(model.session)
    }

    @Test fun `SES-5 the keyboard is enough for a whole quiz and for cards`() = appTest {
        val l = easyLecture(); go(l); test.onNodeWithTag("start-Quiz").performClick(); until("open") { model.session?.ask != null }; var keys = 0
        while (model.session != null) { val a = ask(); val t = model.session!!.turn
            when (a.type) { ItemType.SINGLE -> { key(listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five)[a.options.indexOf(a.content.correct[0])]); key(Key.Enter); keys++ }; ItemType.MULTIPLE -> { for (k in a.content.correct) key(listOf(Key.A, Key.B, Key.C, Key.D)[a.options.indexOf(k)]); key(Key.Enter) }
                // The field is ready for typing, and letters there choose nothing.
                ItemType.TYPED -> { until("the field") { test.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1 }; test.onNode(hasSetTextAction() and isFocused()).performTextInput(a.content.number?.let { plain(it.value) } ?: a.content.accept[0]); key(Key.Enter) }; else -> answer() }
            until("checked") { ask().isChecked }; assertTrue(ask().outcome == Outcome.Right, "type ${a.type}"); if (keys == 1) { key(Key.S); until("the slide") { model.session!!.slides != null }; key(Key.Escape); assertNull(model.session!!.slides); keys++ }
            key(Key.Enter); until("next") { model.session == null || model.session!!.turn > t } }
        press("Close"); test.onNodeWithTag("start-Cards").performClick(); until("open") { model.session?.ask != null }; for (k in listOf(Key.Four, Key.Three, Key.Two)) { val t = model.session!!.turn; key(k); assertFalse(ask().isTurned); assertEquals(t, model.session!!.turn, "Not before the card is turned"); key(Key.Spacebar); assertTrue(ask().isTurned); key(k); until("rated") { model.session!!.turn > t } }
        assertEquals(3, model.session!!.done); key(Key.Escape); assertNull(model.session)
    }

    @Test fun `GRADE-12 what was typed is there again, also after a slide or another question`() = appTest {
        val l = easyLecture(); go(l); test.onNodeWithTag("start-Quiz").performClick(); until("open") { model.session?.ask != null }; while (ask().type != ItemType.OPEN) { answer(); next() }; type("Your answer", "Half a thou"); until("saved") { runBlocking { services.study.draft(ask().item.id) } == "Half a thou" }; type("Your answer", "Half a thought"); press("Close the quiz")
        test.onNodeWithTag("start-Quiz").performClick(); until("open") { model.session?.ask != null }; while (ask().type != ItemType.OPEN) { answer(); next() }; until("the draft") { ask().text == "Half a thought" }; press("Check answer"); val id = ask().item.id; press("Close the quiz"); assertEquals("Half a thought", runBlocking { services.study.draft(id) }, "Not scored yet, so nothing was answered"); assertEquals(0, answers(l).count { it.item == id })
    }

    @Test fun `SES-2 steps are dragged, and with the arrows moved`() = appTest(height = 1000) {
        val l = easyLecture(); go(l); test.onNodeWithTag("start-Quiz").performClick(); until("open") { model.session?.ask != null }; while (ask().type != ItemType.ORDER) { answer(); next() }; val before = ask().steps; val rows = test.onAllNodesWithTag("step"); val a = rows[0].fetchSemanticsNode().boundsInRoot; val b = rows[2].fetchSemanticsNode().boundsInRoot
        test.onNodeWithTag("window").performMouseInput { moveTo(Offset(a.left + 200, a.center.y)); press(); for (i in 1..20) moveTo(Offset(a.left + 200, a.center.y + (b.center.y - a.center.y + 10) * i / 20)); release() }; test.waitForIdle(); assertEquals(listOf(before[1], before[2], before[0], before[3]), ask().steps); picture("quiz-dragged"); press("Close the quiz")
    }

    @Test fun `RESET-1 DEL-1 resetting asks, can be undone, and a question can be deleted after answering`() = appTest {
        val l = easyLecture(); runBlocking { for (i in store.items(l.id)) services.study.answer(i, Outcome.Easy) }; go(l); until("learned") { model.book!!.ofLecture(l.id).learned.percent == 100 }; press("More for the quiz"); press("Reset progress"); sees("Reset progress of the quiz?"); picture("quiz-reset"); press("Also reset the flashcards"); press("Reset progress"); toast("Progress was reset"); until("new") { model.book!!.ofLecture(l.id).known.part == 0 }
        press("Undo"); until("back") { model.book!!.ofLecture(l.id).learned.percent == 100 }; press("Choose what the quiz start with"); sees("Due today (0)"); press("All (11)"); until("open") { model.session?.ask != null }; if (ask().type == ItemType.OPEN) { answer(); next() }; answer(); val id = ask().item.id; press("More for this question"); press("Delete question"); toast("Question deleted"); until("the next one") { model.session!!.ask!!.item.id != id }; press("Undo"); toast("Question restored"); press("Close the quiz"); until("still there") { model.book!!.items(l.id).size == 16 }
    }

    @Test fun `GOAL-2 GOAL-3 time counts only in a quiz and is saved for the lecture`() = appTest {
        val l = easyLecture(); go(l); fun ms() = model.book!!.let { it.ms(it.today, setOf(l.id)) }
        assertEquals(0, ms()); test.onNodeWithTag("start-Cards").performClick(); until("open") { model.session?.ask != null }; ahead += 40_000; key(Key.Spacebar); test.runOnIdle { model.wentAway() }; until("saved at once") { ms() in 39_000..60_000 }; val before = ms(); ahead += 500_000; test.runOnIdle { model.cameBack() }; ahead += 20_000; press("Close the flashcards"); until("saved") { ms() - before in 19_000..40_000 }
    }

    @Test fun `UI-5 UI-4 a quiz on the tablet, upright and in a small window`() { for ((w, h) in listOf(1400 to 876, 876 to 1400, 620 to 640)) appTest(tablet = w > 620, width = w, height = h) {
        val l = easyLecture(); go(l); test.onNodeWithTag("start-Quiz").performScrollTo().performClick(); until("open") { model.session?.ask != null }; while (ask().type != ItemType.MATCH) { answer(); next() }; picture("quiz-match-$w"); answer(false); picture("quiz-match-$w-checked"); press("Close the quiz"); test.onNodeWithTag("start-Cards").performScrollTo().performClick(); until("open") { model.session?.ask != null }; press("Show answer"); picture("card-$w"); press("Close the flashcards")
    } }
}
