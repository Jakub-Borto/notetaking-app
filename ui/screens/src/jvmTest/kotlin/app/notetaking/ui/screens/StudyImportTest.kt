package app.notetaking.ui.screens

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.application.study.QuizPrompt
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Outcome
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import java.io.File
import kotlin.test.*

/** Getting questions into a lecture, with the files of the test subject. */
class StudyImportTest {
    private val given = File(System.getProperty("repo.root"), "testdata/study"); private val tmp = java.nio.file.Files.createTempDirectory("study-ui").toFile()
    @AfterTest fun clean() { tmp.deleteRecursively() }
    private fun copy(name: String) = File(given, name).let { f -> PickedFile(f.name, File(tmp, "${System.nanoTime()}-${f.name}").also { f.copyTo(it) }.path) }
    private val quiz = "test-subject/Lecture 1 Addition - Quiz.zip"; private val cards = "test-subject/Lecture 1 Addition - Flashcards.zip"

    /** As the user does it: a folder, a lecture, the slides and the AI note. */
    private fun TestApp.lecture(pdfs: Boolean = true): NodeState {
        val id = runBlocking { val f = services.organizer.folder("Easy math", null, "yellow"); val l = services.organizer.lecture("Lecture 1: Addition", f)
            if (pdfs) for ((name, type) in listOf("Slides" to NodeType.Pdf, "AI note" to NodeType.AiNote)) { val p = copy("test-subject/Lecture 1 Addition - $name.pdf"); val pages = Loader.loadPDF(File(p.path)).use { it.numberOfPages }; services.organizer.file(type, name, l, services.files.add(p.path, "pdf").copy(pages = pages)) }; l }
        test.runOnIdle { model.go(Place.Inside(id)) }; until("the lecture") { library[id] != null && model.book?.lecture(id) != null }; return library[id]!!
    }
    private fun TestApp.import(name: String, deck: Deck = if ("lashcards" in name) Deck.Cards else Deck.Quiz) { platform.picks = listOf(copy(name)); test.onNodeWithTag("import-${deck.name}").performScrollTo().performClick(); test.waitForIdle() }
    /** Both files, each in its own box. */
    private fun TestApp.importBoth(l: NodeState) { import(quiz); press("Add 11 questions"); until("questions") { count(l) == 11 }; import(cards); press("Add 5 flashcards"); until("cards") { count(l) == 16 } }
    private fun TestApp.count(l: NodeState) = model.book?.items(l.id)?.size ?: 0

    /** What is in the zip that came into Downloads last. */
    private fun TestApp.inZip(): Map<String, ByteArray> = java.util.zip.ZipInputStream(platform.downloads.values.last().inputStream()).use { z -> generateSequence { z.nextEntry }.associate { it.name to z.readBytes() } }

    @Test fun `MAKE-1 IMP-1 IMP-2 IMP-5 questions are checked, added and taken back`() = appTest {
        val l = lecture(); sees("No questions yet.", true); sees("Questions show up here after you import them."); picture("study-lecture-empty"); import(quiz); sees("11 questions are ready"); sees("6 choice, 1 order, 1 match, 2 typed, 1 open, 4 pictures"); picture("study-import"); assertEquals(0, count(l), "Nothing before the user says yes")
        press("Cancel"); assertEquals(0, count(l)); import(cards); sees("5 flashcards are ready"); sees("Import flashcards"); press("Add 5 flashcards"); toast("5 flashcards added"); until("cards") { count(l) == 5 }; sees("5 cards. 5 due today"); sees("Questions show up here after you import them.")
        import(quiz); press("Add 11 questions"); toast("11 questions added"); until("added") { count(l) == 16 }; sees("11 questions, 6 types. 11 due today"); sees("16 items. Not in Study."); picture("study-lecture")
        press("Undo"); toast("taken back"); until("only the questions are gone") { count(l) == 5 }; press("Bin"); sees("Import from Lecture 1: Addition, 11 items"); picture("study-bin"); press("Restore"); toast("The import was restored"); until("back") { count(l) == 16 }
    }

