package app.notetaking.data.storage

import app.notetaking.application.BinKeeper
import app.notetaking.application.Organizer
import app.notetaking.application.Prefs
import app.notetaking.application.commit
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.merge.MemoryTables
import app.notetaking.domain.model.*
import app.notetaking.testkit.*
import kotlinx.coroutines.*
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlin.test.*

class TestStore(val folder: File = Files.createTempDirectory("store").toFile(), var now: Long = 1_800_000_000_000) : AutoCloseable {
    val writing = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); val reading = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    val files = StoreFiles(folder, ::JdbcConnections, writing, reading) { now }
    var opened = files.open(); private set
    val store get() = opened.store
    fun reopenClosed() { opened = files.open() }
    fun reopen() { store.close(); opened = files.open() }
    /** The visible state, read back from the disk. */
    fun picture(): String = runBlocking(writing) { val open = JdbcConnections(files.database).reader(); try { SimDevice("x", { now }, SqlTables(app.notetaking.data.storage.db.NotesDb(open)), { Seen() }).picture() } finally { open.close() } }
    /** For one test: a folder as it was before something happened to it. */
    lateinit var nodeBefore: NodeState
    override fun close() { store.close(); writing.close(); reading.close(); folder.deleteRecursively() }
}

class SqlStoreTest {
    private fun test(run: suspend CoroutineScope.(TestStore) -> Unit) = TestStore().use { runBlocking { run(it) } }
    private val note = listOf(nodeDraft("n", Change.NodeCreate(NodeType.Note, null, "Note")), Draft("n", "p", "p", Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom))))
    private fun line(id: Id, y: Int) = Draft("n", "p", id, Change.ObjectAdd(y.toLong(), stroke(0, y, 40, 5000, y, 40)))

    @Test fun `INST-6 when a newer version changed the database but did not start, the backup from before comes back`() = test { t ->
        t.store.commit(note); t.store.commit(listOf(line("a", 100))); val before = t.picture(); t.files.updateBackup(t.store, "before-update"); t.store.close()
        java.sql.DriverManager.getConnection("jdbc:sqlite:${t.files.database.path}").use { c -> c.createStatement().use { it.execute("DROP TABLE object"); it.execute("PRAGMA user_version = 999") } }
        assertFails { t.files.open() }; t.files.undoMigration(); t.reopenClosed(); assertEquals(before, t.picture()); assertNull(t.store.findDamage())
        // Without a change of the format nothing is touched.
        t.store.commit(listOf(line("b", 200))); t.store.close(); t.files.undoMigration(); t.reopenClosed(); assertEquals(2, t.store.objects("p").size)
    }

    @Test fun `BIN-3 a stroke that arrived before its page is gone too when the note is deleted for good`() = test { a -> TestStore().use { b ->
        val first = a.store.commit(note); val old = a.store.commit(listOf(line("old", 100))); b.store.merge(listOf(first[0])); b.store.merge(old); b.store.merge(a.store.commit(listOf(nodeDraft("n", Change.Purge(a.store.seen)))))
        b.store.merge(a.store.commit(note)); b.store.merge(first); assertEquals(emptyList(), b.store.objects("p").map { it.id }); assertEquals(a.picture(), b.picture())
    } }

    @Test fun `SYNC-1 a snapshot in portions gives an empty database everything`() = test { a ->
        a.store.commit(note); repeat(20) { a.store.commit(listOf(line("l$it", 100 * it))) }; a.store.commit(listOf(Draft("n", "p", "i", Change.ObjectAdd(1, Content(image = Image(FileRef("abc", 5, "png"), app.notetaking.domain.geometry.IntRect(0, 0, 10, 10)))))))
        TestStore().use { b ->
            var row = 0L; while (true) { val (ops, last) = a.store.allOps(row, 7); if (ops.isEmpty()) break; assertTrue(ops.size <= 7); row = last; b.store.mergeSnapshot(ops, null) }
            assertEquals(a.picture(), b.picture()); assertEquals(setOf("abc"), b.store.usedFiles().keys); assertEquals(emptyList(), b.store.purges())
            // A picture that is added later, and one that is deleted for good.
            a.store.commit(listOf(nodeDraft("pdf", Change.NodeCreate(NodeType.Pdf, null, "x", file = FileRef("def", 5, "pdf"))))); assertEquals(setOf("abc", "def"), a.store.usedFiles().keys)
            a.store.commit(listOf(nodeDraft("pdf", Change.Purge(a.store.seen)))); assertEquals(setOf("abc"), a.store.usedFiles().keys); assertEquals(1, a.store.purges().size)
            // What the snapshot promises counts as received, also after opening again.
            b.store.mergeSnapshot(emptyList(), a.store.seen); b.reopen(); assertEquals(a.store.seen.devices[a.store.device], b.store.seen.devices[a.store.device])
        }
    }

    @Test fun `SAVE-1 a change that never reached the disk leaves no gap that others would wait for`() = test { t ->
        t.store.commit(note); t.store.prepare(listOf(line("lost", 5))); t.store.commit(listOf(line("kept", 100))); assertTrue(t.store.seen.hasGaps)
        t.reopen(); assertFalse(t.store.seen.hasGaps); assertEquals(listOf("kept"), t.store.objects("p").map { it.id }); val last = t.store.seen.devices[t.store.device]!!.ends.last(); assertEquals(last + 1, t.store.commit(listOf(line("next", 200)))[0].id.seq)
    }

    @Test fun `MERGE-1 the database and the simulator always agree`() = repeat(25) { seed ->
        val rnd = Random(seed); var now = 1_800_000_000_000
        val memory = SimDevice("m", { now }); val user = RandomUser(memory, rnd)
        TestStore().use { t -> runBlocking {
            repeat(60) { now += 500; if (rnd.nextInt(3) == 0) user.outside() else user.inside(); if (it % 15 == 14) t.store.merge(memory.made.shuffled(rnd).take(rnd.nextInt(80))) }
            t.store.merge(memory.made.shuffled(rnd))
            // Bringing something back is new work of this device.
            repeat(5) { val own = t.store.ownOps(1, 100_000); memory.receive(own); t.store.merge(memory.made) }
            assertEquals(memory.picture(), t.picture(), "Seed $seed"); t.reopen(); assertEquals(memory.picture(), t.picture())
            assertNull(t.store.findDamage())
        } }
    }

    @Test fun `SAVE-1 what was written is there after opening again`() = test { t ->
        t.store.commit(note); t.store.commit(listOf(line("a", 1), line("b", 2)))
        val before = t.picture(); val device = t.store.device; val seen = t.store.seen.devices
        t.reopen()
        assertEquals(before, t.picture()); assertEquals(device, t.store.device); assertEquals(seen, t.store.seen.devices)
        assertEquals(5, t.store.commit(listOf(line("c", 3)))[0].id.seq, "Numbers continue and are never used twice")
        assertEquals(listOf("a", "b", "c"), t.store.objects("p").map { it.id }); assertNotNull(t.store.objects("p")[0].inkPoints)
    }

    @Test fun `SAVE-1 writing waits until the disk has everything`() = test { t ->
        val d = JdbcConnections(t.files.database).writer()
        assertEquals("wal", d.strings("PRAGMA journal_mode").single()); assertEquals(2, d.long("PRAGMA synchronous"), "2 is FULL"); assertEquals(1, d.long("PRAGMA foreign_keys")); d.close()
    }

    @Test fun `SAVE-1 a failed write changes nothing and can be repeated`() = test { t ->
        t.store.commit(note); val before = t.picture()
        val good = t.store.prepare(listOf(line("a", 1)))
        val broken = t.store.prepare(listOf(line("b", 2))) + Op(OpId("other", 1), 1, "g", "n", "x", 20, byteArrayOf(9, 9, 9, 9), page = "p")
        assertFails { t.store.write(good + broken) }
        assertEquals(before, t.picture(), "All or nothing")
        t.store.write(good); assertEquals(listOf("a"), t.store.objects("p").map { it.id })
    }

    @Test fun `ERR-8 a full disk loses nothing that was saved`() = test { t ->
        t.store.commit(note); t.store.commit(listOf(line("a", 1)))
        t.store.limitSize(60)
        val e = assertFails { repeat(1000) { t.store.commit(List(50) { i -> line("x$it-$i", i) }) } }
        assertTrue(e.isDiskFull(), e.toString()); assertFalse(e.isDamage())
        assertTrue(t.store.objects("p").any { it.id == "a" }); t.store.limitSize(1_000_000)
        t.store.commit(listOf(line("after", 1))); t.reopen(); assertTrue(t.store.objects("p").any { it.id == "after" }); assertNull(t.store.findDamage())
    }

    @Test fun `BACK-5 more daily backups than one, from an older version, are removed at every start and not only with the next new one`() = test { t ->
        assertTrue(t.files.dailyBackup(t.store)); val folder = File(t.folder, "backups"); val newest = folder.listFiles()!!.single { it.name.startsWith("daily-") }
        repeat(5) { newest.copyTo(File(folder, "daily-2020-01-0${it + 1}.db")) }; File(folder, "update-1-before-update.db").writeText("x")
        assertFalse(t.files.dailyBackup(t.store)); assertEquals(setOf(newest.name, "update-1-before-update.db"), folder.list()!!.toSet())
    }

    @Test fun `SAVE-5 BACK-5 only the newest daily backup is kept, and it is complete`() = test { t ->
        t.store.commit(note)
        repeat(10) { assertTrue(t.files.dailyBackup(t.store)); assertFalse(t.files.dailyBackup(t.store)); t.now += 86_400_000 }
        repeat(5) { t.files.updateBackup(t.store, "1.$it"); t.now += 1000 }
        val names = File(t.folder, "backups").list()!!.sorted()
        assertEquals(1, names.count { it.startsWith("daily") }); assertEquals(3, names.count { it.startsWith("update") }); assertTrue(names.none { it.endsWith(".part") })
        val copy = JdbcConnections(File(t.folder, "backups/${names.first()}")).reader(); assertEquals(2, copy.long("SELECT count(*) FROM op")); copy.close()
    }

    @Test fun `SAVE-5 a damaged database is kept, restored from the backup and completed from what can be read`() = test { t ->
        t.store.commit(note); repeat(300) { t.store.commit(listOf(line("before$it", it))) }
        t.files.dailyBackup(t.store); repeat(300) { t.store.commit(listOf(line("after$it", it))) }
        val device = t.store.device; t.store.close()
        // Something overwrites pieces in the middle of the file.
        RandomAccessFile(t.files.database, "rw").use { f -> val rnd = Random(1); for (k in 3..8) { f.seek(f.length() * k / 10 / 4096 * 4096 + 100); f.write(rnd.nextBytes(3000)) } }
        // Either opening fails at once, or the check in the background finds it.
        val r = t.files.open().let { o -> if (o.recovery != null) o else { val d = assertNotNull(o.store.findDamage()); o.store.close(); t.files.recover(d) } }
        val found = r.store.objects("p").map { it.id }.toSet()
        assertTrue((0 until 300).all { "before$it" in found }, "Everything from the backup is there")
        // Row by row, everything that can still be read in the damaged file must have been rescued.
        val old = JdbcConnections(File(t.folder, "damaged").walk().first { it.name == "notes.db" }).reader()
        val readable = (1L..700L).mapNotNull { row -> try { old.strings("SELECT target FROM op WHERE rowid = $row AND length(payload) > 0").singleOrNull() } catch (e: java.sql.SQLException) { null } }.filter { it.startsWith("after") }.toSet()
        old.close()
        assertTrue(readable.isNotEmpty()); assertEquals(emptySet(), readable - found)
        assertNotEquals(device, r.store.device, "Old numbers must never be used again"); assertNull(r.store.findDamage())
        assertTrue(File(t.folder, "damaged").walk().any { it.name == "notes.db" }); r.store.close()
    }

    @Test fun `SAVE-5 damage that is found while the app runs is repaired at the next start`() = test { t ->
        t.store.commit(note); repeat(50) { t.store.commit(listOf(line("l$it", it))) }; t.files.dailyBackup(t.store); assertNull(t.files.check(t.store)); t.store.commit(listOf(line("after", 1)))
        // One page of the file is overwritten. Often opening still works, and only the check notices.
        t.store.close(); val good = t.files.database.readBytes(); var found = 0
        for (page in good.size / 4096 - 1 downTo 2) {
            val bad = good.copyOf(); Random(page).nextBytes(4096).copyInto(bad, page * 4096); t.files.database.writeBytes(bad); t.reopenClosed()
            val why = if (t.opened.recovery == null) t.files.check(t.store) else null
            if (why != null) { found++; t.reopen(); assertEquals(why, t.opened.recovery?.cause); assertNull(t.files.check(t.store)); assertTrue(t.store.objects("p").size >= 50); t.reopen(); assertNull(t.opened.recovery) }
            t.store.close(); if (found == 5) break
        }
        assertTrue(found > 0); t.reopenClosed()
    }

    @Test fun `SYNC-10 INST-1 a copied folder becomes a device of its own, and moving it loses nothing`() = test { t ->
        t.store.commit(note); t.store.commit(listOf(line("a", 1))); val device = t.store.device; val before = t.picture(); t.store.close()
        val other = Files.createTempDirectory("copy").toFile(); t.folder.copyRecursively(other); t.reopenClosed(); assertEquals(device, t.store.device)
        TestStore(other).use { c -> assertNotEquals(device, c.store.device); assertEquals(listOf(device), c.store.former()); assertEquals(before, c.picture()); c.store.commit(listOf(line("b", 2))); val id = c.store.device; c.reopen(); assertEquals(id, c.store.device); assertFalse(c.store.seen.hasGaps); assertEquals(2, c.store.objects("p").size) }
    }

    @Test fun `SYNC-10 INK-8 a new identity in the middle of the work changes nothing that can be seen`() = repeat(20) { seed ->
        // The same work on a device that gets a new name in between, and on one that does not.
        val rnd = Random(seed); var now = 1_800_000_000_000; val memory = SimDevice("m", { now }); val user = RandomUser(memory, rnd)
        TestStore().use { t -> runBlocking {
            val name = t.store.device; fun mine(l: List<Op>) = l.map { app.notetaking.domain.merge.Moved("m", app.notetaking.domain.Ranges.EMPTY, name).op(it) }
            var done = 0; suspend fun write() { t.store.write(mine(memory.made.drop(done))); done = memory.made.size }
            repeat(20) { now += 500; if (rnd.nextInt(3) == 0) user.outside() else user.inside() }; write(); if (t.store.seen.devices[name] == null) return@runBlocking
            val sent = rnd.nextInt(done + 1).toLong(); t.store.setSent(if (sent == 0L) app.notetaking.domain.Ranges.EMPTY else app.notetaking.domain.Ranges(longArrayOf(1, sent))); val before = t.picture()
            t.store.newIdentity(); assertEquals(before, t.picture(), "Seed $seed")
            assertTrue(t.store.opsOf(name, 1, 100_000).all { it.id.seq <= sent }, "What was not sent has the new name")
            // What an open note still has in its memory uses the old name: undo, erasing and texts go on as before.
            repeat(30) { now += 500; if (rnd.nextInt(3) == 0) user.outside() else user.inside() }; write(); assertEquals(memory.picture(), t.picture(), "Seed $seed"); t.reopen(); assertEquals(memory.picture(), t.picture()); assertNull(t.store.findDamage())
        } }
    }

    @Test fun `SYNC-10 changes with this device's name that it does not know show that these notes are an old copy`() = test { t ->
        t.store.commit(note); t.store.setSent(app.notetaking.domain.Ranges(longArrayOf(1, 2))); val old = t.store.device; t.store.commit(listOf(line("mine", 1)))
        // The number 3 was used before the old copy was put back. The other device sends what it got then.
        val c = Change.ObjectAdd(1, stroke(0, 9, 40, 5000, 9, 40)); t.store.merge(List(2) { Op(OpId(old, 3L + it), t.now shl 16, "g", "n", "theirs$it", Change.kindOf(c), Change.encode(c), page = "p") })
        assertNotEquals(old, t.store.device); assertEquals(setOf("mine", "theirs0", "theirs1"), t.store.objects("p").map { it.id }.toSet())
    }

    @Test fun `SAVE-1 a change whose number is taken is reported and never silently dropped`() = test { t ->
        val ops = t.store.commit(note); val c = Change.NodeName("lost"); assertFails { t.store.write(listOf(Op(ops[0].id, 5, "g", "", "n", Change.kindOf(c), Change.encode(c)))) }
    }

    @Test fun `BIN-3 a wrong clock does not empty the bin`() = test { t ->
        val prefs = Prefs(t.store); var clock = 1_800_000_000_000; val day = 86_400_000L; val bin = BinKeeper(t.store, prefs) { clock }; val o = Organizer(t.store) { clock }
        t.store.commit(note); assertEquals(0, bin.purgeOld()); t.store.commit(listOf(nodeDraft("n", Change.Bin(true, clock)))); assertEquals(30, bin.items().single().daysLeft)
        // Three years ahead for some hours, then right again.
        clock += 1000 * day; assertEquals(0, bin.purgeOld()); clock += day / 4; assertEquals(0, bin.purgeOld()); clock -= 1000 * day; assertEquals(0, bin.purgeOld()); assertEquals(1, bin.items().size)
        // Something is deleted while the clock is years behind, and it is right again afterwards.
        val right = t.now; t.now -= 2000 * day; clock = t.now; o.restore("n"); bin.items(); o.delete("n"); bin.items(); clock = right; t.now = right; assertEquals(0, bin.purgeOld()); clock += 2 * day; assertEquals(0, bin.purgeOld()); assertTrue(bin.items().single().daysLeft > 20)
        // Ordinary use: after 30 days it is gone.
        repeat(31) { clock += day; bin.purgeOld() }; assertTrue(bin.items().isEmpty()); assertNull(t.store.library.value.all["n"])
    }

    @Test fun `BIN-7 deleting for good without waiting removes only that, and only when it is certain`() = test { t ->
        val bin = BinKeeper(t.store, Prefs(t.store)) { t.now }; val o = Organizer(t.store) { t.now }; t.store.commit(note); val other = o.note("Other", null, PageType.A4)
        assertEquals(0, bin.deleteForGood(setOf("n")), "Not in the bin"); assertNotNull(t.store.library.value["n"]); o.delete("n"); o.delete(other); assertEquals(1, bin.deleteForGood(setOf("n", "unknown"))); assertNull(t.store.library.value.all["n"]); assertTrue(t.store.pages("n").isEmpty()); assertEquals(other, bin.items().single().id)
        // A page alone.
        o.restore(other); val page = t.store.pages(other).single(); t.store.commit(listOf(pageDraft(page, Change.Bin(true, 1)))); assertEquals(1, bin.deleteForGood(setOf(page.id))); assertNotNull(t.store.library.value[other]); assertTrue(t.store.pages(other).none { it.exists })
        // Something from the other device is missing: it could have been about this.
        o.delete(other); val c = Change.NodeName("x"); t.store.merge(listOf(Op(OpId("far", 5), t.now shl 16, "g", "", "y", Change.kindOf(c), Change.encode(c)))); assertFailsWith<app.notetaking.application.errors.ExpectedProblem> { bin.deleteForGood(setOf(other)) }; assertNotNull(t.store.library.value.all[other])
    }

    @Test fun `ORG-7 folders in any order, in one step, and new ones come after them by name`() = test { t ->
        val o = Organizer(t.store) { t.now }; val ids = HashMap<String, Id>(); for (n in listOf("Math", "Algebra", "Physics", "Chemistry")) ids[n] = o.folder(n, null, "blue"); val inside = o.folder("Exams", ids["Math"], "red"); val lecture = o.lecture("Aaa", null)
        fun names(p: Id? = null) = t.store.library.value.children(p, NodeType.Folder).map { it.name }
        assertEquals(listOf("Algebra", "Chemistry", "Math", "Physics"), names())
        o.placeFolder(ids["Physics"]!!, null, ids["Algebra"]); assertEquals(listOf("Physics", "Algebra", "Chemistry", "Math"), names(), "Only one was placed, the others keep the order of their names")
        o.placeFolder(ids["Math"]!!, null, ids["Chemistry"]); assertEquals(listOf("Physics", "Algebra", "Math", "Chemistry"), names()); o.placeFolder(ids["Physics"]!!, null, null); assertEquals(listOf("Algebra", "Math", "Chemistry", "Physics"), names())
        ids["Biology"] = o.folder("Biology", null, "blue"); assertEquals("Biology", names().last(), "A new one comes after the placed ones"); val before = t.store.seen.devices.values.sumOf { it.ends.last() }; o.placeFolder(ids["Math"]!!, null, ids["Chemistry"]); assertEquals(before, t.store.seen.devices.values.sumOf { it.ends.last() }, "It is there already, so nothing is written")
        // Into another folder and back again: it takes its old place, also when that was given away meanwhile.
        o.placeFolder(ids["Math"]!!, null, ids["Algebra"]); o.placeFolder(ids["Chemistry"]!!, ids["Math"], inside); assertEquals(listOf("Chemistry", "Exams"), names(ids["Math"])); repeat(3) { o.placeFolder(ids["Physics"]!!, null, ids["Biology"]); o.placeFolder(ids["Biology"]!!, null, ids["Physics"]) }; o.move(ids["Chemistry"]!!, null); assertEquals(5, names().size)
        for (a in ids.values) for (b in ids.values + null) if (a != b) { o.placeFolder(a, null, b); val l = t.store.library.value.children(null, NodeType.Folder).map { it.id }; assertEquals(if (b == null) l.size - 1 else l.indexOf(b) - 1, l.indexOf(a)) }
        // Never into itself, never into a lecture, and lectures have no place.
        val now = names(); o.placeFolder(ids["Math"]!!, inside, null); o.placeFolder(ids["Math"]!!, lecture, null); o.placeFolder(lecture, null, ids["Algebra"]); assertEquals(now, names()); val all = t.picture(); t.reopen(); assertEquals(all, t.picture()); assertEquals(now, names())
    }

    @Test fun `ORG-7 INST-6 what an older version kept without understanding it counts after the update`() = test { t ->
        t.store.commit(listOf(nodeDraft("a", Change.NodeCreate(NodeType.Folder, null, "A")), nodeDraft("b", Change.NodeCreate(NodeType.Folder, null, "B")), nodeDraft("gone", Change.NodeCreate(NodeType.Folder, null, "C")), nodeDraft("gone", Change.NodeOrder(null, "zz")))); t.store.commit(listOf(nodeDraft("gone", Change.Purge(t.store.seen)))); val c = Change.NodeOrder(null, "i")
        // As version 0.11 leaves it: the operation is in the log, the state knows nothing of it, and there is no note about looking again.
        fun old(from: String) { t.store.close(); java.sql.DriverManager.getConnection("jdbc:sqlite:${t.files.database.path}").use { d -> d.createStatement().execute(from); val state = proto.encodeToByteArray(NodeState.serializer(), t.nodeBefore); d.prepareStatement("UPDATE node SET state = ? WHERE id = 'b'").use { it.setBytes(1, state); it.execute() } }; t.reopenClosed() }
        t.nodeBefore = t.store.library.value["b"]!!; t.store.commit(listOf(nodeDraft("b", c))); assertEquals(listOf("b", "a"), t.store.library.value.children(null).map { it.id }); val want = t.picture()
        old("DELETE FROM setting WHERE key = 'caught-up'"); assertEquals(want, t.picture()); assertNull(t.store.library.value.all["gone"])
        // Back to the older version for a while, and forward again.
        old("UPDATE setting SET value = '8:1' WHERE key = 'caught-up'"); assertEquals(want, t.picture()); val once = t.store.setting("caught-up"); t.reopen(); assertEquals(once, t.store.setting("caught-up"))
    }

    @Test fun `AI-8 INST-6 an MD file that version 3_1_1 received without understanding it is there after the update`() = test { t ->
        t.store.commit(listOf(nodeDraft("b", Change.NodeCreate(NodeType.Folder, null, "B")))); val before = t.store.library.value["b"]!!; val file = PromptFile(PromptOf.QUIZ, "How.md", "# Text"); t.store.commit(listOf(nodeDraft("b", file))); val seen = t.store.seen.devices.values.sumOf { it.size }
        t.store.close(); java.sql.DriverManager.getConnection("jdbc:sqlite:${t.files.database.path}").use { d ->
            d.prepareStatement("UPDATE node SET state = ? WHERE id = 'b'").use { it.setBytes(1, proto.encodeToByteArray(NodeState.serializer(), before)); it.execute() }
            d.createStatement().execute("UPDATE setting SET value = '${(Change.LATER - 28).sorted().joinToString(",")}:99' WHERE key = 'caught-up'")
        }
        t.reopenClosed(); assertEquals(file, t.store.library.value["b"]!!.promptFile(PromptOf.QUIZ)); assertEquals(seen, t.store.seen.devices.values.sumOf { it.size })
    }

    @Test fun `SAVE-5 a file that is not a database at all does not stop the start`() = test { t ->
        t.store.commit(note); t.files.dailyBackup(t.store); t.store.close()
        for (end in listOf("-wal", "-shm")) File(t.files.database.path + end).delete()
        t.files.database.writeBytes(Random(1).nextBytes(20_000))
        val r = t.files.open(); assertNotNull(r.recovery); assertEquals(1, r.store.pages("n").size); r.store.close()
    }

    @Test fun `ERR-8 a missing database starts empty instead of failing`() = test { t -> t.store.close(); t.folder.listFiles()!!.forEach { it.deleteRecursively() }; val r = t.files.open(); assertTrue(r.store.library.value.all.isEmpty()); r.store.close() }

    @Test fun `SAVE-4 the operations of a note at an earlier time can be read back`() = test { t ->
        t.store.commit(note); t.store.commit(listOf(line("a", 1))); val then = t.store.seen; t.store.addHistory("n", app.notetaking.application.HistoryPoint.Reason.SavedByUser)
        t.store.commit(listOf(line("b", 2)))
        val h = t.store.history("n").single(); assertEquals(then.devices, h.seen.devices)
        val m = SimDevice("m", { 0 }, MemoryTables()); m.receive(t.store.noteOpsAt("n", h.seen)); assertEquals(listOf("a"), m.objects("p").map { it.id })
    }
}
