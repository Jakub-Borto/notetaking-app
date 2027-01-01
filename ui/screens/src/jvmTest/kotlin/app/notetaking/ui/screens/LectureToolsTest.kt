package app.notetaking.ui.screens

import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.domain.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.*

class FakeAudio(private val folder: File) : Audio {
    class P(val length: Long = 2_700_000) : AudioPlayer { override val state = MutableStateFlow(PlayState(false, 0, length)); var closed = false; private fun set(playing: Boolean = state.value.playing, at: Long = state.value.positionMs, speed: Float = state.value.speed) { state.value = PlayState(playing, at, length, speed) }
        override fun play() = set(true); override fun pause() = set(false); override fun seek(ms: Long) = set(at = ms); override fun speed(factor: Float) = set(speed = factor); override fun close() { closed = true } }
    var player: P? = null; var found = emptyList<Recorded>(); val asked = ArrayList<Int>(); var length = 2_700_000L; var wavesFail = false; /** The tablet needs longer than the laptop. */ var slowMs = 0L; var failTimes = 0; val done = ArrayList<Int>(); val forgotten = ArrayList<String>()
    override suspend fun duration(path: String, extension: String) = if (extension == "ogg") throw app.notetaking.application.errors.ExpectedProblem("Windows can’t play this") else 3_120_000L
    override suspend fun player(path: String, extension: String) = P(length).also { player = it }
    /** Three minutes of silence, then louder and louder. */
    override suspend fun waves(path: String, extension: String, from: Int, to: Int): Waves {
        asked += from; if (slowMs > 0) kotlinx.coroutines.delay(slowMs); if (wavesFail || failTimes-- > 0) throw app.notetaking.application.errors.ExpectedProblem("The sound waves of this recording can’t be shown.")
        done += from
        return Waves(ByteArray((to - from) * 50) { k -> val i = from * 50 + k; if (i < 9000) 0 else ((60 + 180L * i / 135_000 - i / 1000 % 3 * 25) * (.35 + .65 * kotlin.math.abs(kotlin.math.sin(i / 11.0) * kotlin.math.sin(i / 47.0)))).toInt().toByte() })
    }
    override val left = object : LeftRecordings { override suspend fun unfinished() = found; override suspend fun forget(r: Recorded) { forgotten += r.key } }
}

class LectureToolsTest {
    private val folder = java.nio.file.Files.createTempDirectory("audio").toFile(); private val audio = FakeAudio(folder)
    @AfterTest fun clean() { folder.deleteRecursively() }
    private fun TestApp.lecture() { samples(); test.runOnIdle { model.go(app.notetaking.application.Place.Inside(named("Lecture 3: Eigenvalues").id)) }; test.waitForIdle() }

    @Test fun `REC-2 a recording that an older version could not finish still comes into its lecture`() = appTest(tablet = true, audio = audio) {
        samples(); File(folder, "old").writeText("half"); audio.found = listOf(Recorded("old", "Recording 1", named("Lecture 2: Matrices").id, File(folder, "old").path, "m4a", 5000)); model.run("x", "y") { rescueRecordings(model) }; toast("was interrupted was saved"); until("saved") { library.children(named("Lecture 2: Matrices").id, NodeType.Recording).size == 1 }; assertEquals(listOf("old"), audio.forgotten)
    }

    private fun TestApp.recording() { lecture(); assertEquals(0, test.onAllNodesWithText("Record").fetchSemanticsNodes().size, "The app does not record"); platform.picks = listOf(PickedFile("Lecture recording.mp3", File(folder, "a").apply { writeText("abc") }.path)); press("Import"); toast("Recording imported"); press("Lecture recording") }