    @Test fun `IMP-1 IMP-5 each box takes only its own kind, also from a file that has both`() = appTest {
        val l = lecture(false); fun kinds() = model.book?.items(l.id).orEmpty().groupingBy { it.deck }.eachCount()
        import(cards, Deck.Quiz); sees("There are no questions in this file"); sees("It has 5 flashcards. Press “Import” in the box “Flashcards” to add them."); picture("study-other-kind"); press("OK"); import(quiz, Deck.Cards); sees("There are no flashcards in this file"); press("OK"); assertEquals(0, count(l))
        import("good.zip", Deck.Quiz); sees("2 flashcards in this file are left out. Press “Import” in the box “Flashcards” for them.", true); picture("study-left-out"); press("Add 8 questions"); until("only questions") { kinds() == mapOf(Deck.Quiz to 8) }; import("good.zip", Deck.Cards); press("Add 2 flashcards"); until("and cards") { kinds() == mapOf(Deck.Quiz to 8, Deck.Cards to 2) }
        // Removing the questions leaves the flashcards alone.
        press("More for the quiz"); press("Imports"); sees("8 questions", true); press("Remove this import"); until("no questions") { kinds() == mapOf(Deck.Cards to 2) }; sees("There are no imports here."); press("Close")
        // Dropped on the lecture: each kind goes into its box, as an import of its own. "Undo" takes back both.
        test.runOnIdle { readQuestions(model, l, copy("good.zip"), null) }; press("Add 10 items"); until("dropped") { kinds() == mapOf(Deck.Quiz to 8, Deck.Cards to 4) }; assertEquals(listOf(2, 2, 8, 8), runBlocking { store.imports() }.map { it.made!!.value.items }.sorted()); press("Undo"); until("undone") { kinds() == mapOf(Deck.Cards to 2) }
    }

    @Test fun `IMP-5 an import of both kinds from version 2_0_0 says so in both boxes`() = appTest {
        val l = lecture(false); runBlocking { services.study.run { add(check(l.id, "Old.zip", services.unpacker.open(copy("good.zip").path))) } }; until("there") { count(l) == 10 }
        press("More for the flashcards"); press("Imports"); sees("8 questions and 2 flashcards", true); press("Close"); press("More for the quiz"); press("Imports"); sees("8 questions and 2 flashcards", true); press("Remove this import"); until("removed") { count(l) == 0 }
    }

    @Test fun `DEL-3 DEL-1 all questions or all flashcards are deleted at once, undone, and restored from the bin`() = appTest {
        val l = lecture(); importBoth(l); import("test-subject/Lecture 1 Addition - More quiz.zip"); press("Add 3 questions"); until("more") { count(l) == 19 }; fun kinds() = model.book?.items(l.id).orEmpty().groupingBy { it.deck }.eachCount()
        // One was deleted on its own before: it stays deleted when all others come back.
        val alone = runBlocking { store.items(l.id).first { it.deck == Deck.Quiz } }; runBlocking { services.study.answer(store.items(l.id).last { it.deck == Deck.Quiz }, Outcome.Right); services.study.delete(alone) }; until("one less") { count(l) == 18 }
        press("More for the quiz"); picture("study-menu"); press("Delete all questions"); toast("13 questions deleted"); until("only cards") { kinds() == mapOf(Deck.Cards to 5) }; sees("Questions show up here after you import them."); press("Undo"); toast("13 questions restored"); until("back") { kinds() == mapOf(Deck.Quiz to 13, Deck.Cards to 5) }; assertEquals(1, runBlocking { store.items(l.id).sumOf { store.answers(it.id).size } })
        press("More for the flashcards"); press("Delete all flashcards"); toast("5 flashcards deleted"); until("only questions") { kinds() == mapOf(Deck.Quiz to 13) }
        press("Bin"); sees("Import from Lecture 1: Addition, 5 items"); press("Restore", 0); until("restored") { kinds() == mapOf(Deck.Quiz to 13, Deck.Cards to 5) }
    }

    @Test fun `DEL-3 an import of both kinds loses only the kind that was deleted`() = appTest {
        val l = lecture(false); runBlocking { services.study.run { add(check(l.id, "Old.zip", services.unpacker.open(copy("good.zip").path))) } }; until("there") { count(l) == 10 }; fun kinds() = model.book?.items(l.id).orEmpty().groupingBy { it.deck }.eachCount()
        press("More for the flashcards"); press("Delete all flashcards"); toast("2 flashcards deleted"); until("questions stay") { kinds() == mapOf(Deck.Quiz to 8) }; press("Undo"); until("back") { kinds() == mapOf(Deck.Quiz to 8, Deck.Cards to 2) }
        // In Study, a lecture without questions is empty and not learned.
        runBlocking { services.study.mark(services.organizer.folder("Other", null, "blue"), true); services.study.mark(l.parent!!, true); services.study.add(listOf(l.id)) }; press("More for the quiz"); press("Delete all questions"); press("More for the flashcards"); press("Delete all flashcards"); until("empty") { count(l) == 0 }; assertEquals(emptyList(), runBlocking { services.study.finish() }); assertTrue(library[l.id]!!.isQueued); sees("No questions yet", true)
    }

