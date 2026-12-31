package app.notetaking.ui.screens

import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.model.*
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.*

/** Files that come from another app, as from Android's share menu (SHARE-2). */
@OptIn(ExperimentalTestApi::class)
class ShareTest {
    private val folder = java.nio.file.Files.createTempDirectory("share").toFile(); private val stem = "Lecture 1 Addition"
    @AfterTest fun clean() { folder.deleteRecursively() }
    /** A copy, because the app may delete what was picked. */
    private fun shared(name: String, from: File) = PickedFile(name, File(folder, java.util.UUID.randomUUID().toString()).also { from.copyTo(it) }.path)
    private fun phone(run: TestApp.() -> Unit) = appTest(tablet = true, width = 384, height = 780, audio = FakeAudio(folder), run = run)

    @Test fun `SHARE-2 a recording goes into the lecture that was used last, and the file stays as it is`() = phone {
        samples(); val l = named("Lecture 3: Eigenvalues"); runBlocking { services.organizer.rename(l.id, "Lecture 3: Eigenvalues ") }; val f = File(folder, "talk.m4a").apply { writeBytes(ByteArray(5000) { it.toByte() }) }
        test.runOnIdle { model.shared(listOf(shared("Talk of today.m4a", f))) }; sees("Which lecture?"); sees("Talk of today.m4a"); picture("phone-share"); val first = test.onAllNodes(SemanticsMatcher("a lecture") { n -> n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null }?.startsWith("share-") == true }).fetchSemanticsNodes().minBy { it.boundsInRoot.top }.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag]; assertTrue("Lecture 3" in first, first)
        pressTag(first); toast("1 file added to Lecture 3"); val r = library.children(l.id, NodeType.Recording).single(); assertEquals("Talk of today", r.name); assertContentEquals(f.readBytes(), File(services.files.path(r.file!!.hash)!!).readBytes()); assertEquals(Place.Inside(l.id), model.nav.place)
    }

    @Test fun `SHARE-2 for a PDF it asks what it is, and a new lecture gets a name and a folder`() = phone {
        samples(); val pdf = File(subjectFiles, "$stem - AI note.pdf"); test.runOnIdle { model.shared(listOf(shared("Summary.pdf", pdf))) }; press("New lecture"); type("Name", "Lecture 9: Limits"); press("Algorithms"); picture("phone-share-new"); press("Create lecture"); sees("What is this PDF?"); press("AI notes"); toast("1 file added to Lecture 9")
        val l = named("Lecture 9: Limits"); assertEquals("Algorithms", library.parentOf(l)!!.name); assertEquals("Summary", library.children(l.id, NodeType.AiNote).single().name); assertTrue(library.children(l.id, NodeType.Pdf).isEmpty())
        test.runOnIdle { model.shared(listOf(shared("Slides.pdf", File(subjectFiles, "$stem - Slides.pdf")))) }; press("Lecture 9: Limits"); press("Slides"); until("slides") { library.children(l.id, NodeType.Pdf).size == 1 }
    }

    @Test fun `SHARE-2 IMP-1 several question files come one after the other, each with the normal check`() = phone {
        val l = easyLecture(questions = false); test.runOnIdle { model.shared(listOf("Quiz", "Flashcards").map { shared("$it.zip", File(subjectFiles, "$stem - $it.zip")) }) }; press(l.name)
        sees("11 questions are ready", true); press("Add 11 questions"); sees("5 flashcards are ready", true); assertEquals(11, runBlocking { store.items(l.id) }.size); press("Add 5 flashcards"); until("both") { runBlocking { store.items(l.id) }.size == 16 }
    }

    @Test fun `SHARE-2 something else is refused in plain words`() = phone { samples(); test.runOnIdle { model.shared(listOf(shared("photo.xyz", File(subjectFiles, "$stem - Quiz.zip")))) }; toast("Only recordings, PDFs and question files can be added to a lecture"); assertNull(model.dialog) }
}
