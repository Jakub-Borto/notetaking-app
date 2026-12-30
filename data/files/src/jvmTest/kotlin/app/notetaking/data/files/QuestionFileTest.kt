package app.notetaking.data.files

import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.application.study.*
import app.notetaking.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.*

class QuestionFileTest {
    private val given = File(System.getProperty("repo.root"), "testdata/study"); private val home = Files.createTempDirectory("questions").toFile(); private val reader = ZipReader(File(home, "out"), Dispatchers.IO)
    private fun open(f: File) = runBlocking { reader.open(f.path) }
    private fun json(items: String) = QuestionReader.read(QuestionZip("{\"format\":1,\"items\":[$items]}", emptyMap()))
    private fun zip(vararg files: Pair<String, ByteArray>) = File(home, "z${System.nanoTime()}.zip").also { f -> ZipOutputStream(f.outputStream()).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } } }
    private val rest = "\"topic\":\"T\",\"question\":\"Q\",\"explanation\":\"E\",\"sources\":[]"; private val png = ByteArray(20).also { byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).copyInto(it) }
    private val card = "{\"id\":\"c\",\"type\":\"card\",\"topic\":\"T\",\"front\":\"F\",\"back\":\"B\",\"sources\":[]}"
    @AfterTest fun clean() { home.deleteRecursively() }

    @Test fun `FILE-2 the good file has one item of every type`() {
        val f = QuestionReader.read(open(File(given, "good.zip"))); assertEquals(emptyList(), f.problems); assertEquals(10, f.items.size); assertEquals((1..7).toSet(), f.items.map { it.type }.toSet())
        val i = f.items.associateBy { it.id }; assertEquals(listOf(0, 1, 3), i["q3"]!!.content.correct); assertTrue(i["q2"]!!.content.fixedOrder); assertEquals(4902.0, i["q6"]!!.content.number!!.value); assertEquals("One entry per block", i["q5"]!!.content.pairs[1].meaning); assertEquals(3, i["q8"]!!.content.points.size); assertEquals(setOf("img/tombstone.png"), i["c1"]!!.pictures)
        assertEquals(NamedSource("slides-1", 34, true), i["q1"]!!.sources.first()); assertTrue("\\sum" in i["c2"]!!.content.explanation)
    }

    @Test fun `IMP-4 PIC-6 the broken file gives exactly the three problems`() {
        val want = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(File(given, "expected-import-errors.json").readText()).map { it.groupValues[1].replace("\\\"", "\"") }.drop(1).toList(); assertEquals(3, want.size)
        assertEquals(want, QuestionReader.read(open(File(given, "broken.zip"))).problems)
    }

    @Test fun `MAKE-7 the second file works, and has the picture it names`() = assertEquals(emptyList(), QuestionReader.read(open(File(given, "more.zip"))).problems)

    @Test fun `IMP-4 every kind of mistake is named with its item`() {
        fun one(s: String, vararg why: String) = assertEquals(why.toList(), json(s).problems, s)
        one("{\"id\":\"a\",\"type\":\"quiz\",$rest}", "item 1 (a): the type \"quiz\" does not exist"); one("{\"type\":\"order\",\"steps\":[\"1\",\"2\",\"3\"],$rest}", "item 1: \"id\" is missing"); one("5", "item 1: it is not an object"); one("$card,$card", "item 2 (c): the ID is used twice")
        one("{\"id\":\"a\",\"type\":\"single\",\"options\":[\"x\",\"y\"],\"correct\":[0,1],$rest}", "item 1 (a): \"correct\" has 2 options, but \"single\" needs exactly one"); one("{\"id\":\"a\",\"type\":\"single\",\"options\":[\"x\",\"x\"],\"correct\":[0],$rest}", "item 1 (a): \"options\" has the same text twice: x")
        one("{\"id\":\"a\",\"type\":\"multiple\",\"options\":[\"x\",\"y\"],\"correct\":[],$rest}", "item 1 (a): \"options\" has 2, but must have 3 to 6", "item 1 (a): \"correct\" is empty"); one("{\"id\":\"a\",\"type\":\"match\",\"pairs\":[[\"a\",\"b\"],[\"c\"]],$rest}", "item 1 (a): \"pairs\" must be a list of [term, meaning]")
        one("{\"id\":\"a\",\"type\":\"typed\",$rest}", "item 1 (a): \"number\" or \"accept\" is missing"); one("{\"id\":\"a\",\"type\":\"typed\",\"number\":{\"value\":\"5\"},$rest}", "item 1 (a): \"value\" is not a number")
        one("{\"id\":\"a\",\"type\":\"open\",\"answer\":\"A\",\"points\":[{\"text\":\"p\",\"score\":0}],$rest}", "item 1 (a): \"score\" must be more than 0"); one("{\"id\":\"a\",\"type\":\"card\",\"topic\":\"T\",\"front\":\" \",\"sources\":[{\"file\":\"slides-1\",\"page\":0}]}", "item 1 (a): \"front\" is empty", "item 1 (a): \"back\" is missing", "item 1 (a): \"page\" must be a whole number from 1")
        assertEquals(listOf("\"items\" is missing"), QuestionReader.read(QuestionZip("{\"format\":1}", emptyMap())).problems); assertEquals("\"format\" is 2, but must be 1", QuestionReader.read(QuestionZip("{\"format\":2,\"items\":[$card]}", emptyMap())).problems.single())
        assertTrue(QuestionReader.read(QuestionZip("{\"items\":[", emptyMap())).problems.single().startsWith("questions.json is not valid JSON"))
        // Things whose meaning is clear are not mistakes.
        assertEquals(listOf(1), json("{\"id\":\"a\",\"type\":\"single\",\"options\":[\"x\",\"y\"],\"correct\":1,\"later\":5,$rest}").items.single().content.correct); assertTrue(json("{\"id\":\"a\",\"type\":\"card\",\"topic\":\"T\",\"front\":\"F\",\"back\":\"B\",\"sources\":[],\"onlyInNotes\":true}").items.single().onlyInNotes)
    }

    @Test fun `FILE-1 a folder around everything and a file without pictures are fine`() {
        val text = "{\"format\":1,\"items\":[${card.replace("\"B\"", "\"B ![x](./img/a.png)\"")}]}".encodeToByteArray()
        val z = open(zip("quiz/questions.json" to text, "quiz/img/a.png" to png, "__MACOSX/quiz/img/._a.png" to png)); assertEquals(setOf("img/a.png"), z.pictures.keys); val f = QuestionReader.read(z); assertEquals(emptyList(), f.problems); assertEquals("B ![x](img/a.png)", f.items.single().content.explanation)
        val plain = File(home, "q.json").apply { writeText("{\"format\":1,\"items\":[$card]}") }; assertEquals(1, QuestionReader.read(open(plain)).items.size)
        assertEquals("picture", Pictures.rename("`![a](b.png)` ![c](d.png)") { assertEquals("d.png", it); "e" }.let { if (it == "`![a](b.png)` ![c](e)") "picture" else it }, "Code is left alone")
    }

    @Test fun `IMP-8 a zip can neither write outside its folder nor fill the disk`() {
        val text = "{\"format\":1,\"items\":[$card]}".encodeToByteArray(); val before = home.walk().filter { it.isFile }.count()
        val z = open(zip("questions.json" to text, "../evil.png" to png, "img/../../evil.png" to png, "/evil.png" to png, "C:/evil.png" to png, "img/ok.png" to png)); assertEquals(setOf("img/ok.png"), z.pictures.keys); assertEquals(before + 2, home.walk().filter { it.isFile }.count()); assertTrue(home.parentFile.listFiles()!!.none { it.name == "evil.png" })
        assertFailsWith<ExpectedProblem> { runBlocking { ZipReader(File(home, "small"), Dispatchers.IO, mostBytes = 100_000).open(zip("questions.json" to text, "img/bomb.png" to ByteArray(5_000_000)).path) } }; assertEquals(0, File(home, "small").walk().filter { it.isFile }.count())
        assertFailsWith<ExpectedProblem> { runBlocking { ZipReader(File(home, "many"), Dispatchers.IO, mostFiles = 3).open(zip("questions.json" to text, "a" to png, "b" to png, "c" to png).path) } }; assertFailsWith<ExpectedProblem> { open(zip("img/a.png" to png)) }
        assertFailsWith<ExpectedProblem> { open(File(home, "bad.zip").apply { writeBytes("PK\u0003\u0004 nothing".encodeToByteArray()) }) }
        // A name says nothing about the content.
        val svg = open(zip("questions.json" to "{\"format\":1,\"items\":[${card.replace("\"B\"", "\"![x](img/a.png)\"")}]}".encodeToByteArray(), "img/a.png" to "<svg/>".encodeToByteArray())); assertEquals(listOf("item 1 (c): picture \"img/a.png\" is not a PNG or JPG"), QuestionReader.read(svg).problems)
    }

    private fun pdf(id: String, type: NodeType, pages: Int) = NodeState(id, Latest(Change.NodeCreate(type, "l", id, file = FileRef(id, 1, "pdf", pages)), Stamp(1, OpId("d", 1))))

    @Test fun `FILE-6 a page in a split or combined file leads to the page of the original`() {
        val a = pdf("a", NodeType.Pdf, 160); val b = pdf("b", NodeType.Pdf, 30); val n = pdf("n", NodeType.AiNote, 6)
        val keys = setOf(SourceKey("slides-1", listOf(KeyPart("a", 0, 100))), SourceKey("slides-1b", listOf(KeyPart("a", 100, 60))), SourceKey("slides-2", listOf(KeyPart("b", 0, 30), KeyPart("a", 0, 50, at = 30)))); val m = SourceMap(keys, listOf(a, b), listOf(n))
        fun page(key: String, p: Int) = (m.find(NamedSource(key, p, true)) as SourceMap.Found.Page).let { it.file to it.page }
        assertEquals("a" to 33, page("slides-1", 34)); assertEquals("a" to 100, page("slides-1b", 1)); assertEquals("b" to 29, page("slides-2", 30)); assertEquals("a" to 0, page("slides-2", 31)); assertEquals("n" to 4, page("ai-note-1", 5), "The only AI note")
        assertEquals("\"slides-1b\" has only 60 pages, not 61", (m.find(NamedSource("slides-1b", 61, true)) as SourceMap.Found.Missing).why); assertEquals("\"ai-note-1\" has only 6 pages, not 7", (m.find(NamedSource("ai-note-1", 7, true)) as SourceMap.Found.Missing).why)
        // Two PDFs and an unknown key: the user has to say it. The same when both devices gave a key to different files.
        assertTrue(m.isUnclear("slides-9")); assertEquals(SourceMap.Found.Unclear, m.find(NamedSource("slides-9", 1, true))); assertEquals(2, m.candidates("slides-9").size); assertFalse(m.isUnclear("ai-note-1"))
        val two = SourceMap(keys + SourceKey("slides-1", listOf(KeyPart("b", 0, 30))), listOf(a, b), listOf(n)); assertTrue(two.isUnclear("slides-1")); val said = SourceMap(keys + SourceKey("slides-1", listOf(KeyPart("b", 0, 30))), listOf(a, b), listOf(n), mapOf("slides-1" to "b")); assertFalse(said.isUnclear("slides-1")); assertEquals("b", (said.find(NamedSource("slides-1", 3, true)) as SourceMap.Found.Page).file)
    }
}
