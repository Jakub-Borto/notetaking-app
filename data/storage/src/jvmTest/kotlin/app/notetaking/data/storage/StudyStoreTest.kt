package app.notetaking.data.storage

import app.notetaking.application.*
import app.notetaking.application.study.*
import app.notetaking.data.files.HashedFiles
import app.notetaking.data.files.ZipReader
import app.notetaking.domain.merge.MemoryTables
import app.notetaking.domain.model.*
import app.notetaking.domain.study.*
import app.notetaking.testkit.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.*

/** Study with the real database, files and question files. */
class StudyStoreTest {
    private val given = File(System.getProperty("repo.root"), "testdata/study"); private val dirs = ArrayList<File>()
    @AfterTest fun clean() { dirs.forEach { it.deleteRecursively() } }

    /** One device with everything that the app has below its screens. */
    private inner class Device(val t: TestStore = TestStore()) : AutoCloseable by t {
        private val home = Files.createTempDirectory("study").toFile().also { dirs += it }
        val files = HashedFiles(File(home, "files"), Dispatchers.IO); val zips = ZipReader(File(home, "tmp"), Dispatchers.IO)
        val store get() = t.store; val study get() = Study(t.store, files, { t.now }, { 60 }); val organizer get() = Organizer(t.store) { t.now }; val bin get() = BinKeeper(t.store, Prefs(t.store)) { t.now }
        suspend fun check(lecture: Id, file: String) = study.check(lecture, file, zips.open(File(given, file).path))
        suspend fun items(lecture: Id) = store.items(lecture)
        /** Everything the numbers say, for comparing devices. */
        suspend fun numbers(): String { val b = study.book(); val l = store.library.value; return l.subjects.joinToString("\n") { s -> "${s.name} ${l.queue(s.id).map { it.name }} ${b.states(s.id).values} ${b.ofSubject(s.id)} ${b.today(s.id).let { listOf(it.done, it.all, it.extraDone, it.extra, it.left.sorted()) }} ${b.week(b.lecturesOf(s.id))} ${b.offer(s.id, s.limit)?.first?.id}" } + "\n${b.goal} " + b.lectures.sortedBy { it.id }.joinToString("\n") { x -> "${x.id} ${b.items(x.id).map { it.id to b.progress(it) }.sortedBy { it.first }}" } }
        fun studyPicture(): String = runBlocking(t.writing) { val c = JdbcConnections(t.files.database).reader(); try {
            val q = app.notetaking.data.storage.db.NotesDb(c).notesQueries
            fun all(sql: String) = c.executeQuery(null, sql, { r -> val out = ArrayList<ByteArray>(); while (r.next().value) out += r.getBytes(0)!!; app.cash.sqldelight.db.QueryResult.Value(out) }, 0).value
            studyPicture(all("SELECT state FROM item").map(SqlTables::itemOf), all("SELECT state FROM item_batch").map(SqlTables::importOf), all("SELECT state FROM answer").map(SqlTables::answerOf), q.times { a, b, d, z, k -> StudyTime(a, b, d, z.toInt(), k.toInt()) }.executeAsList(), q.goal().executeAsOneOrNull()?.let(SqlTables::goalOf)?.value)
        } finally { c.close() } }
    }
    private fun test(run: suspend CoroutineScope.(Device) -> Unit) = Device().use { runBlocking { run(it) } }
    private suspend fun Device.lecture(name: String = "Lecture 1", subject: Id? = null): Id { val s = subject ?: organizer.folder("Databases", null, "green").also { study.mark(it, true) }; return organizer.lecture(name, s) }
    private suspend fun Device.pdfs(lecture: Id) { organizer.file(NodeType.Pdf, "Slides", lecture, FileRef("a".repeat(64), 5, "pdf", 42)); organizer.file(NodeType.AiNote, "Summary", lecture, FileRef("b".repeat(64), 5, "pdf", 6)) }
    private suspend fun exchange(a: Device, b: Device) = repeat(3) { b.store.merge(a.store.ownOps(1, 100_000)); a.store.merge(b.store.ownOps(1, 100_000)) }

