package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.data.files.HashedFiles
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.data.storage.StoreFiles
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.testkit.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.stream.IntStream
import kotlin.random.Random
import kotlin.test.*

/** The daily backup in OneDrive, and going back to one with three devices. */
class BackupTest {
    // ---- every state comes back exactly

    /** Everything that a backup promises, by ID. */
    private fun content(d: SimDevice): Map<String, String> = buildMap {
        for (n in d.nodes()) {
            put(n.id, "${n.type} '${n.name}' in ${n.parent?.takeIf { d.t.node(it)?.exists == true }} ${n.color} ${n.prompt} binned=${n.isBinned} ${n.text.sorted.firstOrNull()?.value?.text} subject=${n.isSubject} ${n.limit} ${n.quizPrompt} ${n.morePrompt} ${(0..2).map { n.promptFile(it) }} queued=${n.isQueued} place=${n.order} resets=${n.resets.values.filter { !it.value.undone }.map { it.value.id }.sorted()}")
            if (n.type == NodeType.Note) for (p in d.t.pagesOf(n.id).filter { it.exists }) put(p.id, if (p.isShown) d.page(p) else "in the bin")
        }
        val m = d.t as app.notetaking.domain.merge.MemoryTables
        for (i in m.items.values.filter { it.exists }) put(i.id, "${i.made!!.value} binned=${i.isBinned}"); for (i in m.imports.values.filter { it.exists }) put(i.id, "${i.made!!.value} binned=${i.isBinned}")
        for (a in m.answers.values.filter { it.exists }) put(a.id, "answer"); put("goal", "${m.goal()?.value?.minutes ?: StudyGoal.DEFAULT}")
    }

    private fun check(what: String, was: Map<String, String>, before: Map<String, NodeState>, d: SimDevice) {
        val now = content(d)
        for ((id, x) in was) {
            // A place by hand cannot be taken away again, only changed. Then the folder stays where the user put it.
            fun String.plain() = if ("place=null" in x) replace(Regex(" place=\\S+"), " place=null") else this
            assertEquals(x, now[id]?.plain(), "$what: $id")
        }
        val all = d.nodes().associateBy { it.id }
        for (n in all.values) if (n.id !in before) { var at: NodeState? = n; while (at != null && !at.isBinned) at = all[at.parent]; assertNotNull(at, "$what: ${n.id} is new and should be in the bin") }
    }
    private fun copy(d: SimDevice) = SimDevice("old", { 0 }).also { it.receive((d.t as app.notetaking.domain.merge.MemoryTables).log.values.toList()); (it.t as app.notetaking.domain.merge.MemoryTables).receivedAll(d.seen) }

    @Test fun `BACK-7 BACK-8 going back to any state brings everything back exactly, and going forward again too`() {
        val bad = java.util.concurrent.ConcurrentSkipListMap<Int, Throwable>(); val runs = 1500 * System.getProperty("stress", "1").toInt()
        (System.getenv("SEED")?.toInt()?.let { IntStream.of(it) } ?: IntStream.range(0, runs)).parallel().forEach { seed -> try { runBlocking {
            val rnd = Random(seed); var time = 1_800_000_000_000; val d = SimDevice("d", { time }); val user = RandomUser(d, rnd); fun work(n: Int) = repeat(n) { time += 1000; if (rnd.nextInt(3) == 0) user.outside() else user.inside() }
            work(rnd.nextInt(3, 50)); val then = copy(d); val was = content(d); val nodes = d.nodes().associateBy { it.id }
            work(rnd.nextInt(1, 50)); val later = copy(d); val wasLater = content(d); val nodesLater = d.nodes().associateBy { it.id }
            time += 5000; val r = Restorer(MemoryStore(d), { time }); r.restore(MemoryStore(then)); check("seed $seed, back", was, nodes, d)
            // Another device that gets the same changes is the same.
            val e = SimDevice("e", { time }); e.receive(d.made.shuffled(rnd)); assertEquals(d.picture(), e.picture(), "seed $seed: another device")
time += 5000; r.restore(MemoryStore(later)); check("seed $seed, forward", wasLater, nodesLater, d)
        } } catch (e: Throwable) { bad[seed] = e } }
        if (bad.isNotEmpty()) throw AssertionError("${bad.size} of $runs failed, for example ${bad.firstEntry().value}", bad.firstEntry().value)
    }

    // ---- with three devices, the real database and the real sync

