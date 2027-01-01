package app.notetaking.ui.screens

import androidx.compose.ui.test.*
import app.notetaking.application.*
import app.notetaking.application.study.GradeProblem
import app.notetaking.domain.model.*
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.domain.study.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class GradingUiTest {
    private fun TestApp.key() { test.runOnIdle { model.launchHere { services.grading.setKey(FakeGrader.KEY) } }; until("the key") { services.grading.key.value.isNotEmpty() } }
    /** A quiz with only the open question of the lecture, and one more item behind it. */
    private fun TestApp.open(l: NodeState) { val b = model.book!!; val i = b.items(l.id).first { it.type == ItemType.OPEN }; test.runOnIdle { model.launchHere { model.openSession("Lecture 1, quiz", Deck.Quiz, l.id, null, listOf(i.id)) } }; until("the question") { model.session?.ask?.type == ItemType.OPEN } }
    private fun TestApp.answers(l: NodeState) = runBlocking { store.items(l.id).flatMap { store.answers(it.id) } }
    private fun TestApp.write(text: String = "The same dots are counted") { type("Your answer", text); press("Check answer") }

    @Test fun `GRADE-2 a key that is entered while the app still reads the old one stays visible`() = appTest {
        val reading = java.util.concurrent.CountDownLatch(1); val go = java.util.concurrent.CountDownLatch(1); val inner = app.notetaking.application.MemorySecrets()
        val slow = object : app.notetaking.application.Secrets by inner { override fun get(name: String): ByteArray? = inner.get(name).also { reading.countDown(); go.await(10, java.util.concurrent.TimeUnit.SECONDS) } }
        val g = app.notetaking.application.study.Grading(store, services.study, grader, slow)
        runBlocking { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { val load = launch { g.load() }; reading.await(); val set = launch { g.setKey(FakeGrader.KEY) }; kotlinx.coroutines.delay(200); go.countDown(); load.join(); set.join() } }
        assertEquals("••••" + FakeGrader.KEY.takeLast(4), g.key.value)
    }

    @Test fun `GRADE-7 GRADE-8 GRADE-4 an answer is saved, graded and can be changed`() = appTest {
        val l = easyLecture(); go(l); key(); grader.gate = CompletableDeferred(); open(l); write(); sees("Haiku is reading your answer…"); picture("open-waiting"); assertEquals(-1, answers(l).single().score, "Saved before the grade is there")
        grader.gate!!.complete(Unit); sees("5 of 10"); sees("8 or more counts as right. It comes back at the end of this session and tomorrow."); sees("Correct"); sees("Missed"); seesNot("Wrong"); seesNot("Could say more"); sees("Model answer"); picture("open-graded")
        val a = grader.asked.single(); assertEquals("The same dots are counted", a.given); assertTrue(a.points.isNotEmpty() && a.answer.isNotBlank() && a.question.isNotBlank())
        repeat(3) { press("One point more"); until("changed") { model.session!!.ask!!.score == 6 + it && !model.session!!.ask!!.busy } }; sees("8 of 10"); sees("Right. It comes back in 2 days."); press("Finish"); sees("Quiz done"); press("Close"); assertEquals(8, answers(l).single().score); assertEquals(5, answers(l).single().grade!!.value.score); assertEquals(1, grader.asked.size)
    }

    @Test fun `GRADE-8 GRADE-10 without internet the user goes on, and the grade comes later and only once`() = appTest {
        val l = easyLecture(); go(l); key(); grader.trouble = GradeProblem.Offline(); open(l); write(); sees("Saved. It will be graded when you’re online."); sees("Model answer"); picture("open-later"); press("Next"); sees("Quiz done"); press("Close"); until("done for today") { answers(l).single().waits && model.book!!.due(l.id, Deck.Quiz).size == 10 }
        val f = library.parentOf(l)!!; runBlocking { services.study.mark(f.id, true); services.study.add(listOf(l.id)) }; test.runOnIdle { model.go(Place.Study) }; sees("1 answer waits for a grade. It comes when you’re online."); picture("study-waiting")
        grader.trouble = null; test.runOnIdle { model.cameBack() }; sees("1 answer was graded"); val sent = grader.asked.size; assertEquals(5, answers(l).single().score); press("Show"); sees("Your open answers"); sees("5 of 10"); picture("graded-later"); press("One point more"); sees("6 of 10"); press("Done"); seesNot("1 answer was graded"); test.runOnIdle { model.cameBack() }; test.waitForIdle(); assertEquals(sent, grader.asked.size, "Never sent again after a grade")
        assertEquals(10, model.book!!.due(l.id, Deck.Quiz).size, "What was done today stays done, also with few points")
    }

    @Test fun `GRADE-8 Ctrl+Enter sends an open answer, and Enter goes on, also without a grade`() = appTest {
        val l = easyLecture(); go(l); key(); grader.trouble = GradeProblem.Offline(); open(l); type("Your answer", "The same dots"); fun keys(block: KeyInjectionScope.() -> Unit) { test.onNodeWithTag("window").performKeyInput(block); test.waitForIdle() }
        test.onNode(hasSetTextAction()).performClick(); keys { withKeyDown(androidx.compose.ui.input.key.Key.CtrlLeft) { pressKey(androidx.compose.ui.input.key.Key.Enter) } }; sees("Saved. It will be graded when you’re online."); keys { pressKey(androidx.compose.ui.input.key.Key.Enter) }; sees("Quiz done")
    }

    @Test fun `GRADE-10 a wrong key and an empty account are said clearly, and the user can score alone`() = appTest {
        val l = easyLecture(); go(l); key(); grader.trouble = GradeProblem.NoCredit(); open(l); write(); sees("There is no credit left for this key", true); sees("Your answer is saved.", true); picture("open-no-credit"); test.onNodeWithContentDescription("9 of 10 points").performScrollTo().performClick(); sees("9 of 10"); press("Finish"); press("Close"); assertEquals(9, answers(l).single().score); until("nothing waits") { services.grading.waiting.value == 0 }; assertEquals(1, grader.asked.size, "Not tried again by itself")
    }

    @Test fun `GRADE-10 ERR-1 an unexpected error opens the pop-up, and the answer waits`() = appTest {
        val l = easyLecture(); go(l); key(); grader.broken = IllegalStateException("strange reply"); open(l); type("Your answer", "Something"); test.onNodeWithText("Check answer").performClick(); val end = System.currentTimeMillis() + 5000; while (errors.shown.value == null && System.currentTimeMillis() < end) { test.waitForIdle(); Thread.sleep(10) }
        assertTrue("strange reply" in errors.shown.value!!.report.asText()); assertFalse("Something" in errors.shown.value!!.report.asText().replace("Something failed", "")); grader.broken = null; test.runOnIdle { errors.close() }; sees("Saved. It will be graded when you’re online."); assertEquals("Something", answers(l).single().made!!.value.given)
    }

    @Test fun `GRADE-2 GRADE-9 GRADE-11 the key in Settings, and grading without it`() = appTest {
        val l = easyLecture(); test.runOnIdle { model.go(Place.Settings) }; sees("No Anthropic key. Open answers are not graded", true); test.runOnIdle { keysDialog(model, null) }; type("Anthropic key, for grading open answers", "wrong-key"); press("Test key"); sees("Anthropic doesn’t accept the key", true); type("Anthropic key, for grading open answers", FakeGrader.KEY); press("Test key"); sees("The key works.")
        assertEquals("••••0a1b", services.grading.key.value); assertEquals(FakeGrader.KEY, secrets.text(SecretNames.HAIKU)); seesNot(FakeGrader.KEY); picture("keys"); press("Done"); go(l); open(l); write(); sees("5 of 10"); press("Close the quiz"); test.runOnIdle { keysDialog(model, null) }; sees("This month: 1 answer graded, about \$0.0002."); press("Remove key"); sees("The key was removed from this device."); assertNull(secrets.text(SecretNames.HAIKU)); press("Done")
        go(l); open(l); write(); sees("How many points is your answer worth?"); sees("Haiku can grade this for you.", true); assertEquals(1, grader.asked.size); press("Close the quiz")
    }

    @Test fun `GRADE-2 TEST-5 the key is in no database, backup, export, error report or clipboard`() = appTest {
        val l = easyLecture(); go(l); test.runOnIdle { keysDialog(model, null) }; type("Anthropic key, for grading open answers", FakeGrader.KEY); press("Test key"); sees("The key works."); press("Done"); open(l); write(); sees("5 of 10"); press("Close the quiz")
        // An error in the middle of grading, with its report.
        grader.broken = IllegalStateException("strange reply"); open(l); type("Your answer", "Something"); test.onNodeWithText("Check answer").performClick(); val end = System.currentTimeMillis() + 5000; while (errors.shown.value == null && System.currentTimeMillis() < end) { test.waitForIdle(); Thread.sleep(10) }
        val report = errors.shown.value!!.report.asText(); platform.copyText(report); grader.broken = null; test.runOnIdle { errors.close() }; until("graded") { services.grading.waiting.value == 0 || model.session!!.ask!!.reading == Reading.Later }; press("Close the quiz")
        runBlocking { app.notetaking.data.storage.StoreFiles(java.io.File(folder, "notes"), ::JdbcConnections, writing, writing, System::currentTimeMillis).updateBackup(store, "test"); model.exportEverything { _, _ -> } }
        val parts = listOf(FakeGrader.KEY, FakeGrader.KEY.dropLast(4), FakeGrader.KEY.take(16)); fun clean(where: String, b: ByteArray) { val t = String(b, Charsets.ISO_8859_1); for (p in parts) { assertFalse(p in t, where); assertFalse(String(p.toByteArray(Charsets.UTF_16LE), Charsets.ISO_8859_1) in t, where) } }
        var seen = 0; var backups = 0; var entries = 0
        for (f in folder.walkTopDown().filter { it.isFile }) { seen++; if ("backups" in f.path) backups++; clean(f.path, f.readBytes()); if (f.extension == "zip") java.util.zip.ZipFile(f).use { z -> for (e in z.entries()) { entries++; clean("${f.name}/${e.name}", z.getInputStream(e).readBytes()) } } }
        assertTrue(seen > 5 && backups > 0 && entries > 5, "$seen files, $backups in backups, $entries in zips"); clean("report", report.toByteArray()); clean("clipboard", platform.clipboard.toByteArray())
        // Not even its end is saved anywhere but in the encrypted store, and without that store it has to be entered again.
        secrets.set(SecretNames.HAIKU, null); assertEquals("The key can’t be read on this device any more. Add it again in Settings, “Keys and IDs”.", runBlocking { services.grading.test() }!!.text); assertEquals("", services.grading.key.value)
    }

    @Test fun `GRADE-11 small amounts are readable`() { assertEquals(listOf("\$0.0005", "\$0.012", "\$0.12", "\$3.40", "\$0.0000"), listOf(0.0005, 0.0123, 0.12, 3.4, 0.0).map(::dollars)) }
}