    @Test fun `MERGE-1 DATA-1 the database and the simulator agree about Study too`() = repeat(25) { seed ->
        val rnd = Random(seed); var now = 1_800_000_000_000; val memory = SimDevice("m", { now }); val user = RandomUser(memory, rnd)
        Device().use { d -> runBlocking {
            repeat(150) { now += 500; user.outside(); if (it % 30 == 29) d.store.merge(memory.made.shuffled(rnd).take(rnd.nextInt(150))) }
            d.store.merge(memory.made.shuffled(rnd)); repeat(5) { memory.receive(d.store.ownOps(1, 100_000)); d.store.merge(memory.made) }
            assertEquals(memory.studyPicture(), d.studyPicture(), "Seed $seed"); assertEquals(memory.picture(), d.t.picture()); val m = MemoryStore(memory).study(); val s = d.store.study()
            fun text(x: StudyData) = x.items.map { "${it.id} ${it.lecture} ${it.deck} ${it.topic} ${it.madeMs} ${it.since} ${it.isShown}" }.sorted().joinToString("\n") + x.answers.toSortedMap().map { (i, l) -> "$i ${l.map { "${it.atMs} ${it.outcome} ${it.isDone}" }.sorted()}" } + x.pieces.map { "${it.lecture} ${it.fromMs} ${it.ms}" }.sorted() + x.goal
            assertEquals(text(m), text(s)); assertEquals(MemoryStore(memory).usedFiles().keys, d.store.usedFiles().keys); val before = d.studyPicture()
            // A new name for this device, and opening again, change nothing.
            d.store.newIdentity(); assertEquals(before, d.studyPicture()); d.t.reopen(); assertEquals(before, d.studyPicture()); assertNull(d.store.findDamage())
        } }
    }

    @Test fun `IMP-1 IMP-7 PIC-7 PIC-8 an import adds questions with their pictures and changes nothing else`() = test { d ->
        val l = d.lecture(); d.pdfs(l); val c = d.check(l, "good.zip"); assertEquals(emptyList(), c.problems); assertTrue(c.isReady); assertEquals(0, d.items(l).size, "Checking changes nothing"); d.study.add(c)
        val items = d.items(l); assertEquals(10, items.size); assertEquals(10, items.map { it.id }.toSet().size); assertEquals((0..9).toList(), items.map { it.made!!.value.place }); val first = items[0].made!!.value; assertEquals(33, first.sources[0].page); assertTrue(first.sources[0].main); assertEquals("Slides", d.store.library.value[first.sources[0].file]!!.name)
        val pic = first.pictures.getValue("img/blocks.png"); assertNotNull(d.files.path(pic.hash)); assertEquals(pic.hash, items[8].made!!.value.pictures.getValue("img/tombstone.png").hash, "The same picture is stored once"); assertEquals(1, d.files.all().size)
        // Answers and progress stay byte for byte as they are when more comes.
        for (i in items) d.study.answer(i, if (i.deck == Deck.Cards) Outcome.Easy else Outcome.Right, "x", tookMs = 5); val book = d.study.book().ofLecture(l); val answers = items.map { d.store.answers(it.id) }; d.t.now += 1000
        val more = d.check(l, "more.zip"); assertEquals(1, more.withoutSlide.size); assertEquals(0, more.withoutAiNote.size); val id = d.study.add(more); assertEquals(answers, items.map { d.store.answers(it.id) }); assertEquals(items, d.items(l).take(10)); assertEquals(book.known.part, d.study.book().ofLecture(l).known.part); assertEquals(12, d.items(l).size, "Similar ones are added too (P3)")
        assertFailsWith<IllegalStateException> { d.study.add(d.check(l, "broken.zip")) }; assertEquals(12, d.items(l).size); d.study.removeImport(id); assertEquals(10, d.study.book().items(l).size); assertEquals(book, d.study.book().ofLecture(l))
    }

