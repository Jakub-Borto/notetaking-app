package app.notetaking.application.study

import app.notetaking.application.*
import app.notetaking.domain.model.*
import kotlin.test.*

class QuizPromptTest {
    private fun part(kind: AiPart.Kind, id: String, pages: Int) = AiPart(kind, "$id file", "path-$id", pages = pages, id = id)
    private fun names(parts: List<AiPart>, known: Set<SourceKey> = emptySet()) = QuizPrompt.name(AiPlan.plan(parts), { p -> parts.firstOrNull { it.path == p } }, known)

    @Test fun `MAKE-6 the examples in the prompt are read by the same code as a real file`() {
        val text = QuizPrompt.text("Make questions.", emptyList()); val json = text.substring(text.indexOf("{ \"format\": 1"), text.indexOf("\n] }") + 4)
        val f = QuestionReader.read(QuestionZip(json, mapOf("img/blocks.png" to ZipPicture("x", "png")))); assertEquals(emptyList(), f.problems); assertEquals(QuestionFile.TYPES.values.toSet(), f.items.map { it.type }.toSet()); assertTrue(f.items.last().onlyInNotes)
        // Claude copies what it sees: an example without sources leads to questions without sources.
        assertTrue(f.items.last().sources.isEmpty()); for (i in f.items.dropLast(1)) { assertFalse(i.onlyInNotes, i.id); assertEquals(listOf("slides-1", "ai-note-1"), i.sources.map { it.key }, i.id) }; assertFalse("leave it out" in text); assertTrue("give only the other one. Keep the\n  question." in text)
        assertEquals("\$\\lfloor 8192 / 40 \\rfloor = 204\$", f.items[5].content.explanation); assertTrue(text.startsWith("Make questions.\n")); assertTrue("\$\$\\\\int_0^1 x\\\\,dx\$\$" in text, "Backslashes are shown twice, as JSON needs them"); assertFalse("existing" in text)
        // Which files are right when they disagree is for the user to say, in the prompt or its MD file.
        for (t in listOf(text, QuizPrompt.text("P", emptyList(), true))) for (w in listOf("truth", "only helps", "disagree", "follow the slides")) assertFalse(w in t, w)
    }

    @Test fun `MAKE-6 FILE-2 every example in the guide for other chats can be imported`() {
        val guide = java.io.File(System.getProperty("repo.root"), "docs/QUESTION_FILES.md").readText().replace("\r\n", "\n"); val files = Regex("```json\n([\\s\\S]*?)\n```").findAll(guide).map { QuestionReader.read(QuestionZip(it.groupValues[1], emptyMap())) }.toList()
        assertEquals(8, files.size); for (f in files) assertEquals(emptyList(), f.problems); assertEquals(QuestionFile.TYPES.values.toSet(), files.flatMap { it.items }.map { it.type }.toSet()); assertTrue(guide.contains(QuizPrompt.EXISTING))
    }

    @Test fun `FILE-6 every file gets a key, parts of one file belong together, and own notes get none`() {
        val s = names(listOf(part(AiPart.Kind.Note, "n", 3), part(AiPart.Kind.Slides, "a", 230), part(AiPart.Kind.Slides, "b", 10), part(AiPart.Kind.AiPdf, "x", 6)))
        assertEquals(listOf(null, "slides-1", "slides-1b", "slides-1c", "slides-2", "ai-note-1"), s.map { it.key?.key }); assertEquals(listOf(KeyPart("a", 200, 30)), s[3].key!!.parts); assertEquals(listOf(3, 100, 100, 30, 10, 6), s.map { it.pages })
        val text = QuizPrompt.text("P", s); assertTrue("slides-1b = \"a file (part 2 of 3).pdf\", pages 1 to 100" in text); assertTrue("my own notes, never a source: \"n file.pdf\"" in text)
    }

    @Test fun `FILE-6 a key keeps its meaning when files are added later`() {
        val a = part(AiPart.Kind.Slides, "a", 120); val b = part(AiPart.Kind.Slides, "b", 10); val first = names(listOf(a)).mapNotNull { it.key }.toSet(); assertEquals(setOf("slides-1", "slides-1b"), first.map { it.key }.toSet())
        val then = names(listOf(b, a), first); assertEquals(listOf("slides-2", "slides-1", "slides-1b"), then.map { it.key!!.key }); assertEquals(first, then.drop(1).map { it.key!! }.toSet())
        // Many files are combined into one, which then has a key of its own.
        val many = List(25) { part(AiPart.Kind.Slides, "s$it", 3) }; val c = names(many, first).single(); assertEquals("slides-2", c.key!!.key); assertEquals(KeyPart("s24", 0, 3, 72), c.key.parts.last()); assertEquals(75, c.pages)
        // Both devices gave the same key to different files: it is not used again.
        val two = setOf(SourceKey("slides-1", listOf(KeyPart("b", 0, 10))), SourceKey("slides-1", listOf(KeyPart("a", 0, 120)))); assertEquals("slides-2", names(listOf(b), two).single().key!!.key)
        assertEquals(10, names(List(12) { part(AiPart.Kind.Slides, "t$it", 1) }).map { it.key!!.key }.indexOf("slides-11"), "Two digits are no problem")
    }

    @Test fun `MAKE-7 DEL-1 more questions name what is there and what is often wrong`() {
        val i = ItemState("i", "l", Latest(ItemCreate("b", ItemType.SINGLE, "Topic", ItemContent("See ![a graph](img/g.png)", "E", listOf("x", "y"), listOf(1)), 1), Stamp(1, OpId("d", 1)))); val json = QuizPrompt.existing(listOf(i)); assertTrue("See [picture: a graph]" in json); assertFalse("img/" in json); assertTrue("\"single\"" in json)
        val text = QuizPrompt.text("P", emptyList(), true, listOf("Limits", "Series")); assertTrue("Return only the new ones" in text); assertTrue("make more about them: Limits; Series" in text); assertFalse("often get" in QuizPrompt.text("P", emptyList(), true))
        assertEquals(20, AiPlan.plan(List(20) { part(AiPart.Kind.Note, "n$it", 1) }).size); assertEquals(1, AiPlan.plan(List(20) { part(AiPart.Kind.Note, "n$it", 1) }, more = 1).size, "The file with the questions counts too")
    }
}
