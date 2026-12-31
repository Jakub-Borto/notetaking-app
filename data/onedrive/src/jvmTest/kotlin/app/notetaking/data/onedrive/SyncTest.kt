package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.testkit.*
import kotlinx.coroutines.*
import java.util.stream.IntStream
import kotlin.random.Random
import kotlin.test.*

class NoFiles : FileStore {
    override suspend fun add(path: String, extension: String, progress: (Float) -> Unit) = throw UnsupportedOperationException()
    override fun path(hash: String): String? = null
    override suspend fun accept(path: String, hash: String) = false
    override suspend fun check(hash: String) = false
    override suspend fun all() = emptyMap<String, Long>()
    override suspend fun deleteUnused(used: Set<String>) = Unit
}

/** A device with the real sync engine. */
class SyncDevice(name: String, remote: Remote, val scope: CoroutineScope, private val clock: () -> Long, limits: OneDriveSync.Limits = QUIET, files: FileStore = NoFiles(), val d: SimDevice = SimDevice(name, clock)) {
    val store = MemoryStore(d); val errors = ArrayList<Throwable>();
    val sync = OneDriveSync(store, files, remote, { true }, scope, System.getProperty("java.io.tmpdir"), { "Device $name" }, "1", clock, { e, _ -> errors += e }, limits = limits)
    suspend fun sync(place: Id? = null): SyncResult { store.changed(); return sync.sync(place).also { errors.firstOrNull()?.let { e -> throw e } } }
    companion object { /** No automatic rounds. */ val QUIET = OneDriveSync.Limits(retryMs = 100_000_000, quietMs = 100_000_000, latestMs = 200_000_000) }
}