    @Test fun `IMP-4 a broken file changes nothing and says exactly what is wrong`() = appTest {
        val l = lecture(false); import("broken.zip"); sees("This file can’t be imported"); sees("item 4 (q4): \"steps\" is missing", true); picture("study-broken"); press("Copy error for Claude"); assertTrue(platform.clipboard.startsWith("The question file has these problems. Please fix them and give me the whole zip again.\n\nitem 1 (q1): picture")); press("Close"); assertEquals(0, count(l))
        platform.picks = listOf(PickedFile("x.zip", File(tmp, "x.zip").apply { writeText("PK nothing") }.path)); test.onNodeWithTag("import-Quiz").performClick(); toast("This zip is damaged")
    }

    @Test fun `FILE-6 IMP-2 with several PDFs the user says which one is meant, and missing pages are listed`() = appTest {
        val l = lecture(); runBlocking { val p = copy("test-subject/Lecture 2 Subtraction - Slides.pdf"); services.organizer.file(NodeType.Pdf, "Other slides", l.id, services.files.add(p.path, "pdf").copy(pages = 5)) }; import(quiz); sees("Which PDF is meant?"); sees("“slides-1”"); picture("study-which"); test.onNodeWithText("Continue").assertExists(); press("Slides", 0); press("Continue"); press("Add 11 questions"); until("added") { count(l) == 11 }
        val slides = library.children(l.id, NodeType.Pdf).first { it.name == "Slides" }.id; assertTrue(runBlocking { store.items(l.id) }.flatMap { it.made!!.value.sources }.any { it.file == slides })
    }

    @Test fun `DEL-2 DEL-1 PIC-1 PIC-4 MATH-1 MATH-2 SRC-5 all questions can be read, with pictures and formulas, and deleted`() = appTest(height = 1400) {
        val l = lecture(); importBoth(l); test.runOnIdle { model.toasts.current = null }; press("More for the quiz"); press("Show all questions"); sees("Lecture 1: Addition, 11 questions")
        press("What is the result?"); until("the formula") { test.onAllNodesWithContentDescription("\\sum_{i=1}^{3} i = 1 + 2 + 3").fetchSemanticsNodes().isNotEmpty() }; until("fonts") { Formulas.isReady }
        // Letters, not only lines: RaTeX draws nothing for them as long as its fonts are missing.
        val drawn = test.onNodeWithContentDescription("\\sum_{i=1}^{3} i = 1 + 2 + 3").captureToImage().toPixelMap(); val light = (0 until drawn.width * drawn.height).count { drawn[it % drawn.width, it / drawn.width].red > .6f }; assertTrue(light > 250, "$light light pixels"); picture("study-formula")
        press("Which number is missing?"); until("the picture") { test.onAllNodesWithTag("picture").fetchSemanticsNodes().size == 2 }; sees("Slide 3, AI note, page 2"); until("drawn") { model.pictures.version > 0 }; test.waitForIdle(); picture("study-question")
        press("Delete question"); toast("Question deleted"); until("deleted") { count(l) == 15 }; press("Undo"); toast("Question restored"); until("restored") { count(l) == 16 }; press("Close")
        press("More for the flashcards"); press("Show all flashcards"); press("What was the trick with the fingers?"); sees("Only in your handwritten notes"); press("Close"); press("More for the quiz"); press("Imports"); sees("11 questions", true); seesNot("Flashcards.zip"); picture("study-imports"); press("Remove this import"); until("removed") { count(l) == 5 }; sees("There are no imports here."); press("Close")
    }

    @Test fun `PROMPT-1 three prompts in one window, each inherited on its own`() = appTest {
        val l = lecture(); press("Add own prompt"); sees("Prompts for “Lecture 1: Addition”"); sees("Empty: the app has a simple one", true); type("Quiz and flashcards", "Only two questions"); sees("Empty: the one for quiz and flashcards is used."); picture("study-prompts"); press("Save prompts"); toast("Prompts saved"); until("saved") { library[l.id]!!.quizPrompt == "Only two questions" }
        assertNull(library[l.id]!!.prompt); sees("Quiz and flashcards: own"); sees("No prompt yet"); press("Edit prompt"); type("Quiz and flashcards", ""); press("Save prompts"); until("removed") { library[l.id]!!.quizPrompt == null }
    }

