package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.data.files.HashedFiles
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.data.storage.StoreFiles
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.testkit.stroke
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlin.test.*

/** Large files and small changes at the same time, with the real database. */
class FilesTrackTest {
    @Volatile private var now = 1_800_000_000_000; private val folder = Files.createTempDirectory("track").toFile(); private val open = ArrayList<AutoCloseable>()
    @AfterTest fun clean() { open.forEach { it.close() }; folder.deleteRecursively() }

    /** Writes down what happens. A file waits at the [gate] with its name until it is opened. */
    private inner class Slow(val cloud: MemoryRemote) : Remote by cloud {
        val log: MutableList<String> = java.util.Collections.synchronizedList(ArrayList<String>()); val gates = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<Unit>>(); @Volatile var offline = false
        private suspend fun pass(path: String) { val h = path.removePrefix("v1/files/"); log += "begin $h"; gates[h]?.await(); log += "end $h" }
        override suspend fun list(folder: String): List<RemoteFile> { if (folder == "v1/files") log += "list files"; return cloud.list(folder) }
        override suspend fun write(path: String, bytes: ByteArray, replace: Boolean): Boolean { log += path; return cloud.write(path, bytes, replace) }
        override suspend fun upload(path: String, file: String, progress: (Long) -> Unit) { pass(path); if (offline) throw RemoteProblem.Offline(); cloud.upload(path, file, progress) }
        override suspend fun download(path: String, file: String, progress: (Long) -> Unit): Boolean { pass(path); if (offline) throw RemoteProblem.Offline(); return cloud.download(path, file, progress) }
        suspend fun until(what: String) = withTimeout(20_000) { while (synchronized(log) { log.none { what in it } }) delay(5) }
    }
    private inner class Dev(name: String, val remote: Slow, scope: CoroutineScope, limits: OneDriveSync.Limits = SyncDevice.QUIET) : AutoCloseable {
        val metered = kotlinx.coroutines.flow.MutableStateFlow(false)
        private val one = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val two = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val home = File(folder, name)
        val store = StoreFiles(File(home, "notes"), ::JdbcConnections, one, two) { now }.open().store; val files = HashedFiles(File(home, "files"), Dispatchers.IO); val errors = ArrayList<Throwable>(); val notices = ArrayList<SyncNotice>()
        val sync = OneDriveSync(store, files, remote, { true }, scope, File(home, "tmp").path, { name }, "1", { now }, { e, _ -> errors += e }, limits = limits, metered = metered)
        init { open += this; scope.launch(start = CoroutineStart.UNDISPATCHED) { sync.notices.collect { notices += it } } }
        override fun close() { store.close(); one.close(); two.close() }
        suspend fun note(id: Id) = store.commit(listOf(nodeDraft(id, Change.NodeCreate(NodeType.Note, null, id)), Draft(id, "p$id", "p$id", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4)))))
        suspend fun line(note: Id, id: Id) { now += 1000; store.commit(listOf(Draft(note, "p$note", id, Change.ObjectAdd(1, stroke(0, 10, 40, 5000, 10, 40))))) }
        suspend fun file(id: Id, size: Int, type: NodeType = NodeType.Pdf, ms: Long = 0): FileRef { val f = File(folder, "source").apply { writeBytes(Random(id.hashCode()).nextBytes(size)) }; val r = files.add(f.path, if (ms > 0) "m4a" else "pdf").copy(durationMs = ms); now += 1000; store.commit(listOf(nodeDraft(id, Change.NodeCreate(type, null, id, file = r)))); return r }
        suspend fun lines(note: Id) = store.objects("p$note").filter { it.isShown }.map { it.id }.toSet()
    }
    private fun test(run: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(60_000) { val s = CoroutineScope(Dispatchers.Default + Job()); try { s.run() } finally { s.cancel() } } }

    @Test fun `SYNC3-6 answers and strokes do not wait for a large file, in both directions`() = test {
        val cloud = MemoryRemote(); val a = Dev("tablet", Slow(cloud), this); val b = Dev("phone", Slow(cloud), this); a.note("n"); val big = a.file("big", 900_000); a.sync.sync(null)
        val gate = CompletableDeferred<Unit>(); b.remote.gates[big.hash] = gate; val first = async { b.sync.sync(null) }; b.remote.until("begin ${big.hash}")
        // The large file is on its way. The phone is known already, and what both write arrives.
        assertTrue(cloud.files.keys.any { it == "v1/devices/${b.store.device}.json" }, "The others know the phone before its files are there")
        b.line("n", "onPhone"); val second = async { b.sync.sync(null) }; b.remote.until("v1/ops/${b.store.device}/"); a.sync.sync(null); assertEquals(setOf("onPhone"), a.lines("n"))
        a.line("n", "onTablet"); a.sync.sync(null); val third = async { b.sync.sync(null) }; withTimeout(20_000) { while ("onTablet" !in b.lines("n")) delay(5) }
        assertTrue(first.isActive && second.isActive && third.isActive); assertIs<SyncState.Downloading>(b.sync.state.value, "Not up to date while a file is missing")
        gate.complete(Unit); for (x in listOf(first, second, third)) assertIs<SyncState.UpToDate>(x.await().state); assertIs<SyncState.UpToDate>(b.sync.state.value)
        assertNotNull(b.files.path(big.hash)); assertEquals(1, b.remote.log.count { it == "begin ${big.hash}" }, "It is loaded once"); assertEquals(emptyList(), a.errors + b.errors)
    }

    @Test fun `SYNC3-6 the small ones come first and recordings last, and something new gets its turn between two files`() = test {
        val cloud = MemoryRemote(); val a = Dev("laptop", Slow(cloud), this); a.note("n"); val rec = a.file("rec", 2000, NodeType.Recording, 60_000); val large = a.file("large", 500_000); val small = a.file("small", 3000); val middle = a.file("middle", 90_000)
        val gate = CompletableDeferred<Unit>(); a.remote.gates[middle.hash] = gate; val first = async { a.sync.sync(null) }; a.remote.until("begin ${middle.hash}")
        val new = a.file("new", 1000); val second = async { a.sync.sync(null) }; a.remote.until("v1/ops/${a.store.device}/000000000007"); delay(100); gate.complete(Unit); first.await(); second.await()
        assertEquals(listOf(small, middle, new, large, rec).map { it.hash }, a.remote.log.filter { it.startsWith("begin") }.map { it.removePrefix("begin ") }); assertIs<SyncState.UpToDate>(a.sync.state.value)
    }

    @Test fun `SYNC3-6 when the connection is lost during a file, the changes are safe and the file comes later`() = test {
        val cloud = MemoryRemote(); val a = Dev("tablet", Slow(cloud), this); val b = Dev("phone", Slow(cloud), this); a.note("n"); a.line("n", "x"); val big = a.file("big", 900_000); a.sync.sync(null)
        b.remote.offline = true; assertEquals(SyncState.Offline, b.sync.sync(null).state); assertEquals(setOf("x"), b.lines("n")); assertNull(b.files.path(big.hash)); assertEquals(SyncState.Offline, b.sync.state.value)
        b.remote.offline = false; assertIs<SyncState.UpToDate>(b.sync.sync(null).state); assertNotNull(b.files.path(big.hash))
    }

    @Test fun `SYNC3-6 MERGE-9 what is new in a note is said at once, not after the files`() = test {
        val cloud = MemoryRemote(); val a = Dev("tablet", Slow(cloud), this); val b = Dev("phone", Slow(cloud), this); a.note("n"); a.sync.sync(null); b.sync.sync(null)
        a.line("n", "x"); val big = a.file("big", 900_000); a.sync.sync(null); val gate = CompletableDeferred<Unit>(); b.remote.gates[big.hash] = gate
        b.sync.connected(); b.remote.until("begin ${big.hash}"); withTimeout(20_000) { while (b.notices.isEmpty()) delay(5) }; assertEquals(mapOf("n" to 1), (b.notices.single() as SyncNotice.Added).notes); gate.complete(Unit)
        withTimeout(20_000) { while (b.sync.state.value !is SyncState.UpToDate) delay(5) }; assertEquals(1, b.notices.size)
    }

    @Test fun `SYNC3-10 a file that was deleted for good stays in OneDrive until every device knows, and comes back with what was restored`() = test {
        val cloud = MemoryRemote(); val day = 86_400_000L; val a = Dev("tablet", Slow(cloud), this); val b = Dev("laptop", Slow(cloud), this); val c = Dev("phone", Slow(cloud), this); a.note("n")
        val kept = a.file("kept", 5000); val gone = a.file("gone", 6000); a.sync.sync(null); b.sync.sync(null); c.remote.offline = true; c.sync.sync(null); assertNull(c.files.path(kept.hash))
        for (id in listOf("kept", "gone")) a.store.commit(listOf(nodeDraft(id, Change.Bin(true, now)))); a.sync.sync(null); b.sync.sync(null); c.sync.sync(null)
        // The phone brings one back without internet and without having its file. The tablet deletes both for good.
        now += 1000; c.store.commit(listOf(nodeDraft("kept", Change.Bin(false, now)))); now += 5 * day; a.store.commit(listOf("kept", "gone").map { nodeDraft(it, Change.Purge(a.store.seen)) })
        for (i in 1..20) { now += day; a.sync.sync(null); b.sync.sync(null) }; assertEquals(setOf(kept.hash, gone.hash), hashes(cloud), "The phone does not know it yet")
        // In the app it is gone at once, and the other devices do not need it.
        assertNull(a.store.library.value.all["kept"]?.takeIf { it.exists })
        // The file is not on any device any more, only in OneDrive.
        for (d in listOf(a, b)) File(d.files.path(kept.hash)!!).delete()
        c.remote.offline = false; repeat(2) { now += 700_000; for (d in listOf(c, a, b)) d.sync.sync(null) }
        for (d in listOf(a, b, c)) assertNotNull(d.files.path(kept.hash), "Everybody has what came back"); now += 700_000; for (d in listOf(a, b, c)) d.sync.sync(null); assertEquals(setOf(kept.hash), hashes(cloud), "Now everybody knows")
    }

    @Test fun `SYNC3-10 BIN-3 without a device that is away they go soon, and with one after 30 days at the latest`() = test {
        val cloud = MemoryRemote(); val day = 86_400_000L; val a = Dev("tablet", Slow(cloud), this); val b = Dev("phone", Slow(cloud), this); a.note("n"); a.file("x", 5000); a.sync.sync(null); b.sync.sync(null)
        a.store.commit(listOf(nodeDraft("x", Change.Purge(a.store.seen)))); a.sync.sync(null); b.sync.sync(null); now += 700_000; a.sync.sync(null); assertEquals(emptySet(), hashes(cloud))
        a.file("y", 5001); a.sync.sync(null); a.store.commit(listOf(nodeDraft("y", Change.Purge(a.store.seen)))); a.sync.sync(null)
        now += 29 * day; a.sync.sync(null); assertEquals(1, hashes(cloud).size)
        // The app was closed meanwhile, and still knows since when.
        val again = OneDriveSync(a.store, a.files, a.remote, { true }, this, File(folder, "tmp2").path, { "tablet" }, "1", { now }, { e, _ -> throw e }, limits = SyncDevice.QUIET); now += 2 * day; again.sync(null); assertEquals(emptySet(), hashes(cloud))
        b.sync.sync(null); assertIs<SyncState.UpToDate>(b.sync.state.value)
    }
    private fun hashes(c: MemoryRemote) = c.files.keys.filter { it.startsWith("v1/files/") }.map { it.removePrefix("v1/files/") }.toSet()

    // ---- without Wi-Fi

    @Test fun `DATA3-1 without Wi-Fi nothing large moves before the user agrees, and notes and small pictures go at once`() = test {
        val cloud = MemoryRemote(); val a = Dev("phone", Slow(cloud), this); val b = Dev("laptop", Slow(cloud), this); a.note("n"); a.sync.sync(null); b.sync.sync(null); a.metered.value = true
        val small = a.file("small", 300_000); val rec = a.file("rec", 3_000_000, NodeType.Recording, 60_000); a.line("n", "x")
        val r = a.sync.sync(null); assertEquals(SyncState.WaitingForWifi(3_000_000), r.state); assertEquals(r.state, a.sync.state.value); assertEquals(setOf(small.hash), hashes(cloud))
        val h = a.sync.held.value!!; assertEquals(setOf(rec.hash), h.keys); assertEquals(listOf(Held.Recording), h.up); assertEquals(emptyList(), h.down); assertFalse(h.asked)
        b.sync.sync(null); assertEquals(setOf("x"), b.lines("n"), "Notes do not wait")
        // "Wait for Wi-Fi": it does not ask again, also after a restart, until something new comes.
        a.sync.waitForWifi(h.keys); assertTrue(a.sync.held.value!!.asked); a.sync.sync(null); assertTrue(a.sync.held.value!!.asked); val pdf = a.file("pdf", 2_500_000); a.sync.sync(null); assertFalse(a.sync.held.value!!.asked); assertEquals(5_500_000, a.sync.held.value!!.bytes)
        // Small things still go, although a lot is waiting already.
        val second = a.file("second", 200_000); a.sync.sync(null); assertEquals(setOf(small.hash, second.hash), hashes(cloud))
        // "Now" for one of them.
        a.sync.useMobileData(setOf(pdf.hash)); a.sync.sync(null); assertEquals(setOf(small.hash, second.hash, pdf.hash), hashes(cloud))
        // Wi-Fi is back: the rest follows by itself.
        a.sync.start(); a.metered.value = false; withTimeout(20_000) { while (a.sync.state.value !is SyncState.UpToDate) delay(5) }; assertTrue(rec.hash in hashes(cloud)); assertNull(a.sync.held.value)
    }

    @Test fun `DATA3-1 when the Wi-Fi is lost in the middle of a file, it stops and asks, in both directions`() = test {
        val cloud = MemoryRemote(); val a = Dev("phone", Slow(cloud), this); a.note("n"); val f = a.file("f", 3_000_000); a.remote.gates[f.hash] = CompletableDeferred(); val job = async { a.sync.sync(null) }; a.remote.until("begin ${f.hash}")
        a.metered.value = true; assertEquals(SyncState.WaitingForWifi(3_000_000), job.await().state); assertEquals(emptySet(), hashes(cloud)); assertFalse(a.sync.held.value!!.asked); a.remote.gates.clear(); a.metered.value = false; a.sync.sync(null); assertEquals(setOf(f.hash), hashes(cloud))
        val b = Dev("tablet", Slow(cloud), this); b.remote.gates[f.hash] = CompletableDeferred(); val got = async { b.sync.sync(null) }; b.remote.until("begin ${f.hash}"); b.metered.value = true; got.await(); assertNull(b.files.path(f.hash)); assertEquals(listOf(Held.Pdf), b.sync.held.value!!.down)
        // Agreed: then it goes on, although there is still no Wi-Fi.
        b.remote.gates.clear(); b.sync.useMobileData(b.sync.held.value!!.keys); assertIs<SyncState.UpToDate>(b.sync.sync(null).state); assertNotNull(b.files.path(f.hash)); assertEquals(emptyList(), a.errors + b.errors)
    }

    @Test fun `DATA3-1 SYNC3-6 the first day without Wi-Fi asks before it gets all notes at once`() = test {
        val cloud = MemoryRemote(); val a = Dev("laptop", Slow(cloud), this); a.note("n"); repeat(60) { a.line("n", "l$it") }; a.sync.sync(null)
        val b = Dev("phone", Slow(cloud), this, OneDriveSync.Limits(smallTogether = 500, quietMs = 100_000_000, latestMs = 200_000_000, retryMs = 100_000_000)); b.metered.value = true; assertIs<SyncState.WaitingForWifi>(b.sync.sync(null).state); assertEquals(listOf(Held.Notes), b.sync.held.value!!.down); assertTrue(b.store.library.value.all.isEmpty()); assertEquals(0, b.sync.lastSyncMs.value)
        b.sync.useMobileData(setOf(HeldFiles.NOTES)); assertIs<SyncState.UpToDate>(b.sync.sync(null).state); assertEquals(60, b.lines("n").size)
    }

    @Test fun `DATA3-1 many small files together ask too`() = test {
        val cloud = MemoryRemote(); val a = Dev("phone", Slow(cloud), this); a.note("n"); a.metered.value = true; repeat(6) { a.file("p$it", 1_900_000) }; assertIs<SyncState.WaitingForWifi>(a.sync.sync(null).state); assertEquals(emptySet(), hashes(cloud)); assertEquals(6, a.sync.held.value!!.up.size)
    }
}