    @Test fun `FILE-6 IMP-2 pages lead to the PDFs that were sent, and what is unclear is asked`() = test { d ->
        val l = d.lecture(); d.check(l, "good.zip").let { c -> assertTrue(c.isReady, "Without any PDF there is nothing to ask"); assertEquals(0, c.sources(c.file.items[0]).size); assertEquals(0, c.withoutSlide.size) }; d.pdfs(l); val second = d.organizer.file(NodeType.Pdf, "Exercises", l, FileRef("c".repeat(64), 5, "pdf", 40))
        val c = d.check(l, "good.zip"); assertEquals(listOf("slides-1"), c.unclear); assertFalse(c.isReady); assertEquals(2, c.candidates("slides-1").size); assertTrue(d.study.check(l, "x", d.zips.open(File(given, "good.zip").path), mapOf("slides-1" to second)).isReady)
        // The app remembers what it sent, also after the PDF got another name and on the other device.
        d.study.remember(l, listOf(SourceKey("slides-1", listOf(KeyPart(second, 0, 40))))); d.organizer.rename(second, "Other"); Device().use { o -> exchange(d, o); val x = o.check(l, "good.zip"); assertTrue(x.isReady); assertEquals(second, x.sources(x.file.items[0])[0].file) }
        d.study.remember(l, listOf(SourceKey("slides-1", listOf(KeyPart(second, 0, 40))))); assertEquals(1, d.store.library.value[l]!!.keys.size)
    }

