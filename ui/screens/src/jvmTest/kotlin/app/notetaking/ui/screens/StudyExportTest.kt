package app.notetaking.ui.screens

import app.notetaking.application.*
import app.notetaking.application.study.*
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Outcome
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.*

class StudyExportTest {
    @Test fun `DATA-7 the export has the questions with their pictures, and the answers as a table`() = appTest {
        val l = easyLecture(); runBlocking { for (i in store.items(l.id)) { val id = services.study.answer(i, if (i.made!!.value.type == ItemType.OPEN) Outcome.Open else Outcome.Right, "a < b & c", tookMs = 5000); if (i.made!!.value.type == ItemType.OPEN) services.study.grade(i, id, Grade(5, listOf(2, 0), correct = "Yes, that")) } }
        val zip = runBlocking { ZipFile(model.exportEverything { _, _ -> }.path) }; val names = zip.entries().toList().map { it.name }; fun read(n: String) = zip.getInputStream(zip.getEntry(n)).readBytes()
        for (deck in Deck.entries) { val box = if (deck == Deck.Quiz) "Quiz" else "Flashcards"
        val at = "Easy math/${names.first { it.endsWith("/$box/questions.json") }.split('/')[1]}/$box/"; assertEquals(deck == Deck.Quiz, names.any { it.startsWith("${at}img/") })
        // It is a question file that the app reads again, with everything as it was.
        val again = File(folder, "again.zip"); java.util.zip.ZipOutputStream(again.outputStream()).use { z -> for (n in names.filter { it.startsWith(at) }) { z.putNextEntry(java.util.zip.ZipEntry(n.removePrefix(at))); z.write(read(n)) } }
        val back = runBlocking { QuestionReader.read(services.unpacker.open(again.path)) }; assertEquals(emptyList(), back.problems); val old = runBlocking { store.items(l.id) }.filter { it.deck == deck }; assertEquals(old.map { it.made!!.value.content }, back.items.map { it.content }); assertEquals(old.map { i -> i.made!!.value.sources.map { it.page to it.main } }, back.items.map { i -> i.sources.map { it.page - 1 to it.main } }) }
        val table = read("Study answers.html").decodeToString(); assertEquals(16, Regex("<tr><td>").findAll(table).count()); assertTrue("a &lt; b &amp; c" in table); assertTrue("Correct: Yes, that" in table); assertTrue("5 of 10" in table); zip.close()
    }

    @Test fun `DATA-7 PIC-7 two pictures with the same name keep apart in the export`() {
        fun item(id: String, hash: String) = ItemState(id, "l", Latest(ItemCreate("b", ItemType.CARD, "T", ItemContent("Look ![x](img/graph.png)", "Yes"), 1, pictures = mapOf("img/graph.png" to FileRef(hash, 1, "png"))), Stamp(1, OpId("d", 1))))
        val q = StudyExport.questions("L", listOf(item("a", "h1"), item("b", "h2"), item("c", "h1")), emptyMap()); assertEquals(mapOf("img/graph.png" to "h1", "img/graph-2.png" to "h2"), q.pictures.mapValues { it.value.hash }); assertEquals(1, Regex("img/graph-2.png").findAll(q.json).count()); assertEquals(2, Regex("img/graph.png").findAll(q.json).count())
    }
}
