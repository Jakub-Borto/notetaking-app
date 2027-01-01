package app.notetaking.ui.screens

import app.notetaking.application.PickedFile
import app.notetaking.application.Place
import app.notetaking.domain.model.*
import java.io.File
import kotlin.test.*

/** Files that are dragged from the computer onto a box of a lecture. Dragging itself is tried in the real app with `scripts/try_drop.py`. */
class DropIntoTest {
    private val subject = File(System.getProperty("repo.root"), "testdata/study/test-subject")
    private fun file(end: String) = File(subject, "Lecture 1 Addition - $end").let { assertTrue(it.exists()); PickedFile(it.name, it.path) }
    private fun TestApp.open(): NodeState { samples(); val l = named("Lecture 2: Matrices"); test.runOnIdle { model.go(Place.Inside(l.id)) }; sees("Recordings"); return l }
    private fun TestApp.states() = DropPlace.entries.filter { p -> test.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("lit") { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.StateDescription) { "" } in listOf("${p.title} takes these files", "Let go to add to ${p.title}") }).fetchSemanticsNodes().isNotEmpty() }

    @Test fun `DROP-1 only the boxes where the dragged files belong light up`() = appTest {
        open(); assertEquals(emptyList(), states())
        for ((names, want) in listOf(listOf("a.PDF") to listOf(DropPlace.Slides, DropPlace.AiNotes), listOf("a.mp3") to listOf(DropPlace.Recordings), listOf("b.m4a", "c.wav") to listOf(DropPlace.Recordings), listOf("q.zip") to listOf(DropPlace.Quiz, DropPlace.Cards), listOf("a.pdf", "b.mp3") to listOf(DropPlace.Slides, DropPlace.Recordings, DropPlace.AiNotes), listOf("a.exe") to emptyList())) {
            test.runOnIdle { model.dragged.kinds = names.mapTo(HashSet(), ::fileKind); model.dragged.over = want.firstOrNull() }; test.waitForIdle(); assertEquals(want, states(), "$names"); if (want.isNotEmpty()) picture("drop-${fileKind(names[0])}-${names.size}")
        }
        test.runOnIdle { model.dragged.end() }; test.waitForIdle(); assertEquals(emptyList(), states())
    }

    @Test fun `DROP-2 the box where they are let go decides, also for several at once`() = appTest {
        val l = open(); val count = { t: NodeType -> store.library.value.children(l.id, t).size }; val slides = count(NodeType.Pdf); val ai = count(NodeType.AiNote)
        test.runOnIdle { dropInto(model, l, DropPlace.Slides, listOf(file("Slides.pdf"), file("AI note.pdf"))) }; sees("Add these 2 files to Slides?"); sees("Lecture 1 Addition - Slides.pdf"); sees("Lecture 1 Addition - AI note.pdf"); picture("drop-question"); press("Cancel"); test.waitForIdle(); assertNull(model.dialog); assertEquals(slides, count(NodeType.Pdf), "Cancel adds nothing")
        test.runOnIdle { dropInto(model, l, DropPlace.Slides, listOf(file("Slides.pdf"), file("AI note.pdf"))) }; assertEquals(slides, count(NodeType.Pdf), "Nothing before the answer"); press("Add to Slides"); toast("2 files added to Slides"); assertEquals(slides + 2, count(NodeType.Pdf)); assertEquals(ai, count(NodeType.AiNote))
        test.runOnIdle { dropInto(model, l, DropPlace.AiNotes, listOf(file("AI note.pdf"), PickedFile("x.mp3", "nowhere"))) }; sees("Add this file to AI notes?"); sees("Left out, because AI notes takes PDFs: x.mp3"); press("Add to AI notes"); toast("1 file added to AI notes"); assertEquals(ai + 1, count(NodeType.AiNote)); assertEquals(slides + 2, count(NodeType.Pdf))
        test.runOnIdle { dropInto(model, l, DropPlace.Recordings, listOf(file("Slides.pdf"))) }; toast("Nothing was added. Recordings takes recordings."); assertNull(model.dialog)
    }

    @Test fun `DROP-2 IMP-1 several zips are checked one after the other`() = appTest {
        val l = open(); val kinds = { model.book?.items(l.id).orEmpty().groupingBy { it.deck }.eachCount() }
        test.runOnIdle { dropInto(model, l, DropPlace.Quiz, listOf(file("Quiz.zip"), file("More quiz.zip"))) }; press("Add 11 questions"); press("Add 3 questions"); until("both") { kinds() == mapOf(Deck.Quiz to 14) }
        test.runOnIdle { dropInto(model, l, DropPlace.Cards, listOf(file("Flashcards.zip"))) }; press("Add 5 flashcards"); until("cards") { kinds() == mapOf(Deck.Quiz to 14, Deck.Cards to 5) }
    }

    @Test fun `DROP-3 next to the boxes nothing is guessed, except for questions`() = appTest {
        val l = open(); val before = store.library.value.all.size; test.runOnIdle { dropBeside(model, l, listOf(file("Slides.pdf"))) }; toast("Nothing was added. Let go of PDFs on “Slides” or “AI notes”, and of recordings on “Recordings”."); assertEquals(before, store.library.value.all.size)
        test.runOnIdle { dropBeside(model, l, listOf(PickedFile("a.exe", "a"))) }; toast("Only PDFs, recordings and zips with questions can be dropped here"); test.runOnIdle { dropBeside(model, l, listOf(file("Flashcards.zip"))) }; press("Add 5 flashcards")
    }
}