    @Test fun `PIC-9 PIC-10 DEL-1 pictures go when nothing uses them any more, not before`() = test { d ->
        val s = d.organizer.folder("S", null, "blue"); d.study.mark(s, true); val a = d.lecture("A", s); val b = d.lecture("B", s); d.pdfs(a); d.pdfs(b); val lone = File(d.files.path(d.files.add(File(given, "good.zip").path, "png").hash)!!)
        // Two lectures with different pictures of the same name.
        fun zip(pic: ByteArray) = File(given.parentFile, "x").let { val f = Files.createTempFile("q", ".zip").toFile(); dirs += f; java.util.zip.ZipOutputStream(f.outputStream()).use { z -> fun put(n: String, c: ByteArray) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(c); z.closeEntry() }
            put("questions.json", """{"format":1,"items":[${listOf("one", "two").joinToString(",") { "{\"id\":\"$it\",\"type\":\"card\",\"topic\":\"T\",\"front\":\"$it ![g](img/graph.png)\",\"back\":\"B\",\"sources\":[]}" }}]}""".encodeToByteArray()); put("img/graph.png", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + pic) }; f }
        suspend fun add(l: Id, pic: String) = d.study.add(d.study.check(l, "q.zip", d.zips.open(zip(pic.encodeToByteArray()).path)))
        add(a, "first"); add(b, "second"); d.t.now += 1000; val later = add(a, "third")
        suspend fun pic(l: Id, i: Int) = d.items(l)[i].made!!.value.pictures.getValue("img/graph.png").hash
        assertEquals(3, listOf(pic(a, 0), pic(b, 0), pic(a, 2)).toSet().size); assertEquals(pic(a, 0), pic(a, 1)); assertTrue(d.store.usedFiles().keys.containsAll(listOf(pic(a, 0), pic(b, 0), pic(a, 2)))); assertFalse(lone.name in d.store.usedFiles())
        // One of two questions that share a picture is deleted for good: the other still has it.
        val shared = pic(a, 0); val (one, two) = d.items(a); d.study.delete(one); assertEquals(listOf(one.id), d.bin.items().map { it.id }); assertTrue(shared in d.store.usedFiles()); assertEquals(1, d.bin.deleteForGood(setOf(one.id))); assertTrue(shared in d.store.usedFiles())
        d.study.delete(two); d.study.restore(two); assertTrue(d.study.book().items(a).any { it.id == two.id }); d.study.delete(two); d.bin.deleteForGood(setOf(two.id)); assertFalse(shared in d.store.usedFiles())
        // An import goes as one entry, with everything in it. A lecture takes its questions along.
        val third = pic(a, 0); d.study.removeImport(later); assertEquals(listOf(later), d.bin.items().map { it.id }); assertEquals(1, d.bin.deleteForGood(setOf(later))); assertFalse(third in d.store.usedFiles()); assertEquals(0, d.items(a).size)
        val second = pic(b, 0); d.organizer.delete(b); assertTrue(second in d.store.usedFiles()); assertEquals(emptyList(), d.study.book().lectures.map { it.id } - a); d.organizer.restore(b); assertEquals(2, d.study.book().items(b).size); d.organizer.delete(b); d.bin.deleteForGood(setOf(b)); assertFalse(second in d.store.usedFiles()); assertEquals(0, d.items(b).size)
        d.t.reopen(); assertEquals(setOf("a".repeat(64), "b".repeat(64)), d.store.usedFiles().keys)
    }

    @Test fun `BIN-3 DEL-1 after 30 days a question is gone, and restoring before brings back its progress`() = test { d ->
        val l = d.lecture(); d.pdfs(l); d.study.add(d.check(l, "good.zip")); val i = d.items(l)[0]; d.study.answer(i, Outcome.Easy); d.study.delete(i); assertEquals(30, d.bin.items().single().daysLeft); assertEquals(9, d.study.book().items(l).size)
        repeat(20) { d.t.now += StudyDay.MS; assertEquals(0, d.bin.purgeOld()) }; d.study.restore(i); assertTrue(d.study.book().let { b -> b.progress(b.items(l).first { it.id == i.id }).learned }); assertEquals(0, d.bin.items().size)
        d.study.delete(i); repeat(31) { d.t.now += StudyDay.MS; d.bin.purgeOld() }; assertNull(d.store.item(i.id)); assertEquals(0, d.store.answers(i.id).size); assertEquals(9, d.items(l).size)
    }

    @Test fun `DATA-3 two devices that worked offline show exactly the same, in whatever order they sync`() { for (seed in 0 until 12) {
        val rnd = Random(seed); val a = Device(); val b = Device(); val c = Device(); try { runBlocking {
            val s = a.organizer.folder("S", null, "blue"); a.study.mark(s, true); val s2 = a.organizer.folder("S2", null, "red"); a.study.mark(s2, true); val lectures = List(4) { n -> a.lecture("Lecture $n", if (n < 3) s else s2).also { l -> a.pdfs(l); a.study.add(a.check(l, "good.zip")) } }; a.study.add(lectures.take(2)); exchange(a, b); assertEquals(a.numbers(), b.numbers())
            suspend fun work(d: Device) { val book = d.study.book(); val l = lectures.random(rnd); val i = d.items(l).random(rnd); when (rnd.nextInt(14)) {
                in 0..6 -> d.study.answer(i, Outcome.entries[rnd.nextInt(1, 5)]); 7 -> d.study.add(listOf(l)); 8 -> d.study.place(l, lectures.random(rnd)); 9 -> d.study.start(l); 10 -> d.study.reset(l, setOf(Deck.entries.random(rnd))); 11 -> if (rnd.nextBoolean()) d.study.delete(i) else d.study.restore(i)
                12 -> { d.study.goal(rnd.nextInt(1, 40) * 5); d.study.time(l, d.t.now - 50_000, d.t.now, Deck.entries.random(rnd)) }; else -> if (rnd.nextBoolean()) d.study.remove(l) else if (book.items(l).isNotEmpty()) d.organizer.move(l, listOf(s, s2).random(rnd)) } }
            repeat(4) { val pause = rnd.nextLong(StudyDay.MS); for (d in listOf(a, b)) { d.t.now += pause; repeat(12) { d.t.now += 20_000 + rnd.nextInt(1000); work(d) } } }
            val now = maxOf(a.t.now, b.t.now); for (d in listOf(a, b, c)) d.t.now = now
            // One device gets everything in another order and in small pieces.
            c.store.merge((a.store.ownOps(1, 100_000) + b.store.ownOps(1, 100_000)).shuffled(rnd).also { ops -> ops.chunked(7).forEach { c.store.merge(it) } }); exchange(a, b)
            assertEquals(a.numbers(), b.numbers(), "seed $seed"); assertEquals(a.numbers(), c.numbers(), "seed $seed"); assertEquals(a.studyPicture(), c.studyPicture())
        } } finally { a.close(); b.close(); c.close() }
    } }

    @Test fun `DATA-3 a removed import stays removed, and a reset stays a reset`() = test { a -> Device().use { b ->
        val l = a.lecture(); a.pdfs(l); val id = a.study.add(a.check(l, "good.zip")); exchange(a, b); val i = b.items(l)[0]; b.t.now += 5000; b.study.answer(i, Outcome.Right); a.t.now += 9000; a.study.reset(l, setOf(Deck.Quiz)); exchange(a, b)
        for (d in listOf(a, b)) assertTrue(d.study.book().let { x -> x.progress(x.items(l).first { it.id == i.id }).isNew }, "An older answer from the other device stays cleared")
        // Deleted for good on one device while the other still answers it.
        a.study.removeImport(id); a.bin.deleteForGood(setOf(id)); b.t.now = a.t.now + 1; b.study.answer(i, Outcome.Easy); exchange(a, b); for (d in listOf(a, b)) { assertEquals(0, d.items(l).size); assertEquals(0, d.study.book().items(l).size); assertEquals(0, d.bin.items().size); assertNotNull(d.store.library.value[l]) }
    } }

    @Test fun `BIN-5 a new answer does not bring back a deleted lecture, but new questions do`() = test { a -> Device().use { b ->
        val l = a.lecture(); a.pdfs(l); a.study.add(a.check(l, "good.zip")); a.study.add(listOf(l)); val m = a.lecture("Lecture 2"); exchange(a, b)
        a.organizer.delete(l); a.organizer.delete(m); a.bin.deleteForGood(setOf(l, m)); b.study.answer(b.items(l)[0], Outcome.Right); b.study.add(b.check(m, "good.zip")); exchange(a, b)
        for (d in listOf(a, b)) { assertNull(d.store.library.value.all[l]); assertEquals(0, d.items(l).size); assertEquals(true, d.store.library.value.all[m]?.isBinned); assertEquals(10, d.items(m).size) }
        a.organizer.restore(m); exchange(a, b); assertEquals(10, b.study.book().items(m).size); assertEquals(a.numbers(), b.numbers())
    } }

    @Test fun `QUEUE-1 QUEUE-2 QUEUE-4 SUB-2 the queue keeps its order, and a lecture that moves goes to the end`() = test { d ->
        val s = d.organizer.folder("S", null, "blue"); d.study.mark(s, true); val l = List(5) { d.lecture("Lecture ${it + 1}", s) }; fun names(x: Id = s) = d.store.library.value.queue(x).map { it.name.removePrefix("Lecture ") }.joinToString("")
        d.study.add(listOf(l[2], l[0])); d.study.add(listOf(l[1], l[0])); assertEquals("312", names()); d.study.place(l[1], l[2]); assertEquals("231", names()); d.study.place(l[1], null); assertEquals("312", names()); d.study.remove(l[0]); assertEquals("32", names()); d.study.putBack(l[0]); assertEquals("312", names())
        // Into another subject and back. A folder inside a subject can be a subject of its own.
        val t = d.organizer.folder("T", s, "red"); d.study.mark(t, true); d.study.add(listOf(l[3])); d.organizer.move(l[2], t); assertEquals("124", names()); assertEquals("3", names(t)); d.organizer.move(l[0], t); assertEquals(setOf('1', '3'), names(t).toSet()); d.study.place(l[0], l[2]); assertEquals("13", names(t))
        d.study.mark(t, false); assertEquals("", names(t)); assertEquals(setOf('1', '2', '3', '4'), names().toSet()); d.study.mark(t, true); assertEquals("13", names(t)); assertEquals("24", names())
        val r = Random(3); repeat(200) { val a = l.random(r); val b = (l + null).random(r); if (a != b) { val q = d.store.library.value.queue(s).map { it.id }; d.study.place(a, b); val now = d.store.library.value.queue(s).map { it.id }; if (a in q) { assertEquals(q - a, now - a); if (b in q) assertEquals(now.indexOf(b) - 1, now.indexOf(a)) else assertEquals(a, now.last()) } else assertEquals(q, now) } }
        assertFailsWith<app.notetaking.application.errors.ExpectedProblem> { d.study.add(listOf(d.organizer.lecture("Alone", null))) }
    }

    @Test fun `AI-8 ORG-4 text and MD file are one prompt, each of the three on its own, and both stay after a restart`() = test { d ->
        val s = d.organizer.folder("S", null, "blue"); val l = d.lecture("L", s)
        fun lib() = d.store.library.value
        fun notes() = lib().promptFor(lib()[l]!!)?.name
        fun from(use: Int) = lib().quizPromptFor(lib()[l]!!, use)?.name
        val text = "\uFEFF# Do this\r\n\r\n1. Größe \uD83D\uDE00\n"
        d.organizer.prompts(s, listOf(Change.NodePrompt("short"), PromptFile(PromptOf.NOTES, "How.md", text), PromptFile(PromptOf.QUIZ, "Quiz.md", "q"))); assertEquals("S", notes()); assertEquals("S", from(PromptOf.QUIZ)); assertEquals("S", from(PromptOf.MORE), "Without one for more questions, the one for the quiz counts"); assertNull(lib()[l]!!.promptFile(PromptOf.NOTES))
        // Only a file is a prompt too. It is not mixed with the text from above.
        d.organizer.prompts(l, listOf(PromptFile(PromptOf.NOTES, "Own.md", "own"))); assertEquals("L", notes()); assertNull(lib()[l]!!.prompt); assertEquals("S", from(PromptOf.QUIZ))
        d.t.reopen(); assertEquals(PromptFile(PromptOf.NOTES, "How.md", text), lib()[s]!!.promptFile(PromptOf.NOTES)); assertEquals("L", notes())
        d.organizer.prompts(l, listOf(PromptFile(PromptOf.NOTES))); assertNull(lib()[l]!!.promptFile(PromptOf.NOTES)); assertEquals("S", notes()); assertEquals("short", lib()[s]!!.prompt)
    }

    @Test fun `PROMPT-1 each prompt is inherited on its own`() = test { d ->
        val s = d.organizer.folder("S", null, "blue"); val l = d.lecture("L", s); fun from(use: Int) = d.store.library.value.let { it.quizPromptFor(it[l]!!, use)?.let { n -> n.name to (if (use == PromptOf.MORE && n.morePrompt != null) n.morePrompt else n.quizPrompt) } }
        assertNull(from(PromptOf.QUIZ)); d.study.prompt(s, PromptOf.QUIZ, " quiz "); assertEquals("S" to "quiz", from(PromptOf.QUIZ)); assertEquals("S" to "quiz", from(PromptOf.MORE)); d.study.prompt(s, PromptOf.MORE, "more"); d.study.prompt(l, PromptOf.QUIZ, "own"); assertEquals("L" to "own", from(PromptOf.QUIZ)); assertEquals("S" to "more", from(PromptOf.MORE))
        assertNull(d.store.library.value.promptFor(d.store.library.value[l]!!)); d.study.prompt(l, PromptOf.QUIZ, " "); assertEquals("S" to "quiz", from(PromptOf.QUIZ))
    }

    @Test fun `TODAY-1 LEARN-6 GRADE-8 the first answer starts a lecture, and a grade counts from the time of its answer`() = test { d ->
        val l = d.lecture(); d.pdfs(l); d.study.add(d.check(l, "good.zip")); d.study.add(listOf(l)); assertNull(d.store.library.value[l]!!.startSet); val open = d.items(l).first { it.made!!.value.type == ItemType.OPEN }; val at = d.t.now; val a = d.study.answer(open, Outcome.Open, "because"); assertEquals(at, d.store.library.value[l]!!.startSet!!.value.atMs)
        suspend fun p() = d.study.book().let { b -> b.progress(b.items(l).first { it.id == open.id }) }
        suspend fun isLeft() = open.id in d.study.book().today(d.store.library.value.subjects.single().id).left
        assertTrue(p().isNew); assertTrue(isLeft()); d.study.wait(open, a); assertFalse(isLeft(), "It is done for today, whatever the grade says"); d.t.now += 3 * StudyDay.MS; d.study.grade(open, a, Grade(5)); assertFalse(p().known); d.study.score(open, a, 9); assertTrue(p().known); assertEquals(StudyDay.of(at, 60) + 2, p().due); assertEquals("because", d.store.answers(open.id).single().made!!.value.given)
        // Undoing a reset brings everything back (RESET-1).
        val r = d.study.reset(l, Deck.entries.toSet()); assertTrue(p().isNew); d.study.undoReset(l, r); assertTrue(p().known)
        for (i in d.items(l)) d.study.answer(i, Outcome.Easy); assertEquals(listOf(l), d.study.finish()); assertFalse(d.store.library.value[l]!!.isQueued); assertTrue(d.study.book().lecture(l)!!.isFinished); assertEquals(emptyList(), d.study.finish())
    }

    @Test fun `DATA-8 a filled database from version 0_15_3 opens, loses nothing and gets the new tables`() {
        val old = File(System.getProperty("repo.root"), "data/storage/src/jvmTest/resources/format-2"); val home = Files.createTempDirectory("old").toFile(); File(home, "notes.db").apply { File(old, "notes.db").copyTo(this) }
        fun version(f: File) = JdbcConnections(f).reader().run { try { long("PRAGMA user_version") } finally { close() } }
        assertEquals(1, java.sql.DriverManager.getConnection("jdbc:sqlite:${File(home, "notes.db").path}").use { c -> c.createStatement().executeQuery("PRAGMA user_version").use { it.next(); it.getInt(1) } })
        Device(TestStore(home)).use { d -> runBlocking {
            assertEquals(File(old, "picture.txt").readText().replace("\r\n", "\n"), d.t.picture()); assertEquals(3, version(d.t.files.database)); assertTrue(File(home, "backups").list()!!.any { it.endsWith("format1.db") }, "A copy from just before"); val l = d.lecture(); d.pdfs(l); d.study.add(d.check(l, "good.zip")); d.t.reopen(); assertEquals(10, d.items(l).size)
            // What an old version kept without understanding it counts after the update.
            val want = d.studyPicture(); d.store.close(); java.sql.DriverManager.getConnection("jdbc:sqlite:${d.t.files.database.path}").use { c -> for (t in listOf("item", "item_batch", "answer", "study_time", "study_goal")) c.createStatement().execute("DELETE FROM $t"); c.createStatement().execute("UPDATE setting SET value = '8:1' WHERE key = 'caught-up'") }; d.t.reopenClosed(); assertEquals(want, d.studyPicture())
        } }
    }

    /** What version 2.0.1 reads of a change that says for what the time was. */
    @kotlinx.serialization.Serializable private class OldTime(@kotlinx.serialization.protobuf.ProtoNumber(1) val lecture: Id, @kotlinx.serialization.protobuf.ProtoNumber(2) val fromMs: Long, @kotlinx.serialization.protobuf.ProtoNumber(3) val toMs: Long, @kotlinx.serialization.protobuf.ProtoNumber(4) val zone: Int)

    @Test fun `DATA-8 PROG-8 time that another device already saved with its kind counts after the update from 2_0_1`() {
        val home = Files.createTempDirectory("old").toFile().also { dirs += it }; File(home, "notes.db").apply { File(System.getProperty("repo.root"), "data/storage/src/jvmTest/resources/format-3/notes.db").copyTo(this) }; val now = 1_800_000_300_000
        // The tablet is on the new version, and the laptop still on 2.0.1. It reads the time, and keeps the whole change in its log.
        val new = nodeDraft("t-new", StudyTime("lecture", now, now + 180_000, 60, Deck.Cards.ordinal)); val op = OpMaker("tablet", HybridClock({ now }, 0), 1).make(listOf(new), "g").single(); val old = kotlinx.serialization.protobuf.ProtoBuf.decodeFromByteArray(OldTime.serializer(), op.payload); assertEquals(listOf("lecture", now, now + 180_000, 60), listOf(old.lecture, old.fromMs, old.toMs, old.zone))
        java.sql.DriverManager.getConnection("jdbc:sqlite:${File(home, "notes.db").path}").use { c ->
            assertEquals(2, c.createStatement().executeQuery("PRAGMA user_version").use { it.next(); it.getInt(1) }); val names = c.createStatement().executeQuery("SELECT * FROM op LIMIT 1").metaData.let { m -> (1..m.columnCount).map(m::getColumnName) }
            c.prepareStatement("INSERT INTO op VALUES (${names.joinToString { "?" }})").use { s -> val v = mapOf("device" to op.id.device, "seq" to op.id.seq, "time" to op.time, "grp" to op.group, "note" to op.note, "page" to op.page, "target" to op.target, "kind" to op.kind, "version" to op.version, "payload" to op.payload); names.forEachIndexed { i, n -> s.setObject(i + 1, v.getValue(n)) }; s.execute() }
            c.createStatement().execute("INSERT INTO study_time VALUES ('t-new', 'lecture', $now, ${now + 180_000}, 60)")
        }
        Device(TestStore(home)).use { d -> assertEquals(3, JdbcConnections(d.t.files.database).reader().run { try { long("PRAGMA user_version") } finally { close() } }); val p = runBlocking { d.store.study() }.pieces; assertEquals(listOf<Pair<Deck?, Long>>(Deck.Cards to 180_000), p.filter { it.lecture == "lecture" }.map { it.deck to it.ms }); assertTrue(p.any { it.deck == null }, "Older time stays, without a kind"); assertTrue(File(home, "backups").list()!!.any { it.endsWith("format2.db") }) }
    }

    @Test fun `DATA-9 3 subjects, 100 lectures, 3000 items and 30000 answers are calculated quickly`() = test { d ->
        val subjects = List(3) { s -> d.organizer.folder("S$s", null, "blue").also { d.study.mark(it, true) } }; val lectures = List(100) { d.lecture("Lecture $it", subjects[it % 3]) }; d.study.add(lectures); val r = Random(1); val start = d.t.now; val ids = ArrayList<Pair<Id, Id>>()
        for (l in lectures) d.store.commit(listOf(nodeDraft(l, QueueStart(start))) + List(30) { k -> val id = newId(); ids += l to id; Draft(l, "", id, ItemCreate("b$l", 1 + k % 7, "topic $k", ItemContent("What is this question about? ".repeat(10), "Because. ".repeat(20)), start, k)) })
        for (part in ids.chunked(500)) d.store.commit(part.flatMap { (l, i) -> List(10) { k -> Draft(l, "", i, AnswerAdd(newId(), start + k * StudyDay.MS * 2 + r.nextLong(1000), 60, r.nextInt(1, 5))) } })
        // For scripts/try_big_study.py.
        System.getenv("BIG_DB")?.let { d.store.copyTo(it) }
        d.t.now = start + 21 * StudyDay.MS; var best = Long.MAX_VALUE; var screen = Long.MAX_VALUE
        repeat(5) { val t = System.nanoTime(); val b = d.study.book().prepare(); val ready = System.nanoTime(); for (s in subjects) { b.today(s); b.ofSubject(s); b.ofSubject(s, b.monday); b.states(s); b.offer(s, 80); for (l in b.queue(s)) { b.ofLecture(l.id); b.today(listOf(l)) } }; val end = System.nanoTime(); best = minOf(best, end - t); screen = minOf(screen, end - ready) }
        println("While the screen is drawn: ${screen / 1_000_000} ms, for all lectures at once"); println("Study with 30,000 answers: ${best / 1_000_000} ms"); assertTrue(best < 500_000_000, "${best / 1_000_000} ms")
    }

    @Test fun `GOAL-4 GRADE-12 TEST-6 time past 4 in the morning belongs to two days, drafts stay on the device, and days can be skipped`() = test { d ->
        val l = d.lecture(); val s = d.study; val today = s.day(); val four = StudyDay.startMs(today + 1, 60); s.time(l, four - 120_000, four + 60_000, Deck.Quiz); d.t.now = four + 60_000; s.book().let { b -> assertEquals(today + 1, b.today); assertEquals(60_000, b.ms(b.today)); assertEquals(120_000, b.ms(today)) }
        s.keepDraft("x", "half an ans"); assertEquals("half an ans", s.draft("x")); d.t.reopen(); assertEquals("half an ans", d.study.draft("x")); d.study.keepDraft("x", " "); assertEquals("", d.study.draft("x"))
        val n = d.study; d.pdfs(l); n.add(d.check(l, "good.zip")); val i = d.items(l)[0]; n.answer(i, Outcome.Right); n.daysAhead = 2; assertEquals(today + 3, n.book().today); n.answer(i, Outcome.Right); assertTrue(n.book().let { b -> b.progress(b.items(l).first { it.id == i.id }).learned })
    }
}