    @Test fun `REC-3 importing and playing with seeking and speed`() = appTest(audio = audio) {
        recording(); sees("00:00"); sees("45:00"); val p = audio.player!!; press("Play"); until("plays") { p.state.value.playing }; press("Pause"); until("pauses") { !p.state.value.playing }
        press("Forward 10 seconds"); sees("00:10"); press("Forward 10 seconds"); sees("00:20"); press("Back 10 seconds"); sees("00:10"); press("Back 10 seconds"); press("Back 10 seconds"); sees("00:00"); assertEquals(0, p.state.value.positionMs)
        for ((name, speed) in listOf("0.5×" to .5f, "1.75×" to 1.75f, "2×" to 2f, "1×" to 1f)) { press(name); assertEquals(speed, p.state.value.speed) }
        // The keyboard, like in a video.
        test.onNodeWithTag("timeline").requestFocus(); fun key(k: androidx.compose.ui.input.key.Key) { test.onNodeWithTag("window").performKeyInput { pressKey(k) }; test.waitForIdle() }
        key(androidx.compose.ui.input.key.Key.Spacebar); until("space plays") { p.state.value.playing }; key(androidx.compose.ui.input.key.Key.DirectionRight); until("right") { p.state.value.positionMs == 10_000L }; key(androidx.compose.ui.input.key.Key.DirectionLeft); until("left") { p.state.value.positionMs == 0L }
        press("Close"); until("closed") { p.closed }; platform.picks = listOf(PickedFile("x.ogg", File(folder, "a").path)); press("Import"); toast("Windows can’t play this")
    }

