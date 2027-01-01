package app.notetaking.ui.screens

import app.notetaking.application.*
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.*

class WelcomeTest {
    @Test fun `HELP-2 the first start offers OneDrive or working offline, once`() { val sync = FakeSync(); appTest(sync = sync, tips = true) {
        sees("Welcome"); picture("welcome"); press("Use it offline"); seesNot("Welcome"); until("remembered") { services.prefs.settings.value.firstStartDone }; test.runOnIdle { welcomeDialog(model) }; press("Connect OneDrive"); sees("Keys and IDs")
    } }

    @Test fun `HELP-1 a tip comes the first time, does not cover the page, and does not come back`() = appTest(tablet = true, tips = true) {
        samples(); test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("To do").id)) }; settled(); sees("one finger scrolls", true); picture("tip")
        val tip = test.onNode(androidx.compose.ui.test.hasTestTag("tip")).fetchSemanticsNode().boundsInRoot; val canvas = test.onNode(androidx.compose.ui.test.hasTestTag("canvas")).fetchSemanticsNode().boundsInRoot; assertFalse(tip.overlaps(canvas)); press("Got it"); seesNot(TIPS.getValue("write"))
        press("Lasso: select, move, resize or copy"); sees("Draw around things", true); press("Eraser: removes only what you touch"); sees("The eraser removes only", true); press("Lasso: select, move, resize or copy"); test.waitForIdle(); assertNull(model.tip); assertTrue(services.prefs.settings.value.tipsSeen.containsAll(listOf("write", "lasso", "eraser")))
    }

    @Test fun `SET-3 storage shows notes, slides, recordings and images`() = appTest {
        samples(); val f = File(folder, "r").apply { writeBytes(ByteArray(2_500_000)) }; runBlocking { services.organizer.file(NodeType.Recording, "R", named("Lecture 2: Matrices").id, services.files.add(f.path, "m4a")) }
        press("Settings"); press("Show", 0); sees("Notes with their history"); sees("2.5 MB"); picture("storage"); press("Close"); assertEquals("1.2 GB", sizeText(1_234_567_890)); assertEquals("1 KB", sizeText(10))
    }

    @Test fun `SAVE-1 parts of the screen never read from notes that are being closed`() = appTest {
        samples(); var before = false; var running = false; var ended = false; var after = false
        test.runOnIdle { model.launchHere { model.read { store.pages(named("To do").id) }; before = true } }; until("reads as usual") { before }
        val slow = kotlinx.coroutines.CompletableDeferred<Unit>(); val screen = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        screen.launch { try { model.read { running = true; slow.await() } } finally { ended = true } }; until("a slow one runs") { running }
        var finished = false; test.runOnIdle { model.launchHere { model.finish(); finished = true } }; until("closing ends it") { finished && ended }
        screen.launch { model.read { after = true } }; Thread.sleep(200); test.waitForIdle(); assertFalse(after, "Nothing begins to read any more"); screen.cancel()
    }

    @Test fun `SAVE-6 export everything keeps the folders and every kind of content`() = appTest {
        samples(); val lecture = named("Lecture 3: Eigenvalues").id; val note = named("Eigenvalues").id; val page = runBlocking { store.pages(note)[0].id }; val pic = File(folder, "p.png").apply { let { f -> javax.imageio.ImageIO.write(java.awt.image.BufferedImage(40, 40, 1), "png", f) } }
        runBlocking {
            val ref = services.files.add(pic.path, "png"); store.commit(listOf(Draft(note, page, "img", Change.ObjectAdd(9, Content(image = Image(ref, IntRect(100, 200, 1100, 1200))))), Draft(note, page, "txt", Change.ObjectAdd(10, app.notetaking.testkit.textBox(500, 9000, "Typed “words”")))))
            val broken = services.files.add(File(folder, "broken").apply { writeText("not a picture") }.path, "png"); val other = named("Worked examples").id; store.commit(listOf(Draft(other, store.pages(other)[0].id, "bad", Change.ObjectAdd(9, Content(image = Image(broken, IntRect(100, 200, 1100, 1200)))))))
            services.organizer.aiNote("Summary", lecture, "# Text"); services.organizer.aiNote("Summary", lecture, "Second"); services.organizer.file(NodeType.Recording, "Rec", lecture, services.files.add(File(folder, "r").apply { writeText("sound") }.path, "m4a")); services.organizer.file(NodeType.Pdf, "Far.pdf", lecture, FileRef("b".repeat(64), 5, "pdf", 3)); services.organizer.delete(named("Formula sheet").id)
            services.organizer.prompts(named("Algebra").id, listOf(PromptFile(PromptOf.QUIZ, "Rules.md", "# Rules"), PromptOf(PromptOf.QUIZ, "Ten questions")))
        }
        press("Settings"); press("Export"); press("Export", 0); until("finished", 40_000) { platform.delivered.isNotEmpty() }
        ZipFile(platform.delivered.single().path).use { z ->
            val names = z.entries().toList().map { it.name }.toSet(); val at = "Math/Algebra/Lecture 3- Eigenvalues"; fun read(n: String) = z.getInputStream(z.getEntry(n)).readBytes()
            assertTrue(names.containsAll(listOf("Math/Prompt.txt", "Math/Algebra/Prompt.txt", "Math/Algebra/Prompt, Quiz and flashcards, Rules.md", "$at/Eigenvalues.pdf", "$at/Eigenvalues.json", "$at/Eigenvalues.txt", "$at/Summary.md", "$at/Summary 2.md", "$at/Rec.m4a", "Bin/Formula sheet.pdf", "Personal/To do.pdf", "Missing.txt", "Problems.txt", "$at/Worked examples.json")), "$names"); assertEquals("# Rules", String(read("Math/Algebra/Prompt, Quiz and flashcards, Rules.md"))); assertEquals("Ten questions", String(read("Math/Algebra/Prompt, Quiz and flashcards.txt"))); assertEquals("sound", String(read("$at/Rec.m4a"))); assertTrue("Far.pdf" in String(read("Missing.txt"))); assertContentEquals(pic.readBytes(), read(names.single { "Eigenvalues images/" in it })); assertEquals("Typed “words”", String(read("$at/Eigenvalues.txt")))
            val j = Json.parseToJsonElement(String(read("$at/Eigenvalues.json"))).jsonObject; val objects = j["pages"]!!.jsonArray[0].jsonObject["objects"]!!.jsonArray.map { it.jsonObject }; assertEquals("Eigenvalues", j["name"]!!.jsonPrimitive.content)
            val ink = objects.first { it["kind"]!!.jsonPrimitive.content == "ink" }; val line = ink["lines"]!!.jsonArray[0].jsonArray; assertEquals(0, line.size % 3); assertTrue(line.size > 6); assertEquals("[[100,200],[1100,200],[1100,1200],[100,1200]]", objects.first { it["kind"]!!.jsonPrimitive.content == "image" }["corners"].toString()); org.apache.pdfbox.Loader.loadPDF(read("$at/Eigenvalues.pdf")).use { assertEquals(1, it.numberOfPages) }
        }
    }

    @Test fun `SAVE-3 pressing the status shows what waits and when the devices synced`() { val sync = FakeSync(); appTest(sync = sync) {
        samples(); sync.state.value = SyncState.Waiting(4); sync.waiting = listOf(named("To do").id, named("Eigenvalues").id); sync.devices.value = listOf(OtherDevice("t", "Tablet", System.currentTimeMillis())); pressTag("status"); sees("4 changes waiting to upload"); sees("To do, Eigenvalues"); sees("Tablet"); picture("status")
    } }
}
