package app.notetaking.ui.screens

import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.model.*
import app.notetaking.domain.study.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class StudyPageTest {
    private fun ItemState.deck() = if (made!!.value.type == ItemType.CARD) Deck.Cards else Deck.Quiz
    private fun TestApp.open(p: Place) { test.runOnIdle { model.go(p) }; test.waitForIdle() }
    private suspend fun TestApp.due(l: NodeState): List<ItemState> { val b = services.study.book(); val ids = Deck.entries.flatMap { d -> b.due(l.id, d).map { it.id } }.toSet(); return store.items(l.id).filter { it.id in ids } }
    /** Answers everything of [l] that is due as if it had been done in a quiz, except [leave] items and with [wrong] wrong ones. */
    private fun TestApp.work(l: NodeState, leave: Int = 0, wrong: Int = 0) { runBlocking { due(l).dropLast(leave).forEachIndexed { i, it -> services.study.answer(it, if (i < wrong) Outcome.Wrong else Outcome.Right, tookMs = 1000) } }; refresh() }
    private fun TestApp.refresh() { var done = false; test.runOnIdle { model.launchHere { model.refreshStudy(); done = true } }; until("refreshed") { done } }
    private fun TestApp.day() { runBlocking { model.s.study.daysAhead++ }; refresh() }
    /** Two subjects, with three lectures in the first queue and one in the second. */
    private fun TestApp.subjects(): List<NodeState> {
        val math = runBlocking { services.organizer.folder("Easy math", null, "yellow") }; val more = runBlocking { services.organizer.folder("Number games", null, "blue") }
        val ls = listOf(easyLecture(1, math), easyLecture(2, math), easyLecture(3, math, questions = false), easyLecture(3, more))
        runBlocking { for (f in listOf(math, more)) services.study.mark(f, true); services.study.add(ls.take(3).map { it.id }); services.study.add(listOf(ls[3].id)) }; refresh(); until("queues") { library.queue(math).size == 3 && library.queue(more).size == 1 }; return ls
    }
    private fun TestApp.math() = named("Easy math")
    /** Time as version 2.0.1 saved it, without saying for what. */
    private fun TestApp.old(lecture: Id, minutes: Int) { runBlocking { val now = services.study.nowMs(); store.commit(listOf(nodeDraft("old-$now", StudyTime(lecture, now - 1000 - minutes * 60_000, now - 1000, zoneMinutes(now))))) } }

    @Test fun `SUB-1 SUB-2 PLACE-5 a folder becomes a subject and shows it everywhere`() = appTest {
        val l = easyLecture(); val f = library.parentOf(l)!!; open(Place.Inside(f.id)); sees("Not a subject"); press("Mark as subject"); toast("Easy math is a subject now"); sees("This folder is a subject"); sees("Nothing in its queue yet"); picture("subject-bar")
        assertTrue(library[f.id]!!.isSubject); assertEquals(f.id, library.subjectOf(l)?.id); open(Place.Home); assertTrue(test.onAllNodesWithContentDescription("Subject in Study").fetchSemanticsNodes().isNotEmpty(), "on the card")
        // A folder inside belongs to the nearest marked one above.
        val inner = runBlocking { services.organizer.folder("Part 2", f.id, "blue") }; val deep = runBlocking { services.organizer.lecture("Lecture 9", inner) }; until("deep") { library[deep] != null }; assertEquals(f.id, library.subjectOf(library[deep]!!)?.id)
        runBlocking { services.study.mark(inner, true) }; until("nearest") { library.subjectOf(library[deep]!!)?.id == inner }
        open(Place.Inside(f.id)); press("Remove mark"); toast("Progress is kept"); until("unmarked") { !library[f.id]!!.isSubject }; press("Undo"); until("marked") { library[f.id]!!.isSubject }
    }

    @Test fun `SUB-3 MAKE-1 a lecture is added to Study, and its bar says where it is`() = appTest {
        val l = easyLecture(); go(l); sees("16 items. Not in Study."); press("Add to Study"); sees("Which folder is the subject?"); picture("which-subject"); press("Easy math"); toast("Lecture 1 is in the Easy math queue"); until("queued") { library[l.id]!!.isQueued && math().isSubject }; sees("1st in the Easy math queue. 0% known, 0% learned"); picture("lecture-in-study")
        press("Open queue"); assertEquals(Place.Subject(math().id), model.nav.place); go(l); runBlocking { services.study.remove(l.id) }; sees("16 items. Not in Study.")
        // Without questions, and without any folder.
        val e = easyLecture(2, math().id, questions = false); go(e); sees("No questions yet. Press “Get files for AI”, paste the prompt in the chat, then import both files below."); press("Add to Study"); sees("1st in the Easy math queue. No questions yet")
        val alone = runBlocking { services.organizer.lecture("Alone", null) }; until("alone") { library[alone] != null }; open(Place.Inside(alone)); press("Add to Study"); sees("The lecture needs a folder first"); press("Cancel"); assertFalse(library[alone]!!.isQueued)
    }

    @Test fun `MAKE-1 QUEUE-9 a learned lecture leaves the queue, and Keep it puts it back`() = appTest {
        val (l) = subjects(); work(l); day(); day(); work(l, leave = 1); val last = runBlocking { due(l).single() }
        test.runOnIdle { model.launchHere { model.openSession("Lecture 1, quiz", last.deck(), l.id, math().id, listOf(last.id)) } }; until("open") { model.session?.ask != null }
        runBlocking { services.study.answer(last, Outcome.Right) }; test.runOnIdle { model.session!!.goOn() }; toast("Lecture 1 is learned"); until("left the queue") { !library[l.id]!!.isQueued }; press("Later"); go(l); sees("Learned. 100% known, 100% learned"); seesNot("Add to Study")
        runBlocking { services.study.putBack(l.id) }; until("back") { library[l.id]!!.isQueued }
    }

    @Test fun `QUEUE-1 QUEUE-2 QUEUE-3 QUEUE-4 lectures are added, moved and removed`() = appTest {
        val ls = subjects(); val s = math()
        fun order() = library.queue(s.id).map { it.id }
        open(Place.Subject(s.id)); sees("Learning"); sees("Up next"); sees("Waiting"); sees("No questions yet"); picture("subject"); assertEquals(ls.take(3).map { it.id }, order())
        press("Move Lecture 2 up"); until("up") { order() == listOf(ls[1], ls[0], ls[2]).map { it.id } }; press("Move Lecture 2 down"); until("down") { order() == ls.take(3).map { it.id } }
        press("Remove Lecture 1 from the queue"); toast("Removed. Progress is kept."); until("removed") { order() == listOf(ls[1].id, ls[2].id) }; press("Undo"); until("back at its place") { order() == ls.take(3).map { it.id } }
        press("Remove Lecture 2 from the queue"); until("removed") { order().size == 2 }; press("Add lectures"); sees("Add lectures to Easy math"); press("Lecture 2: Subtraction"); picture("add-lectures"); press("Add 1 lecture"); until("at the end") { order() == listOf(ls[0], ls[2], ls[1]).map { it.id } }
    }

    @Test fun `QUEUE-5 starting early gives advice and never locks`() = appTest {
        val ls = subjects(); work(ls[0], wrong = 8); day(); open(Place.Subject(math().id)); press("Start now"); sees("Start Lecture 2 already?"); sees("Lecture 1: Addition is only 50% known. New lectures open at 80%. Repeat the mistakes first?"); picture("start-early")
        press("Repeat mistakes"); until("mistakes") { model.session?.ask != null }; assertEquals(8, Deck.entries.sumOf { d -> model.book!!.items(ls[0].id).count { it.deck == d && !model.book!!.progress(it).known } }); press("Close the quiz".takeIf { model.session!!.deck == Deck.Quiz } ?: "Close the flashcards"); assertNull(model.session)
        press("Start now"); press("Start anyway"); until("started") { model.book!!.lecture(ls[1].id)!!.startedMs != null }; sees("16 extra"); sees("0 done"); sees("Lecture 2 added", true); picture("subject-two-started")
    }

    @Test fun `TODAY-4 PLACE-1 PLACE-2 PLACE-4 PROG-1 PROG-2 PROG-4 PROG-5 PROG-7 the card on Home, the Study page and its numbers`() = appTest {
        open(Place.Home); assertEquals(1, test.onAllNodesWithText("Study").fetchSemanticsNodes().size, "Only above the card, no entry in the sidebar"); sees("Nothing is in Study yet"); sees("Open a lecture with questions and press “Add to Study”."); picture("home-study-empty"); press("Open"); assertEquals(Place.Study, model.nav.place); sees("First mark a folder as a subject", true); val ls = subjects(); open(Place.Home); sees("2 quizzes and 2 flashcard decks for today"); sees("Easy math, Number games"); picture("home-study"); press("Open"); assertEquals(Place.Study, model.nav.place)
        sees("Start Easy math"); sees("16 left, about", true); assertTrue(test.onAllNodesWithText("0%").fetchSemanticsNodes().size >= 4); picture("study")
        work(ls[0], leave = 8); sees("Continue Easy math"); sees("50%"); sees("8 of 16"); sees("was 0%"); picture("study-half"); sees("Known: your last answer was right. Learned: right on two different days in a row. The light part of a bar is what you gained."); work(ls[0]); work(ls[3]); sees("Done for today"); seesNot("Continue Easy math"); open(Place.Home); sees("All done for today"); open(Place.Study)
        // The next day nothing is lost, and "was" is the value at its start.
        day(); sees("no change"); day(); sees("16 left, about", true); press("This week"); sees("this week", true); sees("Known since Monday"); picture("study-week")
        press("Open Easy math"); assertEquals(Place.Subject(math().id), model.nav.place); sees("Not started"); press("Study"); assertEquals(Place.Study, model.nav.place)
    }

    @Test fun `SES-6 LEARN-2 when everything is done, it can be practiced again, and right answers change nothing`() = appTest {
        val ls = subjects(); test.runOnIdle { model.go(Place.Subject(math().id)) }; sees("Start quiz"); seesNot("Practice quiz"); work(ls[0]); sees("Done for today"); sees("Practice quiz"); sees("Practice flashcards"); picture("subject-practice")
        val before = model.book!!.states(math().id) to model.book!!.ofSubject(math().id).let { it.known to it.learned }; press("Practice flashcards"); until("open") { model.session?.ask != null }; assertEquals(5, model.session!!.total)
        repeat(5) { press("Show answer"); press("Knew it") }; until("the end") { model.session == null || model.dialog != null }; refresh(); assertEquals(before, model.book!!.states(math().id) to model.book!!.ofSubject(math().id).let { it.known to it.learned })
        test.runOnIdle { model.dialog = null; model.session?.leave(); model.go(Place.Study) }; until("the card") { test.onAllNodesWithTag("practice-Easy math-Quiz").fetchSemanticsNodes().size == 1 }; picture("study-practice"); test.onNodeWithTag("practice-Easy math-Quiz").performScrollTo().performClick(); until("the quiz") { model.session?.ask != null && model.session!!.deck == Deck.Quiz }; assertEquals(11, model.session!!.total)
    }

    @Test fun `PROG-8 the tables count the quiz, the flashcards, or both`() = appTest {
        val ls = subjects(); val cards = runBlocking { store.items(ls[0].id) }.filter { it.deck == Deck.Cards }; runBlocking { cards.take(4).forEach { services.study.answer(it, Outcome.Easy, tookMs = 1000) }; val now = services.study.nowMs(); services.study.time(ls[0].id, now - 120_000, now, Deck.Cards); services.study.time(ls[0].id, now - 420_000, now - 240_000, Deck.Quiz) }; old(ls[0].id, 4); refresh(); test.runOnIdle { model.go(Place.Subject(math().id)) }
        fun table(text: String) = test.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag("progress")), useUnmergedTree = true).fetchSemanticsNodes().size
        until("combined") { table("4 of 16") == 2 && table("25%") >= 4 && table("9 min") == 2 }; seesNot("4 min are only in “Combined”, from before the quiz and flashcards were timed separately."); picture("subject-combined")
        press("Flashcards"); until("only cards") { table("4 of 5") == 2 && table("80%") >= 4 && table("2 min") == 2 && table("4 of 16") == 0 }; sees("4 min are only in “Combined”, from before the quiz and flashcards were timed separately."); assertEquals(4, table("Not started")); picture("subject-cards")
        press("Quiz"); until("only questions") { table("0 of 11") == 2 && table("0%") >= 4 && table("3 min") == 2 }; press("This week"); sees("Known since Monday"); sees("3 min this week"); sees("only the quiz"); picture("subject-quiz-week")
        // The choice stays on the page with all subjects.
        open(Place.Study); until("the subjects too") { table("0 of 11") >= 1 && table("3 min") == 2 }; press("Combined"); until("both again") { table("9 of 30 min") == 1 && table("4 of 16") >= 1 }; picture("study-combined")
        // A lecture without flashcards says so.
        runBlocking { services.study.deleteAll(ls[0].id, Deck.Cards) }; refresh(); test.runOnIdle { model.go(Place.Subject(math().id)) }; press("Flashcards"); until("none") { table("No flashcards") >= 2 }; press("Combined"); picture("progress-no-cards"); /* What was done today stays today’s work (TODAY-3). */ until("questions") { table("4 of 15") == 2 }
    }

    @Test fun `PROG-8 UI-5 both switches fit on the tablet, upright and across, and in a small window`() { for ((w, h) in listOf(1400 to 876, 876 to 1400, 640 to 900)) appTest(tablet = w > 640, width = w, height = h) {
        subjects(); test.runOnIdle { model.go(Place.Subject(math().id)) }; press("Flashcards"); picture("progress-$w"); for (t in listOf("Combined", "This week")) test.onNodeWithContentDescription(t).assertIsDisplayed()
    } }

    /** The first press was saved, and the screen not drawn again yet. The second one then began at the old number. */
    @Test fun `GOAL-1 QUEUE-8 a second press right after the first was saved is not lost`() = appTest {
        subjects(); open(Place.Study); until("30") { model.book!!.goal == 30 }; settle()
        /** Everything in one go on the thread of the screen, so that nothing can be drawn in between. */
        fun twice(button: String, saved: () -> Boolean) { val press = test.onNodeWithContentDescription(button).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
            test.runOnUiThread { press(); val end = System.currentTimeMillis() + 5000; while (!saved() && System.currentTimeMillis() < end) { Thread.sleep(5); test.mainClock.scheduler.runCurrent() }; assertTrue(saved(), "saved"); repeat(5) { Thread.sleep(5); test.mainClock.scheduler.runCurrent() }; press() }; test.waitForIdle() }
        twice("Five minutes less") { model.book!!.goal == 25 }; until("both") { model.book!!.goal == 20 }
        open(Place.Settings); test.onNodeWithTag("limits").performScrollTo().performClick(); test.waitForIdle(); twice("Less for Easy math") { math().limit == 75 }; until("both") { math().limit == 70 }
    }
    private fun TestApp.settle() { test.waitForIdle(); Thread.sleep(200); test.waitForIdle() }

    @Test fun `GOAL-1 QUEUE-8 the goal and the limits are changed in Study and in Settings`() = appTest {
        subjects(); open(Place.Study); press("Five minutes more"); until("35") { model.book!!.goal == 35 }; open(Place.Settings); sees("35 min"); press("Five minutes less"); press("Five minutes less"); until("25") { model.book!!.goal == 25 }; sees("Easy math 80%, Number games 80% known"); picture("settings-study")
        test.onNodeWithTag("limits").performScrollTo().performClick(); press("Less for Easy math"); until("75") { math().limit == 75 }; picture("limits"); press("Done")
    }

    /** Two calculations at the same time: the older one could be ready last, and its old numbers stayed. */
    @Test fun `GOAL-1 PERF-2 the numbers shown are always those of the last change`() = appTest {
        subjects(); val latch = java.util.concurrent.CountDownLatch(1); var first = false; slow.set(latch); test.runOnIdle { model.launchHere { services.study.goal(40); model.refreshStudy(); first = true } }; until("it has read 40 and waits") { slow.get() == null }
        var second = false; test.runOnIdle { model.launchHere { services.study.goal(50); model.refreshStudy(); second = true } }; until("the second is ready") { second }; assertEquals(50, model.book!!.goal)
        // A change also starts a calculation by itself. Whichever of them waits: when it is ready at last, its old number must not come back.
        latch.countDown(); until("the first is ready") { first }; repeat(30) { Thread.sleep(10); test.waitForIdle(); assertEquals(50, model.book!!.goal) }
    }

    @Test fun `GOAL-5 the goal is said once a day, after the item, and Stop goes Home`() = appTest {
        val ls = subjects(); runBlocking { services.study.goal(5); val now = services.study.nowMs(); services.study.time(ls[0].id, now - 301_000, now, Deck.Quiz) }; refresh(); assertTrue(model.book!!.ms(model.book!!.today) >= 299_000)
        go(ls[0]); test.onNodeWithTag("start-Cards").performClick(); until("open") { model.session?.ask != null }; runBlocking { val now = services.study.nowMs(); services.study.time(ls[0].id, now - 301_000, now, Deck.Quiz) }
        press("Show answer"); seesNot("Goal done: 5 minutes"); press("3 Knew it"); sees("Goal done: 5 minutes"); sees("Do you want to do them?", true); picture("goal-done"); press("Continue Lecture 1"); assertNotNull(model.session); press("Show answer"); press("3 Knew it"); test.waitForIdle(); assertNull(model.dialog, "Only once a day")
        // The next day it comes again, and Stop always goes Home.
        press("Close the flashcards"); day(); day(); runBlocking { val now = services.study.nowMs(); services.study.time(ls[0].id, now - 301_000, now, Deck.Quiz) }; refresh(); test.onNodeWithTag("start-Cards").performClick(); until("open") { model.session?.ask != null }; press("Show answer"); press("3 Knew it"); sees("Goal done: 5 minutes"); press("Stop"); assertEquals(Place.Home, model.nav.place); assertNull(model.session)
    }

    @Test fun `GOAL-6 GOAL-7 QUEUE-6 a finished subject, everything finished, and the next lecture`() = appTest {
        val ls = subjects()
        fun lastOne(l: NodeState) { work(l, leave = 1); val i = runBlocking { due(l).single() }; test.runOnIdle { model.launchHere { model.openSession("${l.shortName}, ${if (i.deck() == Deck.Quiz) "quiz" else "flashcards"}", i.deck(), l.id, library.subjectOf(l)!!.id, listOf(i.id)) } }; until("open") { model.session?.ask != null }; runBlocking { services.study.answer(i, Outcome.Right) }; test.runOnIdle { model.session!!.goOn() } }
        lastOne(ls[0]); sees("Easy math is done for today"); sees("16 of 16 done, 100% known. Go on with Number games?"); picture("subject-done"); press("Pick a subject"); assertEquals(Place.Study, model.nav.place)
        lastOne(ls[3]); sees("All done for today, 0 minutes"); picture("all-done"); press("Done"); assertNull(model.dialog)
        // Two study days and 80%: the next one is offered, first the goal and then this.
        day(); day(); lastOne(ls[0]); sees("Ready for Lecture 2?"); picture("next-lecture"); press("Later"); sees("Easy math is done for today"); press("Stop"); assertEquals(Place.Home, model.nav.place); assertNull(model.dialog); go(ls[1]); assertNull(model.book!!.lecture(ls[1].id)!!.startedMs)
        day(); test.runOnIdle { model.launchHere { val b = model.book!!; model.openSession("Lecture 1, quiz", Deck.Quiz, ls[0].id, math().id, b.items(ls[0].id).filter { it.deck == Deck.Quiz }.take(1).map { it.id }) } }; until("open") { model.session?.ask != null }; test.runOnIdle { model.session!!.goOn() }
        until("the next lecture, maybe after the goal") { model.dialog != null }; if (test.onAllNodesWithText("Ready for Lecture 2?").fetchSemanticsNodes().isEmpty()) press("Done"); sees("Ready for Lecture 2?"); press("Start Lecture 2"); until("started") { model.book!!.lecture(ls[1].id)!!.startedMs != null }
    }

    @Test fun `PLACE-2 an empty Study explains how to start, and Back goes one level up`() = appTest { open(Place.Study); sees("Nothing is in Study yet"); picture("study-empty"); val ls = subjects(); open(Place.Subject(math().id)); press(model.backLabel); assertEquals(Place.Study, model.nav.place); press(model.backLabel); assertEquals(Place.Home, model.nav.place); assertEquals(4, ls.size) }

    @Test fun `UI-4 UI-5 Study on the upright tablet and in a small window`() { for ((w, h) in listOf(876 to 1400, 620 to 900)) appTest(tablet = w == 876, width = w, height = h) { val ls = subjects(); work(ls[0], leave = 5, wrong = 2); open(Place.Study); sees("Continue Easy math"); picture("study-$w"); open(Place.Subject(math().id)); sees("Queue"); picture("subject-$w"); open(Place.Home); sees("for today", true); picture("home-study-$w") } }
}