    @Test fun `REC-7 the timeline is a line that can be pressed and dragged`() = appTest(audio = audio) {
        recording(); sees("45:00"); val p = audio.player!!; val b = test.onNodeWithTag("timeline").fetchSemanticsNode().boundsInRoot; assertTrue(b.width > 700)
        // Pressing goes there. Dragging shows the time and goes there on letting go.
        test.onNodeWithTag("timeline").performMouseInput { click(androidx.compose.ui.geometry.Offset(b.width / 2, 45f)) }; until("the middle") { kotlin.math.abs(p.state.value.positionMs - 1_350_000) < 3000 }
        test.onNodeWithTag("timeline").performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(b.width / 2, 45f)); press(); moveTo(androidx.compose.ui.geometry.Offset(b.width * .6f, 45f)); moveTo(androidx.compose.ui.geometry.Offset(b.width * .75f, 45f)) }; test.waitForIdle(); sees("33:45"); assertTrue(p.state.value.positionMs < 1_400_000, "Not before letting go"); picture("player")
        test.onNodeWithTag("timeline").performMouseInput { release() }; until("three quarters") { kotlin.math.abs(p.state.value.positionMs - 2_025_000) < 3000 }; test.onNodeWithTag("timeline").performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(b.width + 60, -100f)) }
        // Far outside of it only the ends are reached.
        test.onNodeWithTag("timeline").performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(50f, 45f)); press(); moveTo(androidx.compose.ui.geometry.Offset(-300f, 45f)); release() }; until("the beginning") { p.state.value.positionMs == 0L }
    }

    @Test fun `REC-6 the sound waves of 30 seconds, dragged like a tape and pressed`() = appTest(audio = audio) {
        recording(); sees("45:00"); val p = audio.player!!; until("what is seen, and a little more") { audio.asked == listOf(0, 10, 20, 30, 40) }; 
        fun at() = p.state.value.positionMs
        fun offset(x: Float) = androidx.compose.ui.geometry.Offset(x, 90f)
        val w = test.onNodeWithTag("part").fetchSemanticsNode().boundsInRoot.width; assertTrue(w > 1000, "$w wide")
        fun mouse(vararg x: Float, up: Boolean = true) { test.onNodeWithTag("part").performMouseInput { moveTo(offset(x[0])); press(); for (v in x.drop(1)) moveTo(offset(v)); if (up) release() }; test.waitForIdle() }
        // At the beginning the first 30 seconds are there, so the middle is second 15.
        mouse(w / 2); until("15 s") { kotlin.math.abs(at() - 15_000) < 100 }; test.runOnIdle { p.seek(1_200_000) }; until("there") { at() == 1_200_000L }; sees("20:00")
        // From now on the place is in the middle: a quarter to the right is 7.5 seconds later.
        mouse(w * .75f); until("later") { kotlin.math.abs(at() - 1_207_500) < 100 }; val before = at(); mouse(w / 2, w / 2 + 40, w / 2 + w / 3, up = false); assertEquals(before, at(), "Not before letting go"); sees("19:57"); picture("player-part"); test.onNodeWithTag("part").performMouseInput { release() }; until("10 seconds back") { kotlin.math.abs(at() - (before - 10_000)) < 150 }
        // It moves on while playing, and at the ends it stops.
        press("Play"); until("plays") { p.state.value.playing }; press("Pause"); test.runOnIdle { p.seek(2_699_000) }; until("near the end") { at() == 2_699_000L }; sees("44:59"); mouse(w * .9f, w * .5f, w * .1f); until("the end") { at() == 2_700_000L }; mouse(w * .1f, w * .5f, w * .9f, w * 3f); until("much earlier") { at() < 2_640_000L }
        // Only what was on the screen or next to it was read, and nothing twice.
        assertTrue(audio.asked.size < 40 && audio.asked.distinct().size == audio.asked.size, "${audio.asked}"); assertTrue(1200 in audio.asked && 600 !in audio.asked); press("Close"); press("Lecture recording"); sees("45:00"); test.waitForIdle(); assertEquals(1, audio.asked.count { it == 0 }, "Not read again")
    }

    @Test fun `REC-6 on a slow device the sound waves also appear when the place is changed again and again while it plays`() = appTest(tablet = true, audio = audio) {
        audio.slowMs = 1500; recording(); sees("45:00"); toast("Reading the sound…"); val p = audio.player!!; press("Play"); until("plays") { p.state.value.playing }; val sound = model.waves.values.single()
        /** The recording goes on in real time, reported ten times per second. */
        fun plays(seconds: Int) = repeat(seconds * 10) { test.runOnIdle { p.seek(p.state.value.positionMs + 100) }; test.mainClock.advanceTimeBy(100) }
        fun seen(ms: Long) = (-14..14).count { sound.height(((ms / 1000 + it) * 50).toInt(), .5f) > 0f }
        for (minute in listOf(20, 31, 12, 40)) {
            test.runOnIdle { p.seek(minute * 60_000L) }; plays(3); assertTrue(seen(p.state.value.positionMs) >= 8, "Minute $minute: after three seconds the place itself is there, ${seen(p.state.value.positionMs)} of 29, asked ${audio.asked}, done ${audio.done}")
            if (minute == 20) picture("player-reading"); plays(5); assertEquals(29, seen(p.state.value.positionMs), "Minute $minute: after eight seconds everything, asked ${audio.asked}")
        }
        // Jumping several times quickly: only the last place counts, and what is not needed any more is given up.
        val before = audio.asked.size; for (minute in listOf(5, 8, 11, 14, 17, 26)) { test.runOnIdle { p.seek(minute * 60_000L) }; test.mainClock.advanceTimeBy(300) }; plays(8); assertEquals(29, seen(p.state.value.positionMs)); assertTrue(audio.asked.size - before < 14, "${audio.asked.drop(before)}")
    }

    @Test fun `REC-6 one part that could not be read once does not end the sound waves`() = appTest(tablet = true, audio = audio) {
        recording(); sees("45:00"); val sound = model.waves.values.single(); until("the beginning") { audio.done.isNotEmpty() }; audio.failTimes = 1; test.runOnIdle { audio.player!!.seek(1_200_000) }; until("tried again") { sound.height(60_100, .5f) > 0f }; seesNot("The sound waves of this recording can’t be shown.")
    }

    @Test fun `REC-6 a recording shorter than 30 seconds`() = appTest(audio = audio) { audio.length = 12_000; recording(); sees("00:12"); assertEquals(1, test.onAllNodesWithTagCount("part")); assertEquals(1, test.onAllNodesWithTagCount("timeline")); val w = test.onNodeWithTag("part").fetchSemanticsNode().boundsInRoot.width; test.onNodeWithTag("part").performMouseInput { click(androidx.compose.ui.geometry.Offset(w / 4, 90f)) }; until("a quarter") { kotlin.math.abs(audio.player!!.state.value.positionMs - 3000) < 60 }; picture("player-short") }

    @Test fun `REC-6 a recording whose sound cannot be read still plays`() = appTest(tablet = true, audio = audio) { audio.wavesFail = true; recording(); sees("The sound waves of this recording can’t be shown."); press("Play"); until("plays") { audio.player!!.state.value.playing }; press("Forward 10 seconds"); sees("00:10"); picture("player-tablet") }

    @Test fun `ORG-2 a lecture takes several notes, slides, recordings and AI notes, one by one and several at once`() { for (tablet in listOf(false, true)) appTest(tablet = tablet, audio = audio) {
        val id = runBlocking { services.organizer.lecture("Full", null) }; fun open() { test.runOnIdle { model.go(app.notetaking.application.Place.Inside(id)) }; test.waitForIdle() }; open(); fun count(t: NodeType) = library.children(id, t).size
        fun pdf(name: String) = PickedFile("$name.pdf", File(folder, "$tablet-$name.pdf").also { f -> org.apache.pdfbox.pdmodel.PDDocument().use { d -> d.addPage(org.apache.pdfbox.pdmodel.PDPage()); d.documentInformation.title = name; d.save(f) } }.path)
        fun sound(name: String) = PickedFile("$name.m4a", File(folder, "$tablet-$name.m4a").apply { writeText(name) }.path)
        for (n in 1..3) { press("Note"); type("Name", "Note $n"); press("Create note"); until("note $n") { count(NodeType.Note) == n && model.nav.place is app.notetaking.application.Place.Note }; settled(); open() }
        for (n in 1..2) { platform.picks = listOf(pdf("Slides $n")); press("PDF", 0); press("Choose a PDF"); until("slides $n") { count(NodeType.Pdf) == n } }
        platform.picks = listOf(pdf("Slides 3"), pdf("Slides 4")); press("PDF", 0); press("Choose a PDF"); until("two more at once") { count(NodeType.Pdf) == 4 }
        for (n in 1..2) { platform.picks = listOf(sound("Part $n")); press("Import"); until("recording $n") { count(NodeType.Recording) == n } }
        platform.picks = listOf(sound("Part 3"), sound("Part 4")); press("Import"); until("two more at once") { count(NodeType.Recording) == 4 }
        for (n in 1..2) { platform.picks = listOf(pdf("Summary $n")); press("PDF", 1); until("AI notes $n") { count(NodeType.AiNote) == n } }
        platform.picks = listOf(pdf("Summary 3"), pdf("Summary 4")); press("PDF", 1); until("two more at once") { count(NodeType.AiNote) == 4 }
        for (x in listOf("Note 3", "Slides 4", "Part 4", "Summary 4")) sees(x); sees("1 slide"); picture("lecture-full-$tablet")
    } }

    @Test fun `ORG-2 NAV-12 a lecture says once how several files are chosen`() = appTest(tablet = true, tips = true) {
        val id = runBlocking { services.organizer.lecture("Full", null) }; test.runOnIdle { model.go(app.notetaking.application.Place.Inside(id)) }; sees("To choose several files at once", true); picture("lecture-tip"); press("Got it"); until("gone") { model.tip == null }
        press("PDF", 0); sees("You can choose several PDFs at once: hold the first one.", true); press("Cancel"); test.runOnIdle { model.go(app.notetaking.application.Place.Home) }; test.waitForIdle(); test.runOnIdle { model.go(app.notetaking.application.Place.Inside(id)) }; test.waitForIdle(); assertEquals(null, model.tip, "Only once")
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
        for (s in listOf("\\frac", "{", "}", "x^", "_", "\\left(", "\\begin{matrix}", "\\sqrt[", "\\unknown{a}", "^^^", "\\\\", "{".repeat(500))) Formulas.of(s, true)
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
        press("Get files for AI"); sees("Prompt from: Algebra"); picture("ai-files"); test.onNodeWithContentDescription("AI notes").assertIsOff(); press("AI notes"); press("Copy prompt and get files"); sees("Prompt copied, files ready"); assertEquals(named("Algebra").prompt, platform.clipboard); sees("Far away", true); picture("ai-ready")
        // One zip in Downloads, and nothing of it is left in the app's own folder.
        sees("“Lecture 3- Eigenvalues.zip” is in your Downloads folder, with 5 files in it."); sees("Add the zip"); assertTrue(platform.handedOver.isEmpty()); val zip = File(folder, "got.zip").apply { writeBytes(platform.downloads.values.single()) }
        ZipFile(zip).use { z -> assertEquals(setOf("Worked examples.pdf", "Eigenvalues.pdf", "Slides 3.pdf", "Summary.md", "Explained.pdf"), z.entries().toList().map { it.name }.toSet()); val bytes = { n: String -> z.getInputStream(z.getEntry(n)).readBytes() }; assertEquals("# Text", bytes("Summary.md").decodeToString()); assertContentEquals(pdf.readBytes(), bytes("Slides 3.pdf")) }
        assertFalse(File(this.folder, "ai").exists()); press("Done")
        // Without any prompt: write one, and choose for what it counts.
        runBlocking { services.organizer.prompt(named("Math").id, ""); services.organizer.prompt(named("Algebra").id, "") }; press("Get files for AI"); sees("No prompt found"); press("Write one"); sees("Only this lecture"); press("Math"); type("Notes", "Explain it"); press("Save prompts"); sees("Prompt from: Math"); assertEquals("Explain it", named("Math").prompt); press("Cancel")
    }

    @Test fun `AI-2 AI-3 the tablet still shares the files themselves, or one zip`() = appTest(audio = audio, tablet = true) {
        lecture(); press("Get files for AI"); press("Copy prompt and get files"); sees("Prompt copied, files ready"); until("shared") { platform.handedOver.map { it.name }.toSet() == setOf("Worked examples.pdf", "Eigenvalues.pdf") }; assertTrue(platform.downloads.isEmpty())
        press("Share as one zip"); until("zip") { platform.handedOver.last().name.endsWith(".zip") }
    }

    private fun TestApp.file(name: String, text: String) { platform.picks = listOf(PickedFile(name, File(folder, "picked-$name").apply { writeText(text) }.path)) }
    private fun TestApp.lastZip(): Map<String, ByteArray> = java.util.zip.ZipInputStream(platform.downloads.values.last().inputStream()).use { z -> generateSequence { z.nextEntry }.associate { it.name to z.readBytes() } }

    @Test fun `AI-8 ORG-3 each of the three prompts has a text and an MD file, which comes along in the zip`() = appTest(audio = audio) {
        lecture(); val id = named("Lecture 3: Eigenvalues").id; val long = "# How to do it\r\n\r\n" + "Explain every slide. Größe ∑\r\n".repeat(2000); press("Add own prompt"); sees("Empty: the one from “Algebra” is used.")
        // What is not an MD file is refused with words and changes nothing.
        file("x.pdf", "a"); pressTag("prompt-file-Notes"); toast("“x.pdf” is not an MD or TXT file."); file("big.md", "a".repeat(500_001)); pressTag("prompt-file-Notes"); toast("“big.md” is too large"); file("e.md", " \n"); pressTag("prompt-file-Notes"); toast("“e.md” is empty.")
        platform.picks = listOf(PickedFile("bytes.md", File(folder, "bytes").apply { writeBytes(byteArrayOf(-1, -2, 65, 0)) }.path)); pressTag("prompt-file-Notes"); toast("“bytes.md” could not be read as text")
        file("How.md", long); pressTag("prompt-file-Notes"); sees("How.md"); type("Notes", "Short words"); file("Quiz rules.md", "quiz"); pressTag("prompt-file-Quiz"); sees("Quiz rules.md"); file("More.txt", "more"); pressTag("prompt-file-More"); sees("More.txt"); picture("prompt-files"); press("Save prompts"); toast("Prompts saved")
        val n = library[id]!!; assertEquals("Short words", n.prompt); assertEquals(PromptFile(PromptOf.NOTES, "How.md", long), n.promptFile(PromptOf.NOTES)); assertNull(n.quizPrompt); assertEquals("quiz", n.promptFile(PromptOf.QUIZ)!!.text); assertEquals("more", n.promptFile(PromptOf.MORE)!!.text); sees("Short words · With the file “How.md”"); sees("Quiz and flashcards: own. More questions: own")
        press("Get files for AI"); sees("How.md comes along"); picture("ai-files-prompt-file"); press("Copy prompt and get files"); sees("Prompt copied, files ready"); assertEquals("Short words\n\nI added a zip file. Open “How.md” in it and do exactly what it says. The other files in the zip are the material for it.", platform.clipboard); assertContentEquals(File(folder, "picked-How.md").readBytes(), lastZip().getValue("How.md")); assertTrue("Eigenvalues.pdf" in lastZip()); press("Done")
        // For questions the app still adds its own rules.
        press("Get files for AI"); press("Quiz and flashcards"); sees("Quiz rules.md comes along"); press("Copy prompt and get files"); sees("Prompt copied, files ready"); assertTrue(platform.clipboard.startsWith("I added a zip file. Open “Quiz rules.md” in it")); assertTrue("questions.json" in platform.clipboard); assertEquals("quiz", lastZip().getValue("Quiz rules.md").decodeToString()); assertFalse("How.md" in lastZip()); press("Done")
        press("Get files for AI"); press("More questions"); sees("More.txt comes along"); press("Cancel")
        // Replaced and removed. A file alone is a prompt too.
        press("Edit prompt"); file("New.md", "new"); pressTag("prompt-file-Notes"); sees("New.md"); type("Notes", ""); press("Remove the file for “More questions”"); press("Save prompts"); until("saved") { library[id]!!.let { it.promptFile(PromptOf.NOTES)?.name == "New.md" && it.prompt == null && it.promptFile(PromptOf.MORE) == null } }; sees("With the file “New.md”")
        press("Edit prompt"); press("Remove the file for “Notes”"); press("Cancel"); assertEquals("New.md", library[id]!!.promptFile(PromptOf.NOTES)!!.name); press("Edit prompt"); press("Remove the file for “Notes”"); sees("Empty: the one from “Algebra” is used."); press("Save prompts"); sees("Prompt from: Algebra")
    }

    @Test fun `AI-8 on the tablet the MD file is shared with the others, and a note with the same name moves aside`() = appTest(audio = audio, tablet = true) {
        lecture(); val id = named("Lecture 3: Eigenvalues").id; runBlocking { services.organizer.aiNote("How", id, "note"); services.organizer.prompts(id, listOf(PromptFile(PromptOf.NOTES, "How.md", "do it"))) }; press("Get files for AI"); press("AI notes"); press("Copy prompt and get files"); sees("Prompt copied, files ready")
        until("shared") { platform.handedOver.any { it.name == "How.md" } }; assertEquals("do it", File(platform.handedOver.first { it.name == "How.md" }.path).readText()); assertEquals("note", File(platform.handedOver.first { it.name == "How 2.md" }.path).readText()); assertTrue(platform.clipboard.startsWith("Open “How.md” in the files that I added"))
    }

    @Test fun `AI-2 PDF-7 endless pages are only split when the user wants it`() = appTest(audio = audio) {
        lecture(); val l = named("Lecture 3: Eigenvalues").id; val note = runBlocking { services.organizer.note("Long", l, PageType.Endless) }; runBlocking { val p = store.pages(note).single(); store.commit(listOf(pageDraft(p, Change.PageRect(app.notetaking.domain.geometry.IntRect(0, 0, 21000, 90000), store.seen)))) }
        fun pages(): Int { val z = File(folder, "l.zip").apply { writeBytes(platform.downloads.values.last()) }; return ZipFile(z).use { x -> org.apache.pdfbox.Loader.loadPDF(x.getInputStream(x.getEntry("Long.pdf")).readBytes()).use { it.numberOfPages } } }
        press("Get files for AI"); sees("Split endless pages into A4 pages"); test.onNodeWithContentDescription("Split endless pages into A4 pages").assertIsOff(); press("Copy prompt and get files"); sees("Prompt copied, files ready"); assertEquals(1, pages()); press("Done")
        press("Get files for AI"); press("Split endless pages into A4 pages"); press("Copy prompt and get files"); sees("Prompt copied, files ready"); assertEquals(4, pages()); press("Done")
        // Without such a page there is nothing to ask. And in "Export PDF" it is off too.
        runBlocking { services.organizer.delete(note) }; press("Get files for AI"); sees("Which prompt?"); test.waitForIdle(); assertEquals(0, test.onAllNodesWithText("Split endless pages into A4 pages").fetchSemanticsNodes().size)
    }
}

private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTagCount(tag: String) = onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
