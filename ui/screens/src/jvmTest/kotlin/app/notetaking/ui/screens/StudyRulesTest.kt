package app.notetaking.ui.screens

import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.application.study.QuizPrompt
import app.notetaking.domain.model.*
import app.notetaking.domain.study.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.*

/** Rules of docs/STUDY.md that are easy to forget. */
class StudyRulesTest {
    private fun TestApp.zip(json: String): String { val f = File(folder, "own-${System.nanoTime()}.zip"); ZipOutputStream(f.outputStream()).use { it.putNextEntry(ZipEntry("questions.json")); it.write(json.toByteArray()) }; return f.path }
    private fun TestApp.add(l: NodeState, path: String) = runBlocking { services.study.run { add(check(l.id, "own.zip", services.unpacker.open(path))) } }
    private fun TestApp.start(l: NodeState, deck: Deck, ids: List<Id>? = null) { val b = model.book!!; test.runOnIdle { model.launchHere { model.openSession("Lecture 1, quiz", deck, l.id, null, ids ?: b.items(l.id).filter { it.deck == deck }.map { it.id }) } }; until("open") { model.session?.ask != null } }

    @Test fun `DATA-6 a lecture in the bin disappears from Study, and comes back with its progress and its place`() = appTest {
        val l = easyLecture(); val f = library.parentOf(l)!!; val second = easyLecture(2, f.id); runBlocking { services.study.mark(f.id, true); services.study.add(listOf(l.id, second.id)); for (i in store.items(l.id).take(8)) services.study.answer(i, Outcome.Right) }
        until("counted") { model.book!!.ofLecture(l.id).known.percent == 50 }; runBlocking { services.organizer.delete(l.id) }; until("gone") { library.queue(f.id).map { it.id } == listOf(second.id) && model.book!!.lecture(l.id) == null }; test.runOnIdle { model.go(Place.Subject(f.id)) }; seesNot("Lecture 1: Addition"); sees("Lecture 2: Subtraction")
        runBlocking { services.organizer.restore(l.id) }; until("back") { library.queue(f.id).map { it.id } == listOf(l.id, second.id) && model.book!!.ofLecture(l.id).known.percent == 50 }; sees("Lecture 1: Addition")
    }

    @Test fun `PERF-2 writing in a note does not calculate Study again, and a new day does`() = appTest {
        samples(); easyLecture(); test.runOnIdle { model.go(Place.Note(named("Eigenvalues").id)) }; settled(); val before = model.book; draw(0, 1000 to 1000, 3000 to 1500); settled(); Thread.sleep(300); test.waitForIdle(); assertSame(before, model.book)
        test.runOnIdle { model.cameBack() }; Thread.sleep(100); test.waitForIdle(); assertSame(before, model.book); ahead = StudyDay.MS; test.runOnIdle { model.cameBack() }; until("the next day") { model.book!!.today == before!!.today + 1 }
    }

    @Test fun `FILE-5 IMP-3 the same file twice gives new items and mixes nothing up`() = appTest {
        val l = easyLecture(); val before = runBlocking { store.items(l.id) }; runBlocking { services.study.answer(before[0], Outcome.Right) }; val path = File(System.getProperty("repo.root"), "testdata/study/test-subject").listFiles()!!.first { it.name.startsWith("Lecture 1") && it.name.endsWith("- Questions.zip") }.path; add(l, path)
        val all = runBlocking { store.items(l.id) }; assertEquals(32, all.size); assertEquals(32, all.map { it.id }.toSet().size); assertEquals(1, runBlocking { all.sumOf { store.answers(it.id).size } }); until("shown") { model.book!!.items(l.id).size == 32 }
    }

    @Test fun `PIC-3 DATA-4 a picture that is not there yet is described, and the quiz works`() = appTest {
        val l = easyLecture(); val item = runBlocking { store.items(l.id) }.first { it.made!!.value.type == ItemType.SINGLE && "![" in it.made!!.value.content.question }; val f = item.made!!.value.pictures.values.first(); assertTrue(File(runBlocking { services.files.path(f.hash) }!!).delete())
        val words = Regex("!\\[([^]]*)]").find(item.made!!.value.content.question)!!.groupValues[1]; start(l, Deck.Quiz, listOf(item.id)); sees(words, true); picture("quiz-no-picture"); test.onAllNodesWithTag("option")[model.session!!.ask!!.options.indexOf(item.made!!.value.content.correct[0])].performScrollTo().performClick(); press("Check answer"); sees("Right")
    }

    @Test fun `FILE-3 FILE-4 MATH-3 HTML is plain text, and a broken formula is shown as it is written`() = appTest {
        val l = easyLecture(questions = false); val broken = "\\frac{1}{"; fun j(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
        add(l, zip("""{"format":1,"lecture":"L","items":[{"id":"1","type":"single","topic":"T","question":${j("Look <b>here</b>\n\n- one\n- two\n\n| A | B |\n|---|---|\n| cell | x |\n\n\$$broken\$")},"options":["**Yes**",${j("No \$x^2\$")}],"correct":[0],"explanation":"`code`","sources":[]},{"id":"2","type":"card","topic":"T","front":${j("Front \$$broken\$")},"back":"Back","sources":[]}]}""")); until("there") { model.book!!.items(l.id).size == 2 }
        Formulas.let { f -> until("fonts") { f.isReady } }; start(l, Deck.Quiz); sees("<b>here</b>", true); sees("cell"); sees("two"); sees(broken, true); picture("quiz-markdown"); test.onAllNodesWithTag("option")[model.session!!.ask!!.options.indexOf(0)].performClick(); press("Check answer"); sees("code", true); sees("No source found"); press("Close the quiz"); start(l, Deck.Cards); sees(broken, true)
    }

    @Test fun `MAKE-5 the first quiz prompt is there until the user writes one`() = appTest { val l = easyLecture(questions = false); assertNull(library.quizPromptFor(l, PromptOf.QUIZ)); go(l); press("Get files for AI"); press("Quiz and flashcards"); sees(QuizPrompt.FIRST.lines()[0], true) }

    @Test fun `MATH-5 a text box in a note shows dollars and braces as they are typed`() { val f = File(System.getProperty("repo.root"), "ui/canvas/src/commonMain"); assertTrue(f.walkTopDown().filter { it.extension == "kt" }.none { "Formulas" in it.readText() || "ratex" in it.readText().lowercase() }) }
}
