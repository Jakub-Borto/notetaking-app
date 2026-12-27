package app.notetaking.ui.screens

import app.notetaking.application.*
import app.notetaking.domain.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.*

class FakeAudio(private val folder: File) : Audio {
    class P : AudioPlayer { override val state = MutableStateFlow(PlayState(false, 0, 2_700_000)); var closed = false; private fun set(playing: Boolean = state.value.playing, at: Long = state.value.positionMs, speed: Float = state.value.speed) { state.value = PlayState(playing, at, 2_700_000, speed) }
        override fun play() = set(true); override fun pause() = set(false); override fun seek(ms: Long) = set(at = ms); override fun speed(factor: Float) = set(speed = factor); override fun close() { closed = true } }
    var player: P? = null; var allowed = true; var left = emptyList<Recorded>(); val forgotten = ArrayList<String>()
    override suspend fun duration(path: String, extension: String) = if (extension == "ogg") throw app.notetaking.application.errors.ExpectedProblem("Windows can’t play this") else 3_120_000L
    override suspend fun player(path: String, extension: String) = P().also { player = it }
    override val recorder = object : Recorder {
        override val state = MutableStateFlow<RecordingState?>(null)
        override suspend fun start(lecture: Id, name: String): Boolean { if (allowed) state.value = RecordingState(lecture, name, System.currentTimeMillis() - 12_000); return allowed }
        override suspend fun stop(): Recorded { val s = state.value!!; state.value = null; return Recorded("k", s.name, s.lecture, File(folder, "rec").apply { writeText("sound") }.path, "m4a", 60_000) }
        override suspend fun unfinished() = left; override suspend fun forget(r: Recorded) { forgotten += r.key }
    }
}

class LectureToolsTest {
    private val folder = java.nio.file.Files.createTempDirectory("audio").toFile(); private val audio = FakeAudio(folder)
    @AfterTest fun clean() { folder.deleteRecursively() }
    private fun TestApp.lecture() { samples(); test.runOnIdle { model.go(app.notetaking.application.Place.Inside(named("Lecture 3: Eigenvalues").id)) }; test.waitForIdle() }

    @Test fun `REC-1 recording continues while writing, with a sign on every screen`() = appTest(tablet = true, audio = audio) {
        lecture(); audio.allowed = false; press("Record"); toast("may not use the microphone"); audio.allowed = true; press("Record"); sees("Recording…"); sees("00:1", true); picture("recording"); press("Keep writing")
        press("row-Eigenvalues".removePrefix("row-")); settled(); draw(0, 3000 to 9000, 6000 to 9500); settled(); until("the sign") { test.onAllNodesWithTagCount("recording") == 1 }; press("Home"); assertEquals(1, test.onAllNodesWithTagCount("recording"))
        pressTag("recording"); press("Stop and save"); toast("Recording saved"); until("in the lecture") { library.children(named("Lecture 3: Eigenvalues").id, NodeType.Recording).size == 1 }; assertEquals(60_000, named("Recording 1").file!!.durationMs); assertEquals(listOf("k"), audio.forgotten); assertEquals(0, test.onAllNodesWithTagCount("recording"))
    }

    @Test fun `REC-2 a recording that was interrupted is saved at the next start`() = appTest(tablet = true, audio = audio) {
        samples(); File(folder, "old").writeText("half"); audio.left = listOf(Recorded("old", "Recording 1", named("Lecture 2: Matrices").id, File(folder, "old").path, "m4a", 5000)); model.run("x", "y") { rescueRecordings(model) }; toast("was interrupted was saved"); until("saved") { library.children(named("Lecture 2: Matrices").id, NodeType.Recording).size == 1 }; assertEquals(listOf("old"), audio.forgotten)
    }