class SyncTest {
    private var now = 1_800_000_000_000
    private fun test(run: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(60_000) { val s = CoroutineScope(coroutineContext + Job()); try { s.run() } finally { s.cancel() } } }
    private fun CoroutineScope.device(name: String, r: Remote, limits: OneDriveSync.Limits = SyncDevice.QUIET) = SyncDevice(name, r, this, { now }, limits)
    private fun note(d: SyncDevice, id: Id = "n", name: String = "Note") = d.d.act(nodeDraft(id, Change.NodeCreate(NodeType.Note, null, name)), Draft(id, "p$id", "p$id", Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom))))
    private fun line(d: SyncDevice, y: Int, note: Id = "n") = d.d.newId().also { id -> now += 1000; d.d.act(Draft(note, "p$note", id, Change.ObjectAdd(y.toLong(), stroke(0, y, 40, 5000, y, 40)))) }
    private fun shown(d: SyncDevice, note: Id = "n") = d.d.objects("p$note").map { it.id }.toSet()

    @Test fun `MERGE-10 MERGE-8 the user's own test case`() = test {
        val cloud = MemoryRemote(); val tablet = device("tablet", cloud); val laptop = device("laptop", cloud)
        note(tablet); val old = line(tablet, 100); tablet.sync(); laptop.sync(); assertEquals(setOf(old), shown(laptop))
        // Both write at the same time, and the tablet deletes something.
        val a = line(tablet, 300); val b = line(laptop, 500); tablet.d.act(Edits.delete(tablet.d.objects("pn").first { it.id == old }))
        tablet.sync(); val r = laptop.sync("n")
        assertEquals(setOf(a, b), shown(laptop)); assertEquals("Device tablet", r.fromDevice); assertEquals(2, r.changes)
        tablet.sync(); assertEquals(tablet.d.picture(), laptop.d.picture())
        // MERGE-8: before anything was added, there was a point to go back to.
        assertEquals(HistoryPoint.Reason.BeforeSync, laptop.store.history("n").last().reason)
    }

    @Test fun `SYNC-6 SYNC-7 a quiet sync sends nothing, and one stroke does not send the note again`() = test {
        val cloud = MemoryRemote(); val d = device("a", cloud); note(d); repeat(200) { line(d, 100 + it * 20) }; d.sync()
        val before = cloud.files.toMap(); d.sync(); assertEquals(before.keys, cloud.files.keys); assertTrue(before.all { it.value === cloud.files[it.key] })
        line(d, 50); d.sync(); val new = cloud.files.filter { it.key !in before }; assertEquals(1, new.size); assertTrue(new.values.first().size < 400)
    }

    @Test fun `SYNC-1 a new device gets everything, also when old changes are only left in a snapshot`() = test {
        val cloud = MemoryRemote(); val limits = OneDriveSync.Limits(opsPerFile = 7, filesBeforeSnapshot = 5, quietMs = 100_000_000, latestMs = 100_000_000, retryMs = 100_000_000)
        val a = device("a", cloud, limits); val b = device("b", cloud, limits); note(a); b.sync()
        repeat(12) { repeat(5) { k -> line(if (it % 2 == 0) a else b, it * 100 + k) }; now += 3000; a.sync(); now += 3000; b.sync() }
        assertTrue(cloud.files.keys.any { it.startsWith("v1/snapshots/") }); assertTrue(cloud.files.keys.count { it.startsWith("v1/ops/") } < 12, "${cloud.files.keys}")
        val c = device("c", cloud, limits); c.sync(); a.sync(); assertEquals(a.d.picture(), c.d.picture()); assertFalse(c.store.seen.hasGaps)
        // The app was closed: nothing that is only left in a snapshot is sent again.
        val ops = cloud.files.keys.count { it.startsWith("v1/ops/a/") }; val again = SyncDevice("a", cloud, this, { now }, limits, d = a.d); again.sync(); assertEquals(ops, cloud.files.keys.count { it.startsWith("v1/ops/a/") })
    }

    @Test fun `SYNC-6 a device that has not received the changes yet keeps their files alive, a removed one does not`() = test {
        val cloud = MemoryRemote(); val limits = OneDriveSync.Limits(opsPerFile = 5, filesBeforeSnapshot = 3, quietMs = 100_000_000, latestMs = 100_000_000, retryMs = 100_000_000)
        val a = device("a", cloud, limits); val b = device("b", cloud, limits); note(a); a.sync(); b.sync()
        repeat(6) { repeat(5) { k -> line(a, it * 100 + k) }; now += 3000; a.sync() }
        val all = cloud.files.keys.count { it.startsWith("v1/ops/a/") }; assertTrue(all >= 6)
        a.sync.removeDevice("b"); a.sync(); assertTrue(cloud.files.keys.count { it.startsWith("v1/ops/a/") } < all)
        // It turns up again after all, and still gets everything.
        b.sync(); assertEquals(a.d.picture(), b.d.picture())
    }

    /** Counts the full copies that are written. */
    private class Copies(val cloud: MemoryRemote) : Remote by cloud { var full = 0; override suspend fun write(path: String, bytes: ByteArray, replace: Boolean): Boolean { if (path.startsWith("v1/snapshots/") && path.endsWith(".json")) full++; return cloud.write(path, bytes, replace) } }
    private fun ops(c: MemoryRemote, device: String) = c.files.keys.count { it.startsWith("v1/ops/$device/") }

    @Test fun `SYNC3-2 while a device is away, the others do not send a full copy with every sync`() = test {
        val cloud = Copies(MemoryRemote()); val limits = OneDriveSync.Limits(filesBeforeSnapshot = 10, quietMs = 100_000_000, latestMs = 200_000_000, retryMs = 100_000_000)
        val a = device("tablet", cloud, limits); val b = device("laptop", cloud, limits); val c = device("phone", cloud, limits); note(a); a.sync(); b.sync(); c.sync()
        repeat(100) { line(a, 100 + it); now += 60_000; a.sync(); if (it % 5 == 0) b.sync() }
        assertTrue(cloud.full in 1..11, "${cloud.full} full copies for 100 small changes")
        // It is back, with work of its own.
        val own = line(c, 9000); c.sync(); a.sync(); b.sync(); assertTrue(own in shown(a)); assertEquals(a.d.picture(), c.d.picture()); assertEquals(a.d.picture(), b.d.picture())
    }

    @Test fun `SYNC3-2 a device that is away for more than 14 days does not hold up tidying, and loses nothing`() = test {
        val cloud = MemoryRemote(); val limits = OneDriveSync.Limits(opsPerFile = 5, filesBeforeSnapshot = 4, quietMs = 100_000_000, latestMs = 200_000_000, retryMs = 100_000_000); val day = 86_400_000L
        val a = device("tablet", cloud, limits); val b = device("laptop", cloud, limits); val c = device("phone", cloud, limits); note(a); a.sync(); b.sync(); c.sync(); val gone = line(a, 50); a.sync(); c.sync()
        val offline = line(c, 9000); a.d.act(Edits.delete(a.d.objects("pn").first { it.id == gone }))
        repeat(13) { line(a, 100 + it); now += day; a.sync(); b.sync() }; assertTrue(ops(cloud, "tablet") >= 13, "Its files are kept for a while, so that it needs no full copy")
        repeat(30) { line(a, 200 + it); now += day; a.sync(); b.sync() }; assertTrue(ops(cloud, "tablet") < 10, "${ops(cloud, "tablet")} files are left")
        c.sync(); a.sync(); b.sync(); assertTrue(offline in shown(a) && offline in shown(b)); assertFalse(gone in shown(c)); assertFalse(c.store.seen.hasGaps)
        assertEquals(a.d.picture(), c.d.picture()); assertEquals(a.d.picture(), b.d.picture())
    }

    @Test fun `SYNC3-2 many small files are not kept for a device that is away, however much the others write`() = test {
        val cloud = MemoryRemote(); val limits = OneDriveSync.Limits(filesBeforeSnapshot = 5, filesKept = 20, quietMs = 100_000_000, latestMs = 200_000_000, retryMs = 100_000_000)
        val a = device("tablet", cloud, limits); val c = device("phone", cloud, limits); note(a); a.sync(); c.sync()
        repeat(80) { line(a, 100 + it); now += 60_000; a.sync(); assertTrue(ops(cloud, "tablet") <= 26, "${ops(cloud, "tablet")} files") }
        c.sync(); assertEquals(a.d.picture(), c.d.picture())
    }

    @Test fun `SYNC-11 SYNC-9 damaged or deleted changes are never called up to date, and come back with the next sync of their device`() = test {
        for (cut in listOf(true, false)) {
            val cloud = MemoryRemote(); val a = device("a", cloud); note(a); val l = line(a, 10); a.sync(); val b = device("b", cloud)
            for (k in cloud.files.keys.filter { "/ops/" in it }) if (cut) cloud.files[k] = cloud.files[k]!!.let { it.copyOf(it.size / 2) } else cloud.files.remove(k)
            repeat(3) { assertIs<SyncState.Failed>(b.sync().state) }; assertTrue("Device a" in b.sync.problem.value!!.text, b.sync.problem.value!!.text)
            assertIs<SyncState.UpToDate>(a.sync().state); assertIs<SyncState.UpToDate>(b.sync().state); assertEquals(setOf(l), shown(b))
            // The device that made them is lost, and they are gone again: the other one has them too and sends them at once.
            cloud.files.keys.filter { "/ops/" in it }.forEach(cloud.files::remove); b.sync(); val c = device("c", cloud); assertIs<SyncState.UpToDate>(c.sync().state); assertEquals(setOf(l), shown(c))
        }
    }

    @Test fun `BIN-3 what was deleted for good also disappears from OneDrive`() = test {
        val cloud = MemoryRemote(); val a = device("a", cloud); val b = device("b", cloud)
        note(a); note(a, "x", "SecretName"); line(a, 10, "x"); a.sync(); b.sync()
        a.d.act(nodeDraft("x", Change.Bin(true, now))); a.sync(); b.sync(); assertTrue(b.d.nodes().first { it.id == "x" }.isBinned)
        now += 31L * 86_400_000; a.d.act(nodeDraft("x", Change.Purge(a.d.seen))); repeat(3) { now += 86_500_000; a.sync(); b.sync() }
        assertNull(b.d.nodes().firstOrNull { it.id == "x" }); assertFalse(b.store.seen.hasGaps)
        for ((k, v) in cloud.files) if (k.endsWith(".bin")) assertFalse(OpFiles.unpack(v)!!.any { it.target == "x" && it.change !is Change.Purge }, k)
        assertEquals(a.d.picture(), device("c", cloud).also { it.sync() }.d.picture())
    }

    @Test fun `BIN-4 this device says so when something it was writing in was deleted on the other one`() = test {
        val cloud = MemoryRemote(); val a = device("a", cloud); val b = device("b", cloud); note(a); a.sync(); b.sync()
        val heard = ArrayList<SyncNotice>(); val job = launch(Dispatchers.Unconfined) { b.sync.notices.collect { heard += it } }
        a.d.act(nodeDraft("n", Change.Bin(true, now))); a.sync(); line(b, 10); b.sync()
        assertEquals("Note", heard.filterIsInstance<SyncNotice.DeletedWhileWorking>().single().name); assertTrue(b.d.nodes().single().isBinned); job.cancel()
        // Without new work there is nothing to say.
        val c = device("c", cloud); c.sync(); a.d.act(nodeDraft("n", Change.Bin(false, now))); a.sync(); c.sync(); val quiet = ArrayList<SyncNotice>(); val j = launch(Dispatchers.Unconfined) { c.sync.notices.collect { quiet += it } }
        a.d.act(nodeDraft("n", Change.Bin(true, now))); a.sync(); c.sync(); assertTrue(quiet.none { it is SyncNotice.DeletedWhileWorking }); j.cancel()
    }

    @Test fun `MERGE-9 a manual sync says what came and which text needs a choice`() = test {
        val cloud = MemoryRemote(); val a = device("a", cloud); val b = device("b", cloud); note(a)
        a.d.act(Draft("n", "pn", "t", Change.ObjectAdd(1, textBox(100, 100, "old")))); a.sync(); b.sync()
        for (d in listOf(a, b)) { val o = d.d.objects("pn").first { it.id == "t" }; d.d.act(objectDraft(o, Change.TextSet(RichText("from ${d.d.name}"), o.text.versions.keys.toList()))) }
        a.d.act(Draft("n", "p2", "p2", Change.PageCreate("j", PageType.A4, Edits.firstRect(PageType.A4)))); note(a, "m", "Second")
        a.sync(); val r = b.sync(); assertEquals(listOf("t"), r.conflicts); assertEquals(1, r.notes); assertEquals(2, r.pages); assertIs<SyncState.UpToDate>(r.state)
    }

    /** Test of PLAN.md: whatever the network does, all devices end up the same and nothing is lost. */
    @Test fun `SYNC-6 MERGE-1 random work with a network that fails at any moment`() {
        val runs = 400 * System.getProperty("stress", "1").toInt(); val failed = java.util.concurrent.ConcurrentSkipListMap<Int, Throwable>()
        val seeds = System.getenv("SEED")?.toInt()?.let { it..it } ?: (0 until runs)
        IntStream.rangeClosed(seeds.first, seeds.last).parallel().forEach { seed -> try { random(Random(seed)); random(Random(seed), true) } catch (e: Throwable) { failed[seed] = e } }
        if (failed.isNotEmpty()) throw AssertionError("${failed.size} of $runs runs failed, for example seed ${failed.firstKey()}: ${failed.firstEntry().value}", failed.firstEntry().value)
    }

    /** [breaks]: three devices, and weeks without one of them. */
    private fun random(rnd: Random, breaks: Boolean = false) = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job()); var time = 1_800_000_000_000; var trouble = 0
        try {
            val cloud = MemoryRemote(fail = { trouble > 0 && rnd.nextInt(trouble) == 0 })
            val limits = OneDriveSync.Limits(opsPerFile = rnd.nextInt(2, 30), filesBeforeSnapshot = rnd.nextInt(2, 12), filesKept = if (breaks) rnd.nextInt(1, 20) else 500, quietMs = 1_000_000_000, latestMs = 1_000_000_000, retryMs = 1_000_000_000)
            var devices = List(if (breaks) 3 else rnd.nextInt(2, 4)) { SyncDevice("d$it", cloud, scope, { time }, limits) }; val users = devices.map { RandomUser(it.d, rnd) }
            repeat(rnd.nextInt(5, 25)) {
                trouble = listOf(0, 3, 15, 60).random(rnd); time += if (breaks && rnd.nextInt(3) == 0) rnd.nextLong(1, 40 * 86_400_000L) else rnd.nextLong(1, 40_000_000); val i = rnd.nextInt(devices.size)
                repeat(rnd.nextInt(12)) { time += 700; if (rnd.nextInt(4) == 0) users[i].outside() else users[i].inside() }
                // Sometimes the app is closed and opened again.
                if (rnd.nextInt(5) == 0) devices = devices.map { if (it === devices[i]) SyncDevice(it.d.name, cloud, scope, { time }, limits, d = it.d) else it }
                devices[i].sync()
            }
            trouble = 0
            repeat(5) { time += 90_000_000; devices.forEach { it.sync() } }
            val want = devices[0].d.picture(); for (d in devices) { assertEquals(want, d.d.picture(), "${d.d.name} differs"); assertFalse(d.store.seen.hasGaps, "${d.d.name} has gaps: ${d.store.seen.devices}") }
            val new = SyncDevice("new", cloud, scope, { time }, limits); new.sync(); assertEquals(want, new.d.picture(), "A new device differs")
        } finally { scope.cancel() }
    }
}