    private var now = 1_800_000_000_000L; private val folder = Files.createTempDirectory("backup").toFile(); private val open = ArrayList<AutoCloseable>(); private val cloud = MemoryRemote(); private val day = 86_400_000L
    @AfterTest fun clean() { open.forEach { it.close() }; folder.deleteRecursively() }
    private inner class Dev(val name: String, scope: CoroutineScope, remote: Remote = cloud) : AutoCloseable {
        private val one = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val two = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val home = StoreFiles(File(folder, name), ::JdbcConnections, one, two) { now }
        val store = home.open().store; val files = HashedFiles(File(folder, "$name-files"), Dispatchers.IO); val organizer = Organizer(store) { now }; val metered = kotlinx.coroutines.flow.MutableStateFlow(false); val errors = ArrayList<Throwable>()
        val sync = OneDriveSync(store, files, remote, { true }, scope, File(folder, "tmp-$name").path, { name }, "1", { now }, { e, _ -> errors += e }, limits = OneDriveSync.Limits(filesBeforeSnapshot = 4, quietMs = 100_000_000, latestMs = 200_000_000, retryMs = 100_000_000), metered = metered)
        val keeper = BackupKeeper(store, remote, { name }, "1", { now }, { ((now - 4 * 3_600_000) / day).toInt() }, home::temporary, { sync.sync(null).state is SyncState.UpToDate }, perPart = 7).also { sync.backups = it }
        init { open += this; scope.launch(start = CoroutineStart.UNDISPATCHED) { store.commits.collect { keeper.restorer.check(it) } } }
        override fun close() { store.close(); one.close(); two.close() }
        suspend fun sync() { now += 1000; assertIs<SyncState.UpToDate>(sync.sync(null).state); delay(60); assertEquals(emptyList(), errors) }
        suspend fun note(id: Id, parent: Id? = null) { now += 1000; store.commit(listOf(nodeDraft(id, Change.NodeCreate(NodeType.Note, parent, id)), Draft(id, "p-$id", "p-$id", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4))))) }
        suspend fun line(note: Id, id: Id) { now += 1000; store.commit(listOf(Draft(note, "p-$note", id, Change.ObjectAdd(1, stroke(0, 10, 40, 5000, 10, 40))))) }
        suspend fun delete(note: Id, id: Id) { now += 1000; store.commit(listOf(Edits.delete(store.objects("p-$note").first { it.id == id }))) }
        suspend fun lines(note: Id) = store.objects("p-$note").filter { it.isShown }.map { it.id }.toSet()
        fun shown() = store.library.value.all.values.filter { store.library.value[it.id] != null }.map { it.name }.toSet()
    }
    private fun test(run: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(60_000) { val s = CoroutineScope(Dispatchers.Default + Job()); try { s.run() } finally { s.cancel() } } }
    private fun lists() = cloud.files.keys.filter { it.startsWith("v1/backups/") && it.endsWith(".json") }

    @Test fun `BACK-7 BACK-8 restoring with three devices ends the same everywhere, and old changes of one that was offline do not undo it`() = test {
        val t = Dev("Tablet", this); val l = Dev("Laptop", this); val p = Dev("Phone", this); t.note("a"); t.note("b"); t.line("a", "a1"); t.line("a", "a2"); t.line("b", "b1"); for (d in listOf(t, l, p)) d.sync(); t.keeper.daily(); assertEquals(1, lists().size)
        // The phone goes offline and changes things. The others go on, and then the laptop restores.
        p.delete("a", "a1"); now += 1000; p.store.commit(listOf(nodeDraft("b", Change.NodeName("older name")))); p.organizer.delete("b"); p.line("a", "fromPhone"); p.note("newOnPhone")
        t.delete("a", "a2"); t.note("later"); l.sync(); t.sync(); l.sync(); assertEquals(setOf("a1"), l.lines("a")); now += day
        val steps = ArrayList<String>(); val saved = l.keeper.restore(l.keeper.list().last().id) { s, _ -> if (steps.lastOrNull() != s) steps += s }; assertTrue(steps.size >= 4, "$steps")
        t.sync(); assertEquals(setOf("a1", "a2"), t.lines("a")); assertEquals(setOf("a", "b"), t.shown()); assertTrue(t.store.library.value.all["later"]!!.isBinned)
        // The phone is back. What it had deleted and renamed before the restoring does not count, its new work stays.
        now += day; p.sync(); l.sync(); delay(100); l.sync(); t.sync(); p.sync(); for (d in listOf(t, l, p)) { assertEquals(setOf("a1", "a2", "fromPhone"), d.lines("a"), d.name); assertEquals(setOf("a", "b", "newOnPhone"), d.shown(), d.name) }
        // What the phone deletes from now on counts as always.
        p.delete("a", "a1"); p.sync(); l.sync(); t.sync(); assertEquals(setOf("a2", "fromPhone"), l.lines("a")); assertEquals(l.lines("a"), t.lines("a"))
        // Taking the restoring back.
        assertTrue(l.keeper.list().any { it.id == saved && it.beforeRestore }); l.keeper.restore(saved) { _, _ -> }; assertEquals(setOf("a1"), l.lines("a")); assertTrue("later" in l.shown())
    }

    @Test fun `BACK-1 BACK-2 BACK-9 one backup a day for all devices, and the oldest is always about a week old`() = test {
        val t = Dev("Tablet", this); val l = Dev("Laptop", this); t.note("a"); t.sync(); now = now / day * day + 5 * 3_600_000; val first = now
        for (d in 0 until 40) { now = first + d * day; t.line("a", "x$d"); t.sync(); l.sync(); t.keeper.daily(); l.keeper.daily(); t.keeper.daily()
            val ages = t.keeper.list().map { ((now - it.atMs) / day).toInt() }; assertEquals(0, ages.first()); if (d >= 1) assertEquals(1, ages[1]); assertTrue(ages.size <= 4, "$ages"); if (d >= 14) assertTrue(ages.last() in 7..13, "Day $d: $ages")
            assertEquals(lists().size, ages.size); val parts = cloud.files.keys.filter { it.startsWith("v1/backups/") && it.endsWith(".bin") }.map { it.substringBeforeLast('-') }.toSet(); assertEquals(lists().map { it.removeSuffix(".json") }.toSet(), parts, "Nothing is left over") }
        // At 3:00 at night it is still the day before.
        now = first + 40 * day - 2 * 3_600_000; val n = lists().size; t.keeper.daily(); assertEquals(n, lists().size)
        // By itself after an automatic sync, but not without Wi-Fi.
        now = first + 41 * day; t.metered.value = true; t.sync.connected(); withTimeout(10_000) { while (t.sync.state.value !is SyncState.UpToDate) delay(5) }; delay(100); assertTrue(t.keeper.list().none { it.atMs > now - 3_600_000 }); t.metered.value = false; t.sync.connected(); withTimeout(10_000) { while (t.keeper.list().none { it.atMs > now - 3_600_000 }) delay(20) }
    }

    @Test fun `BACK-3 BACK-4 a file that a backup needs stays, although it was deleted for good, and comes back with it`() = test {
        val t = Dev("Tablet", this); val l = Dev("Laptop", this); val f = File(folder, "x").apply { writeBytes(Random(1).nextBytes(4000)) }; val ref = t.files.add(f.path, "pdf"); t.store.commit(listOf(nodeDraft("pdf", Change.NodeCreate(NodeType.Pdf, null, "Slides", file = ref)))); t.note("a"); t.sync(); l.sync(); t.keeper.daily()
        now += 1000; t.store.commit(listOf(nodeDraft("pdf", Change.Purge(t.store.seen)))); t.sync(); l.sync(); now += 700_000; t.sync(); l.sync(); assertTrue("v1/files/${ref.hash}" in cloud.files, "The backup needs it")
        for (d in listOf(t, l)) File(d.files.path(ref.hash)!!).delete(); l.keeper.restore(l.keeper.list().last().id) { _, _ -> }; t.sync(); for (d in listOf(l, t)) { assertTrue("Slides" in d.shown(), d.name); assertNotNull(d.files.path(ref.hash), d.name) }
        // When no backup needs it any more, it goes.
        t.store.commit(listOf(nodeDraft("pdf", Change.Purge(t.store.seen)))); repeat(30) { now += day; t.line("a", "y$it"); t.sync(); l.sync(); t.keeper.daily() }; now += 700_000; t.sync(); assertTrue("v1/files/${ref.hash}" !in cloud.files)
        // A list that cannot be read: then nothing is deleted.
        cloud.files[lists().first()] = byteArrayOf(1, 2); assertNull(t.keeper.files())
    }

    @Test fun `BACK-6 BACK-7 a damaged backup or a lost connection changes nothing, and there is no key in a backup`() = test {
        val t = Dev("Tablet", this); t.note("a"); repeat(30) { t.line("a", "x$it") }; t.sync(); t.keeper.daily(); t.note("b"); t.sync(); val id = t.keeper.list().single().id; val before = t.store.seen
        val part = cloud.files.keys.last { it.startsWith("v1/backups/") && it.endsWith(".bin") }; val good = cloud.files[part]!!; cloud.files[part] = good.copyOf(good.size / 2)
        assertTrue("damaged" in assertFailsWith<app.notetaking.application.errors.ExpectedProblem> { t.keeper.restore(id) { _, _ -> } }.userMessage); assertEquals(before.devices.values.sumOf { it.size }, t.store.seen.devices.values.sumOf { it.size }); assertTrue("b" in t.shown()); cloud.files[part] = good
        var count = 0; cloud.fail = { ++count > 40 }; assertFailsWith<app.notetaking.application.errors.ExpectedProblem> { t.keeper.restore(id) { _, _ -> } }; cloud.fail = { false }; assertTrue("b" in t.shown())
        t.keeper.restore(id) { _, _ -> }; assertEquals(setOf("a"), t.shown()); assertEquals(30, t.lines("a").size)
        // Settings and keys are not changes, so they are never in the operations.
        t.store.setSetting("secret", "invented-key-0a1b"); now += day; t.keeper.daily(); for ((k, v) in cloud.files) if (k.startsWith("v1/backups/")) { val text = if (k.endsWith(".bin")) OpFiles.unpack(v).toString() else v.decodeToString(); assertFalse("invented-key" in text, k) }
    }
}