    @Test fun `REC-3 importing and playing with seeking and speed`() = appTest(audio = audio) {
        lecture(); platform.picks = listOf(PickedFile("Lecture recording.mp3", File(folder, "a").apply { writeText("abc") }.path)); press("Import"); toast("Recording imported"); press("Lecture recording"); sees("00:00 / 45:00"); press("Play"); until("plays") { audio.player!!.state.value.playing }
        press("Forward 10 seconds"); sees("00:10 / 45:00"); press("1.5×"); assertEquals(1.5f, audio.player!!.state.value.speed); picture("play"); press("Close"); until("closed") { audio.player!!.closed }
        platform.picks = listOf(PickedFile("x.ogg", File(folder, "a").path)); press("Import"); toast("Windows can’t play this")
    }

    private val answer = """
        # Eigenvalues in **simple** words

        An eigenvector ${'$'}\vec{v} \neq 0${'$'} keeps its direction: \(A\vec{v} = \lambda\vec{v}\). It costs ${'$'}5, not ${'$'}10.

        ${'$'}${'$'}\det(A - \lambda I) = \begin{vmatrix} 2-\lambda & 1 \\ 1 & 2-\lambda \end{vmatrix} = 0${'$'}${'$'}

        1. Compute ${'$'}\frac{-b \pm \sqrt{b^2 - 4ac}}{2a}${'$'}
        2. Sum up
           - with `code_here`
           - and ${'$'}\sum_{i=1}^{n} x_i^2${'$'}

        | Matrix | Value ${'$'}\lambda${'$'} |
        | :--- | ---: |
        | ${'$'}A_1${'$'} | 3 |
        | second | **1** |

        ```python
        def f(x):
            return x ** 2  # ${'$'}not a formula${'$'}
        ```

        \[ \int_0^\infty e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}, \qquad f(x) = \begin{cases} x^2 & x \geq 0 \\ -x & \text{otherwise} \end{cases} \]

        > A quote

        - [x] done
        - [ ] open
    """.trimIndent()

    @Test fun `AI-6 Markdown, tables, code and formulas are understood`() {
        val b = Markdown.parse(answer); assertEquals(listOf("Heading", "Paragraph", "Formula", "Items", "Table", "Code", "Formula", "Quote", "Items"), b.map { it::class.simpleName })
        assertEquals(listOf("Eigenvalues in ", "simple", " words"), (b[0] as Block.Heading).text.map { it.text }); val p = (b[1] as Block.Paragraph).text; assertEquals(listOf("\\vec{v} \\neq 0", "A\\vec{v} = \\lambda\\vec{v}"), p.filter { it.formula }.map { it.text }); assertTrue(p.last().text.endsWith("It costs $5, not $10."), p.last().text)
        val list = b[3] as Block.Items; assertEquals(1, list.first); assertEquals(2, list.items.size); assertIs<Block.Items>(list.items[1].inside[1]); val t = b[4] as Block.Table; assertEquals(3, t.rows.size); assertEquals("3", t.rows[1][1].single().text); assertTrue(t.rows[1][0].single().formula); assertEquals(androidx.compose.ui.text.style.TextAlign.End, t.align[1])
        assertEquals("def f(x):\n    return x ** 2  # \$not a formula\$", (b[5] as Block.Code).text); assertEquals("python", (b[5] as Block.Code).language); assertEquals(listOf(true, false), (b[8] as Block.Items).items.map { it.done })
        // Strange input never fails and never disappears.
        for (s in listOf("", "$", "$$", "\\(", "**", "```", "|a|", "\\begin{x", "$\\frac{1$", "a\u0000b", "[x](", "\\[ \\unknown{x} \\]")) Markdown.parse(s)
        for (s in listOf("\\frac", "{", "}", "x^", "_", "\\left(", "\\begin{matrix}", "\\sqrt[", "\\unknown{a}", "^^^", "\\\\", "{".repeat(500))) TexParser.parse(s)
    }

