package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.data.storage.StoreFiles
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.testkit.stroke
import app.notetaking.testkit.textBox
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.test.*

/** Deleted on one device while another one had new work in it, with three devices, the real sync and the real database. */
class DeletionWatchTest {
    private var now = 1_800_000_000_000; private val folder = Files.createTempDirectory("watch").toFile(); private val open = ArrayList<AutoCloseable>(); private val cloud = MemoryRemote(); private val day = 86_400_000L
    @AfterTest fun clean() { open.forEach { it.close() }; folder.deleteRecursively() }

    private inner class Dev(val name: String, scope: CoroutineScope, tidy: Int = 150) : AutoCloseable {
        private val one = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val two = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val store = StoreFiles(File(folder, name), ::JdbcConnections, one, two) { now }.open().store; val organizer = Organizer(store) { now }; val watch = DeletionWatch(store)
        val sync = OneDriveSync(store, NoFiles(), cloud, { true }, scope, File(folder, "tmp-$name").path, { name }, "1", { now }, { e, _ -> throw e }, limits = OneDriveSync.Limits(filesBeforeSnapshot = tidy, quietMs = 100_000_000, latestMs = 200_000_000, retryMs = 100_000_000))
        init { open += this; scope.launch(start = CoroutineStart.UNDISPATCHED) { store.commits.collect { watch.check(it) } } }
        override fun close() { store.close(); one.close(); two.close() }
        suspend fun sync() { now += 1000; assertIs<SyncState.UpToDate>(sync.sync(null).state); delay(60) }
        suspend fun node(id: Id, type: NodeType, parent: Id? = null) = store.commit(listOf(nodeDraft(id, Change.NodeCreate(type, parent, id))) + if (type == NodeType.Note) listOf(Draft(id, "p-$id", "p-$id", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4)))) else emptyList())
        suspend fun line(note: Id, id: Id, page: Id = "p-$note") { now += 1000; store.commit(listOf(Draft(note, page, id, Change.ObjectAdd(1, stroke(0, 10, 40, 5000, 10, 40))))) }
        suspend fun binPage(note: Id, page: Id) = store.commit(listOf(pageDraft(store.page(page)!!, Change.Bin(true, now, seen = store.seen))))
        suspend fun lines(page: Id) = store.objects(page).filter { it.isShown }.map { it.id }.toSet()
    }
    private fun test(run: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(60_000) { val s = CoroutineScope(Dispatchers.Default + Job()); try { s.run() } finally { s.cancel() } } }
    /** Tablet, laptop and phone with the same folder, lecture and notes. */
    private suspend fun CoroutineScope.three(tidy: Int = 150): Triple<Dev, Dev, Dev> {
        val t = Dev("Tablet", this, tidy); val l = Dev("Laptop", this, tidy); val p = Dev("Phone", this, tidy)
        t.node("Math", NodeType.Folder); t.node("Series", NodeType.Lecture, "Math"); t.node("Taylor", NodeType.Note, "Series"); t.node("Limits", NodeType.Note, "Series"); t.line("Taylor", "old"); t.sync(); l.sync(); p.sync(); return Triple(t, l, p)
    }

    @Test fun `SYNC3-9 BIN-4 only the device with new work asks, and says exactly what is new and who deleted it`() = test {
        val (t, l, p) = three(); val deleted = now + 5000; now = deleted; l.organizer.delete("Taylor"); val at = now; l.sync()
        now += 3600_000; repeat(3) { p.line("Taylor", "new$it") }; p.store.commit(listOf(Draft("Taylor", "p2", "p2", Change.PageCreate("j", PageType.A4, Edits.firstRect(PageType.A4))), Draft("Taylor", "p2", "txt", Change.ObjectAdd(2, textBox(100, 100, "hello"))), Edits.delete(p.store.objects("p-Taylor").first { it.id == "old" }))); val last = now
        p.sync(); val w = p.watch.open.value.single(); assertEquals("Taylor", w.name); assertEquals(l.store.device, w.device); assertEquals(at, w.atMs); assertEquals(last, w.changedMs); assertFalse(w.forGood); assertNull(w.note)
        assertEquals(listOf(0, 1, 3, 1, 0, 0, 1), listOf(w.notes, w.pages, w.strokes, w.texts, w.pictures, w.questions, w.other))
        t.sync(); l.sync(); assertEquals(emptyList(), t.watch.open.value + l.watch.open.value, "The others have nothing new in it")
        // The question survives closing the app.
        val again = DeletionWatch(p.store); again.load(); assertEquals(listOf(w), again.open.value)
        // "Restore" brings it back everywhere, with the new work.
        p.organizer.restore("Taylor"); delay(60); assertEquals(emptyList(), p.watch.open.value); p.sync(); t.sync(); l.sync(); for (d in listOf(t, l, p)) { assertFalse(d.store.library.value.all["Taylor"]!!.isBinned); assertEquals(setOf("new0", "new1", "new2"), d.lines("p-Taylor")) }
    }

    @Test fun `SYNC3-9 without new work nobody is asked, also when it was changed here before`() = test {
        val (t, l, p) = three(); p.line("Taylor", "known"); p.sync(); l.sync(); t.sync(); l.organizer.delete("Taylor"); l.sync()
        // Something new, but somewhere else.
        p.line("Limits", "elsewhere"); p.sync(); t.sync(); assertEquals(emptyList(), p.watch.open.value + t.watch.open.value); assertTrue(p.store.library.value.all["Taylor"]!!.isBinned)
    }

    @Test fun `SYNC3-9 work that was sent already, but that the deleting device had not got, counts too`() = test {
        val (t, l, p) = three(); p.line("Taylor", "sent"); p.sync(); now += 60_000; l.organizer.delete("Taylor"); l.sync(); p.sync(); assertEquals(1, p.watch.open.value.single().strokes); t.sync(); assertEquals(emptyList(), t.watch.open.value)
    }

    @Test fun `SYNC3-9 a folder is one question with everything in it, and a page is one too`() = test {
        val (_, l, p) = three(); l.organizer.delete("Taylor"); l.organizer.delete("Math"); l.sync(); p.line("Taylor", "x"); p.node("New", NodeType.Note, "Series"); p.sync()
        val w = p.watch.open.value.single(); assertEquals("Math", w.id); assertEquals(listOf(1, 1, 1), listOf(w.notes, w.pages, w.strokes))
        p.watch.done(setOf("Math")); assertEquals(emptyList(), p.watch.open.value); assertTrue(p.store.library.value.all["Math"]!!.isBinned, "Keep deleted: it stays in the bin, with the new work")
        p.organizer.restore("Taylor"); p.sync(); l.sync(); l.store.commit(listOf(Draft("Taylor", "p2", "p2", Change.PageCreate("j", PageType.A4, Edits.firstRect(PageType.A4))))); l.sync(); p.sync()
        l.binPage("Taylor", "p-Taylor"); l.sync(); p.line("Taylor", "y"); p.line("Taylor", "z", "p2"); p.sync(); val page = p.watch.open.value.single(); assertEquals("p-Taylor", page.id); assertEquals("Taylor", page.note); assertEquals(1, page.strokes)
    }

    @Test fun `SYNC3-9 BIN-5 after 40 days without the phone it comes back into the bin and asks`() = test {
        val (t, l, p) = three(tidy = 3); l.organizer.delete("Taylor"); l.organizer.delete("Limits"); l.sync(); t.sync(); p.line("Taylor", "late")
        now += 31 * day; val gone = now; l.store.commit(listOf("Taylor", "Limits").map { nodeDraft(it, Change.Purge(l.store.seen)) }); repeat(9) { now += day; l.node("n$it", NodeType.Note); l.sync(); t.sync() }
        assertNull(l.store.library.value.all["Taylor"]?.takeIf { it.exists }); p.sync(); val w = p.watch.open.value.single(); assertEquals("Taylor", w.id); assertTrue(w.forGood); assertEquals(1, w.strokes, "Only what is really new, not everything that came back"); assertEquals(0, w.pages); assertEquals(gone, w.atMs)
        t.sync(); l.sync(); for (d in listOf(t, l, p)) { assertTrue(d.store.library.value.all["Taylor"]!!.isBinned); assertEquals(setOf("old", "late"), d.lines("p-Taylor")); assertNull(d.store.library.value.all["Limits"]?.takeIf { it.exists }, "Without new work nothing comes back") }
    }

    @Test fun `SYNC3-9 an answer is no new work, but new questions are`() = test {
        val (_, l, p) = three(); fun item(id: Id) = Draft("Series", "", id, ItemCreate("i", 1, "topic", ItemContent(question = "Q"), now))
        p.store.commit(listOf(Draft("Series", "", "i", ImportCreate("a.zip", now, 1)), item("q1"))); p.sync(); l.sync(); l.organizer.delete("Series"); l.sync()
        p.store.commit(listOf(Draft("Series", "", "q1", AnswerAdd("a1", now, 0, 1)))); p.sync(); assertEquals(emptyList(), p.watch.open.value)
        l.organizer.restore("Series"); l.sync(); p.sync(); l.organizer.delete("Series"); l.sync(); p.store.commit(listOf(item("q2"))); p.sync(); assertEquals(1, p.watch.open.value.single().questions)
    }

    @Test fun `SYNC3-9 when it was restored on another device meanwhile, the question goes away`() = test {
        val (t, l, p) = three(); l.organizer.delete("Taylor"); l.sync(); p.line("Taylor", "x"); p.sync(); assertEquals(1, p.watch.open.value.size); t.sync(); t.organizer.restore("Taylor"); t.sync(); p.sync(); assertEquals(emptyList(), p.watch.open.value)
    }

    @Test fun `SYNC3-9 a deletion from an older version of the app asks about what is newer than it`() = test {
        val (_, l, p) = three(); l.store.commit(listOf(nodeDraft("Taylor", Change.Bin(true, now)))); l.sync(); now += 60_000; p.line("Taylor", "x"); p.sync(); assertEquals(1, p.watch.open.value.single().strokes)
    }
}
