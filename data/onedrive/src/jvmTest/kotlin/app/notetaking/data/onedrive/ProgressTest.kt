package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.data.files.HashedFiles
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.*
import app.notetaking.testkit.stroke
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.*

/** What the user sees while something is on its way, asked at the moment when it really is. */
class ProgressTest {
    private var now = 1_800_000_000_000; private val folder = Files.createTempDirectory("progress").toFile()
    @AfterTest fun clean() { folder.deleteRecursively() }
    /** Notes the state whenever OneDrive is asked for something, and moves files in two halves. */
    private inner class Watched(val cloud: MemoryRemote) : Remote by cloud {
        lateinit var state: () -> SyncState; val seen = ArrayList<Pair<String, SyncState>>(); var before: (String) -> Unit = {}
        override suspend fun write(path: String, bytes: ByteArray, replace: Boolean): Boolean { seen += path to state(); return cloud.write(path, bytes, replace) }
        override suspend fun read(path: String): ByteArray? { seen += path to state(); return cloud.read(path) }
        override suspend fun upload(path: String, file: String, progress: (Long) -> Unit) { before(path); seen += path to state(); val size = File(file).length(); progress(size / 2); seen += path to state(); cloud.upload(path, file, progress); progress(size) }
        override suspend fun download(path: String, file: String, progress: (Long) -> Unit): Boolean { before(path); seen += path to state(); val size = cloud.files[path]?.size ?: 0; progress(size / 2L); seen += path to state(); return cloud.download(path, file, progress) }
        fun texts(start: String) = seen.filter { it.first.startsWith(start) }.map { (it.second as? SyncState.Moving)?.text("Saving to OneDrive…") }
    }
    private fun test(run: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(60_000) { val s = CoroutineScope(coroutineContext + Job()); try { s.run() } finally { s.cancel() } } }
    private fun CoroutineScope.device(name: String, w: Watched, limits: OneDriveSync.Limits = SyncDevice.QUIET): Pair<SyncDevice, HashedFiles> { val files = HashedFiles(File(folder, name), Dispatchers.IO); return SyncDevice(name, w, this, { now }, limits, files).also { w.state = { it.sync.state.value } } to files }
    private fun note(d: SyncDevice, id: Id = "n") = d.d.act(nodeDraft(id, Change.NodeCreate(NodeType.Note, null, id)), Draft(id, "p$id", "p$id", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4))))
    private fun line(d: SyncDevice, y: Int) { now += 1000; d.d.act(Draft("n", "pn", d.d.newId(), Change.ObjectAdd(y.toLong(), stroke(0, y, 40, 5000, y, 40)))) }
    private suspend fun picture(d: SyncDevice, files: HashedFiles, bytes: Int, note: Id = "n"): FileRef { val f = File(folder, "x$bytes").apply { writeBytes(Random(bytes).nextBytes(bytes)) }; val ref = files.add(f.path, "png"); now += 1000; d.d.act(Draft(note, "p$note", d.d.newId(), Change.ObjectAdd(now, Content(image = Image(ref, IntRect(0, 0, 1000, 1000)))))); return ref }

    @Test fun `SYNC-12 sending many changes counts up, and a single stroke stays a short word`() = test {
        val w = Watched(MemoryRemote()); val (d, _) = device("a", w, OneDriveSync.Limits(opsPerFile = 10, quietMs = 100_000_000, latestMs = 200_000_000, retryMs = 100_000_000)); note(d); repeat(33) { line(d, 100 + it * 50) }
        d.sync(); assertEquals(listOf<String?>("Saving to OneDrive… 0 of 4", "Saving to OneDrive… 1 of 4", "Saving to OneDrive… 2 of 4", "Saving to OneDrive… 3 of 4"), w.texts("v1/ops/")); assertIs<SyncState.UpToDate>(d.sync.state.value)
        w.seen.clear(); line(d, 5000); d.sync(); assertEquals(listOf<String?>("Saving to OneDrive…"), w.texts("v1/ops/"))
        // The other device sees how far it is, as before.
        val x = Watched(w.cloud); val (b, _) = device("b", x); b.sync(); assertEquals("Getting notes… 0 of 5", x.texts("v1/ops/a").filterNotNull().first()); assertEquals(d.d.picture(), b.d.picture())
    }

    @Test fun `SYNC-12 pictures and recordings show how many and how many megabytes, in both directions`() = test {
        val w = Watched(MemoryRemote()); val (a, files) = device("a", w); note(a); picture(a, files, 2_000_000); picture(a, files, 6_000_000)
        a.sync(); assertEquals(listOf<String?>("Sending files… 0 of 2, 0 of 8 MB", "Sending files… 0 of 2, 1 of 8 MB", "Sending files… 1 of 2, 2 of 8 MB", "Sending files… 1 of 2, 5 of 8 MB"), w.texts("v1/files/"))
        val x = Watched(w.cloud); val (b, there) = device("b", x); b.sync(); assertEquals(listOf<String?>("Getting files… 0 of 2, 0 of 8 MB", "Getting files… 0 of 2, 1 of 8 MB", "Getting files… 1 of 2, 2 of 8 MB", "Getting files… 1 of 2, 5 of 8 MB"), x.texts("v1/files/")); assertEquals(2, there.all().size)
        // One alone needs no count, but its size.
        w.seen.clear(); w.state = { a.sync.state.value }; picture(a, files, 4_000_000); a.sync(); assertEquals(listOf<String?>("Sending a file… 0 of 4 MB", "Sending a file… 2 of 4 MB"), w.texts("v1/files/"))
    }

    @Test fun `SYNC-12 tidying up in OneDrive is not silent either`() = test {
        val w = Watched(MemoryRemote()); val (d, _) = device("a", w, OneDriveSync.Limits(opsPerFile = 5, filesBeforeSnapshot = 4, quietMs = 100_000_000, latestMs = 200_000_000, retryMs = 100_000_000)); note(d); repeat(30) { line(d, 100 + it * 50) }
        d.sync(); assertTrue("Tidying up OneDrive…" in w.texts("v1/snapshots/"), "${w.texts("v1/snapshots/")}"); assertIs<SyncState.UpToDate>(d.sync.state.value)
    }

    @Test fun `SYNC-2 the pictures of the note on the screen come first, also when it is opened while others are on their way`() = test {
        val w = Watched(MemoryRemote()); val (a, files) = device("a", w); note(a); note(a, "m"); note(a, "k"); val small = List(4) { picture(a, files, 1000 + it) }; val large = picture(a, files, 900_000, "m"); val second = picture(a, files, 800_000, "k"); a.sync()
        val x = Watched(w.cloud); val (b, _) = device("b", x); b.sync.connected(); val order = ArrayList<String>()
        x.before = { p -> order += p.removePrefix("v1/files/"); if (order.size == 3) b.sync.entered("k") }
        b.sync("m"); assertEquals(large.hash, order[0], "The open note goes before smaller ones"); assertEquals(small.map { it.hash }.take(2), order.subList(1, 3)); assertEquals(second.hash, order[3], "Opened meanwhile"); assertEquals(6, order.size)
    }

    @Test fun `REC-5 PDF-1 copying a large file in tells how far it is, up to the end`() = test {
        val f = File(folder, "long").apply { writeBytes(Random(3).nextBytes(3_000_000)) }; val at = ArrayList<Float>(); val ref = HashedFiles(File(folder, "store"), Dispatchers.IO).add(f.path, "m4a") { at += it }
        assertEquals(3_000_000, ref.size); assertEquals(at.sorted(), at); assertEquals(1f, at.last()); assertTrue(at.size > 20 && at.first() < .1f)
    }
}