    @Test fun `MERGE-5 AI-6 a version of an AI note that arrives while it is being edited is not replaced`() = appTest(audio = audio) {
        lecture(); runBlocking { services.organizer.aiNote("My title", named("Lecture 3: Eigenvalues").id, "My title\n\nOld") }; press("My title"); press("Edit"); type("Text", "Mine")
        val n = named("My title"); val c = Change.TextSet(RichText("Theirs"), n.text.versions.keys.toList())
        runBlocking { store.merge(listOf(Op(OpId("tablet", 1), System.currentTimeMillis() shl 16, "g", "", n.id, Change.kindOf(c), Change.encode(c)))) }
        press("Save"); until("both") { named("My title").text.sorted.map { it.value.text }.toSet() == setOf("Mine", "Theirs") }
    }

    @Test fun `AI-6 an AI note from before they were PDFs can still be read, edited, renamed and deleted`() = appTest(audio = audio) {
        lecture(); runBlocking { services.organizer.aiNote("Eigenvalues in simple words", named("Lecture 3: Eigenvalues").id, answer) }; press("Eigenvalues in simple words"); until("the text") { test.onAllNodesWithTagCount("ai-note") == 1 }; picture("ai-note")
        press("Copy text"); assertEquals(answer, platform.clipboard); press("Edit"); type("Text", "New text"); type("Title", "Summary"); press("Save"); sees("New text"); press("Close"); until("renamed") { library.children(named("Lecture 3: Eigenvalues").id, NodeType.AiNote).single().name == "Summary" }
        assertTrue(library.recentNotes.none { it.name == "Summary" }); press("Summary"); press("Edit"); type("Text", "Unsaved"); test.runOnIdle { model.dialog }; press("Cancel"); sees("New text"); press("Close"); runBlocking { services.organizer.delete(named("Summary").id) }; until("deleted") { model.binItems.any { it.node?.name == "Summary" } }
    }

    @Test fun `AI-1 AI-2 AI-3 AI-5 files for AI with a prompt, without one, and what is missing`() = appTest(audio = audio) {
        lecture(); val id = named("Lecture 3: Eigenvalues").id; val pdf = File(folder, "s.pdf"); runBlocking { model.writePdf(named("To do").id, pdf.path, true, true); model.importInto(id, PickedFile("Slides 3.pdf", pdf.path)); services.organizer.aiNote("Summary", id, "# Text"); services.organizer.file(NodeType.AiNote, "Explained", id, services.files.add(pdf.path, "pdf").copy(pages = 1)); services.organizer.file(NodeType.Recording, "Far away", id, FileRef("a".repeat(64), 5, "m4a", durationMs = 1000)) }
        press("Get files for AI"); sees("Prompt from: Algebra"); picture("ai-files"); press("Copy prompt and get files"); sees("Prompt copied, files ready"); assertEquals(named("Algebra").prompt, platform.clipboard); sees("Far away", true); picture("ai-ready")
        until("handed over") { platform.handedOver.isNotEmpty() }; assertEquals(setOf("Worked examples.pdf", "Eigenvalues.pdf", "Slides 3.pdf", "Summary.md", "Explained.pdf"), platform.handedOver.map { it.name }.toSet()); assertEquals("# Text", File(platform.handedOver.first { it.name == "Summary.md" }.path).readText()); assertContentEquals(pdf.readBytes(), File(platform.handedOver.first { it.name == "Slides 3.pdf" }.path).readBytes())
        val zip = File(platform.handedOver[0].path).parentFile.listFiles()!!.single { it.name.endsWith(".zip") }; ZipFile(zip).use { z -> assertEquals(5, z.size()) }; press("Done")
        // Without any prompt: write one, and choose for what it counts.
        runBlocking { services.organizer.prompt(named("Math").id, ""); services.organizer.prompt(named("Algebra").id, "") }; press("Get files for AI"); sees("No prompt found"); press("Write one"); sees("Only this lecture"); press("Math"); type("Prompt", "Explain it"); press("Save prompt"); sees("Prompt from: Math"); assertEquals("Explain it", named("Math").prompt); press("Cancel")
    }
}

private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTagCount(tag: String) = onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