    @Test fun `MAKE-2 MAKE-3 MAKE-4 MAKE-6 MAKE-7 MAKE-8 files for a quiz, and for more questions later`() = appTest {
        val l = lecture(); runBlocking { services.organizer.prompt(l.parent!!, "Explain it"); services.study.prompt(l.parent!!, PromptOf.QUIZ, "Easy questions please") }; fun on(name: String, yes: Boolean) = test.onNodeWithContentDescription(name).let { if (yes) it.assertIsOn() else it.assertIsOff() }
        press("Get files for AI"); sees("Prompt from: Easy math"); sees("Explain it"); on("AI notes", false); press("Quiz and flashcards"); sees("Easy questions please"); on("AI notes", true); on("Slides", true); picture("study-files"); press("Copy prompt and get files"); sees("Prompt copied, files ready"); sees("Download the files that Claude makes, come back and press “Import” under “Quiz” and under “Flashcards”"); picture("study-files-ready")
        val text = platform.clipboard; assertTrue(text.startsWith("Easy questions please\n")); assertTrue("slides-1 = \"Slides.pdf\", pages 1 to 5" in text); assertTrue("ai-note-1 = \"AI note.pdf\", pages 1 to 2" in text); assertFalse(QuizPrompt.EXISTING in text); assertTrue("Give me two zip files" in text); assertEquals(setOf("Slides.pdf", "AI note.pdf"), inZip().keys); assertEquals(2, library[l.id]!!.keys.size); press("Done")
        // More: the old questions go along, and what is often wrong is named.
        platform.downloads.clear(); importBoth(l); runBlocking { val i = store.items(l.id).first { it.made!!.value.topic == "Rules" }; services.study.answer(i, Outcome.Wrong) }; until("counted") { model.book!!.weakTopics(l.id) == listOf("Rules") }
        press("More questions"); sees("Quiz prompt from: Easy math"); on("Existing questions", true); picture("study-more"); press("Copy prompt and get files"); sees("Prompt copied, files ready"); assertTrue("make more about them: Rules" in platform.clipboard); assertTrue("Return only the new ones" in platform.clipboard); assertTrue("slides-1 = \"Slides.pdf\"" in platform.clipboard)
        val old = inZip().getValue(QuizPrompt.EXISTING); assertTrue("[picture: " in old.decodeToString()); assertEquals(2, library[l.id]!!.keys.size, "The same files keep their keys"); press("Done")
        // The second file joins, and progress stays.
        import("test-subject/Lecture 1 Addition - More quiz.zip"); press("Add 3 questions"); until("more") { count(l) == 19 }; import("test-subject/Lecture 1 Addition - More flashcards.zip"); press("Add 2 flashcards"); until("more cards") { count(l) == 21 }; assertEquals(1, runBlocking { store.items(l.id).sumOf { store.answers(it.id).size } })
    }

    @Test fun `IMP-6 when everything was learned, the app asks whether to study the new ones`() = appTest {
        val l = lecture(); importBoth(l); runBlocking { services.study.mark(l.parent!!, true); services.study.add(listOf(l.id)); for (i in store.items(l.id)) services.study.answer(i, Outcome.Easy); assertEquals(listOf(l.id), services.study.finish()) }
        import("test-subject/Lecture 1 Addition - More quiz.zip"); press("Add 3 questions"); sees("Study the new ones?"); press("Yes"); until("back") { library[l.id]!!.isQueued }; until("only the new ones") { model.book!!.today(l.parent!!).left.size == 3 }
    }

    @Test fun `UI-5 the lecture page fits on the tablet, upright and across, and in a small window`() { for ((w, h) in listOf(1400 to 876, 876 to 1400, 1020 to 900, 640 to 700)) appTest(tablet = w > 640 && w != 1020, width = w, height = h) {
        val l = lecture(); importBoth(l); test.runOnIdle { model.toasts.current = null }; test.waitForIdle(); picture("study-lecture-$w"); press("Get files for AI"); sees("Quiz and flashcards"); picture("study-files-$w"); press("Cancel")
    } }
}
