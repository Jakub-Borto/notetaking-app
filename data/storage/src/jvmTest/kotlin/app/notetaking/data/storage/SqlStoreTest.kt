package app.notetaking.data.storage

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
    fun reopen() { store.close(); opened = files.open() }
    /** The visible state, read back from the disk. */
    fun picture(): String = runBlocking(writing) { SimDevice("x", { now }, SqlTables(app.notetaking.data.storage.db.NotesDb(JdbcConnections(files.database).reader())), { Seen() }).picture() }
    override fun close() { store.close(); writing.close(); reading.close(); folder.deleteRecursively() }
}

class SqlStoreTest {
    private fun test(run: suspend CoroutineScope.(TestStore) -> Unit) = TestStore().use { runBlocking { run(it) } }
    private val note = listOf(nodeDraft("n", Change.NodeCreate(NodeType.Note, null, "Note")), Draft("n", "p", "p", Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom))))
    private fun line(id: Id, y: Int) = Draft("n", "p", id, Change.ObjectAdd(y.toLong(), stroke(0, y, 40, 5000, y, 40)))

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

    @Test fun `SAVE-5 daily backups keep the last seven and are complete`() = test { t ->
        t.store.commit(note)
        repeat(10) { assertTrue(t.files.dailyBackup(t.store)); assertFalse(t.files.dailyBackup(t.store)); t.now += 86_400_000 }
        repeat(5) { t.files.updateBackup(t.store, "1.$it"); t.now += 1000 }
        val names = File(t.folder, "backups").list()!!.sorted()
        assertEquals(7, names.count { it.startsWith("daily") }); assertEquals(3, names.count { it.startsWith("update") }); assertTrue(names.none { it.endsWith(".part") })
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
