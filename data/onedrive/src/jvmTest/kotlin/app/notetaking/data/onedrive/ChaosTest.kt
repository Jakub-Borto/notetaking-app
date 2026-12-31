package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.data.files.HashedFiles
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
import java.util.stream.IntStream
import kotlin.random.Random
import kotlin.test.*

/**
 * Things nobody should do, with the real database, the real files and the real sync: old copies of the app folder are put
 * back, the folder is copied and both copies are used, OneDrive is emptied or damaged, devices disappear.
 *
 * What must hold: whatever is on a device in use or was reported as "Up to date" is on every device in the end,
 * unless the user deleted it.
 */
class ChaosTest {
    private inner class Pc(val home: File, val cloud: MemoryRemote, val scope: CoroutineScope, val time: () -> Long, val limits: OneDriveSync.Limits) {
        val one = Executors.newSingleThreadExecutor { r -> Thread(r).apply { isDaemon = true } }.asCoroutineDispatcher(); val two = Executors.newSingleThreadExecutor { r -> Thread(r).apply { isDaemon = true } }.asCoroutineDispatcher()
        val store = StoreFiles(File(home, "notes"), ::JdbcConnections, one, two, time).open().also { assertNull(it.recovery) }.store; val files = HashedFiles(File(home, "files"), Dispatchers.IO); val errors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val sync = OneDriveSync(store, files, cloud, { true }, scope, File(home, "tmp").path, { home.name }, "1", time, { e, _ -> errors += e }, limits = limits)
        fun close() { store.close(); one.close(); two.close() }
        suspend fun notes() = store.library.value.all.values.filter { it.type == NodeType.Note }
        suspend fun strokes() = notes().flatMap { store.pages(it.id) }.flatMap { store.objects(it.id) }.filter { it.isShown }
        suspend fun picture() = store.library.value.all.values.sortedBy { it.id }.joinToString("\n") { "${it.id} ${it.name} in ${it.parent} ${it.isBinned} ${it.file?.hash?.take(6)}" } + "\n" + strokes().sortedBy { it.id }.joinToString("\n") { "${it.page}/${it.id} ${it.transform} ${it.text.sorted.map { t -> t.value.text }}" }
    }

    private fun chaos(seed: Int, off: Set<Int>, trace: Boolean = false, println: (String) -> Unit = ::println) = runBlocking {
        val rnd = Random(seed); val root = Files.createTempDirectory("chaos").toFile(); val scope = CoroutineScope(Dispatchers.Default + Job())
        val luck = Random(seed + 1); var time = 1_800_000_000_000; var trouble = 0; var ids = 0; val cloud = MemoryRemote(fail = { trouble > 0 && luck.nextInt(trouble) == 0 })
        val limits = OneDriveSync.Limits(opsPerFile = rnd.nextInt(2, 40), filesBeforeSnapshot = rnd.nextInt(2, 14), quietMs = 1_000_000_000, latestMs = 1_000_000_000, retryMs = 1_000_000_000)
        val history = ArrayList<String>()
        val pcs = ArrayList<Pc>(); val copies = ArrayList<File>(); val deleted = HashSet<Id>(); val safe = HashSet<Id>(); val trash = HashSet<Id>()
        /** What was damaged in OneDrive and not repaired yet. */ val spoiled = HashMap<String, ByteArray>()
        fun log(s: String) { if (trace) println(s) }
        fun open(home: File) = Pc(home, cloud, scope, { time }, limits)
        suspend fun act(p: Pc) {
            time += rnd.nextLong(1, 60_000); val note = p.notes().filter { it.exists && it.id !in trash }.randomOrNull(rnd)
            when (rnd.nextInt(14)) {
                0 -> { val n = "n${ids++}"; p.store.commit(listOf(nodeDraft(n, Change.NodeCreate(NodeType.Note, p.store.library.value.all.values.filter { it.type == NodeType.Folder }.randomOrNull(rnd)?.id, "Note $n")), Draft(n, "p$n", "p$n", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4))))) }
                1 -> p.store.commit(listOf(nodeDraft("f${ids++}", Change.NodeCreate(NodeType.Folder, null, "Folder"))))
                2 -> note?.let { p.store.commit(listOf(nodeDraft(it.id, Change.Bin(!it.isBinned, time)))) }
                3 -> note?.let { p.store.commit(listOf(nodeDraft(it.id, Change.NodeName("name ${ids++}")))) }
                4 -> { val f = File(root, "source").apply { writeBytes(rnd.nextBytes(rnd.nextInt(10, 5000))) }; val r = p.files.add(f.path, "pdf"); p.store.commit(listOf(nodeDraft("pdf${ids++}", Change.NodeCreate(NodeType.Pdf, null, "File", file = r)))) }
                5 -> p.strokes().filter { it.content?.text == null }.randomOrNull(rnd)?.let { deleted += it.id; p.store.commit(listOf(Edits.delete(it))) }
                6 -> { // something that is deleted for good
                    val n = "t${ids++}"; trash += n; p.store.commit(listOf(nodeDraft(n, Change.NodeCreate(NodeType.Note, null, "Trash")), Draft(n, "p$n", "p$n", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4)))))
                    p.store.commit(List(rnd.nextInt(1, 6)) { val o = "x${ids++}"; deleted += o; Draft(n, "p$n", o, Change.ObjectAdd(1, stroke(0, 10, 40, 5000, 10, 40))) }); if (!p.store.seen.hasGaps) p.store.commit(listOf(nodeDraft(n, Change.Purge(p.store.seen))))
                }
                7 -> note?.let { n -> p.store.pages(n.id).firstOrNull()?.let { g -> val t = p.store.objects(g.id).firstOrNull { it.content?.text != null }; p.store.commit(listOf(if (t == null) Draft(n.id, g.id, "s${ids++}", Change.ObjectAdd(1, textBox(10, 10, "text"))) else objectDraft(t, Change.TextSet(RichText("text ${ids++}"), t.text.versions.keys.toList())))) } }
                else -> note?.let { n -> p.store.pages(n.id).firstOrNull()?.let { g -> p.store.commit(List(rnd.nextInt(1, 5)) { Draft(n.id, g.id, "s${ids++}", Change.ObjectAdd(it.toLong(), stroke(0, 10 * it, 40, 5000, 10, 40))) }) } }
            }
        }
        suspend fun sync(p: Pc) {
            val own = p.store.ownOps(1, 1_000_000).filter { it.change is Change.ObjectAdd }.map { it.target }
            val r = p.sync.sync(null); p.errors.firstOrNull()?.let { throw AssertionError("An error window: $it", it) }; log("  ${p.home.name} synced: ${r.state}")
            if (trace) for ((k, v) in cloud.files.toMap()) if (k.endsWith(".bin") && history.none { it.startsWith("$k ") }) history += "$k by ${p.home.name}: " + OpFiles.unpack(v)?.joinToString { "${it.id.device.take(4)}:${it.id.seq}=${it.target}/${it.kind}" + ((it.change as? Change.TextSet)?.let { t -> "'${t.text.text}' for ${t.replaces.map { x -> x.toString().drop(12) }}" } ?: "") }
            if (trace) log("    is ${p.store.device.take(4)}, was ${p.store.former().map { it.take(4) }}, sent ${p.store.sent()}, has ${p.store.seen.devices.map { "${it.key.take(4)} ${it.value}" }}")
            // Something in OneDrive that was damaged and that nobody has read since looks as if it were there. When its device
            // disappears too, no copy is left. The others say then that something is missing.
            val lost = spoiled.filter { (k, b) -> cloud.files[k] === b }.keys; val gone = lost.mapNotNull { k -> OpFiles.range(k.substringAfterLast('/'))?.takeIf { k.startsWith("v1/ops/${p.store.device}/") } }
            if (r.state is SyncState.UpToDate) safe += if (gone.isEmpty()) own else own - p.store.ownOps(1, 1_000_000).filter { o -> gone.any { (a, b) -> o.id.seq in a..b } }.map { it.target }.toSet()
        }
        try {
            repeat(rnd.nextInt(1, 4)) { pcs += open(File(root, "pc$it")) }
            var names = pcs.size
            repeat(rnd.nextInt(8, 45)) { step ->
                trouble = listOf(0, 0, 4, 20, 80).random(rnd); time += rnd.nextLong(1, 7_000_000); val i = rnd.nextInt(pcs.size); val p = pcs[i]
                when (val what = rnd.nextInt(26).let { if (it in off) 20 else it }) {
                    0, 1 -> { log("$step copy of ${p.home.name}"); p.close(); val c = File(root, "copy${names++}"); p.home.copyRecursively(c); copies += c; pcs[i] = open(p.home) }
                    2, 3 -> copies.randomOrNull(rnd)?.let { c -> log("$step ${p.home.name} gets the old ${c.name}"); p.close(); p.home.deleteRecursively(); c.copyRecursively(p.home); pcs[i] = open(p.home) }
                    4 -> copies.randomOrNull(rnd)?.let { c -> if (pcs.size < 5) { val h = File(root, "twin${names++}"); log("$step ${h.name} starts from ${c.name}"); c.copyRecursively(h); pcs += open(h) } }
                    5 -> { log("$step ${p.home.name} is new"); p.close(); pcs[i] = open(File(root, "pc${names++}")) }
                    6 -> if (rnd.nextInt(3) == 0) { log("$step OneDrive is emptied"); synchronized(cloud.files) { cloud.files.clear() }; safe.clear() }
                    7 -> synchronized(cloud.files) { cloud.files.keys.toList().randomOrNull(rnd)?.let { k -> log("$step $k is gone from OneDrive"); cloud.files.remove(k); safe.clear() } }
                    8 -> synchronized(cloud.files) { cloud.files.keys.filter { "/devices/" !in it && !it.endsWith(".json") }.randomOrNull(rnd)?.let { k -> log("$step $k is damaged"); val b = cloud.files[k]!!; cloud.files[k] = if (rnd.nextBoolean()) b.copyOf(b.size / 2) else b.copyOf().also { x -> x[x.size / 2] = (x[x.size / 2] + 1).toByte() }; spoiled[k] = cloud.files[k]!!; safe.clear() } }
                    9, 10 -> { log("$step ${p.home.name} closes and opens"); p.close(); pcs[i] = open(p.home) }
                    11, 12, 13 -> pcs.filter { it !== p }.randomOrNull(rnd)?.let { o -> // quick sync of one note. It waits until OneDrive was asked once, see awaitFirstLook
                        p.notes().filter { n -> o.store.library.value.all[n.id] != null }.randomOrNull(rnd)?.let { n -> log("$step quick sync ${p.home.name} -> ${o.home.name}"); if (p.store.device != o.store.device && p.sync.knowsItself && o.sync.knowsItself) o.store.merge(p.store.noteOps(n.id, o.store.seen).filter { it.id !in o.store.seen }) } }
                    else -> { log("$step ${p.home.name} works ($what)"); repeat(rnd.nextInt(6)) { act(p) }; if (rnd.nextInt(3) > 0) sync(p) }
                }
            }
            trouble = 0
            val want = safe + pcs.flatMap { p -> p.strokes().map { it.id } } - deleted; val files = pcs.flatMap { it.store.usedFiles().keys.filter { h -> it.files.path(h) != null } }.toSet()
            log("end")
            repeat(7) { time += 660_000; for (p in pcs) sync(p) }
            val new = open(File(root, "last")); pcs += new; repeat(2) { sync(new) }
            // It is the first one that reads everything, and may have found damage that only the others can repair.
            repeat(3) { time += 660_000; for (p in pcs) sync(p) }
            if (trace) { history.forEach(println); for (p in pcs) println("${p.home.name} texts ${p.strokes().filter { it.content?.text != null }.map { o -> o.id to o.text.versions.map { "${it.key.device.take(4)}:${it.key.seq} ${it.value.value.text}" } }}"); for (p in pcs) println("${p.home.name} lacks ${want - p.strokes().map { it.id }.toSet()}") }
            for (p in pcs) { val lost = want - p.strokes().map { it.id }.toSet(); assertTrue(lost.isEmpty(), "Seed $seed: ${p.home.name} lost ${lost.size} of ${want.size}, for example ${lost.firstOrNull()}") }
            for (p in pcs) assertEquals(pcs[0].picture(), p.picture(), "Seed $seed: ${p.home.name} differs from ${pcs[0].home.name}")
            for (p in pcs) for (h in files) assertNotNull(p.files.path(h), "Seed $seed: ${p.home.name} misses a file")
            // Without old copies and damage, nobody needs another name.
            if ((0..8).all { it in off }) for (p in pcs) assertTrue(p.store.former().isEmpty(), "Seed $seed: ${p.home.name} took a new name for nothing")
            // Something can only be missing for good when a device disappeared and its files in OneDrive too. Then the app says so.
            for (p in pcs) { val s = p.sync.sync(null).state; if (s !is SyncState.UpToDate) { val why = p.sync.problem.value!!.text; assertTrue("missing in OneDrive" in why, "Seed $seed: $s") } }
        } finally { scope.cancel(); pcs.forEach { it.close() }; root.deleteRecursively() }
    }

    /** Found by the random test with -Pstress=8: both said "Up to date", and each lacked what the other one had. [spoil]: what happens to OneDrive meanwhile. [known]: the copy was made after a first sync. [twin]: the old copy is used in another folder. */
    private fun oldCopy(known: Boolean = false, twin: Boolean = false, spoil: (MemoryRemote, String) -> Unit) = runBlocking {
        val root = Files.createTempDirectory("chaos").toFile(); val scope = CoroutineScope(Dispatchers.Default + Job()); var time = 1_800_000_000_000; val cloud = MemoryRemote(fail = { false }); val pcs = ArrayList<Pc>()
        val limits = OneDriveSync.Limits(opsPerFile = 4, filesBeforeSnapshot = 1, quietMs = 1_000_000_000, latestMs = 1_000_000_000, retryMs = 1_000_000_000); fun open(name: String) = Pc(File(root, name), cloud, scope, { time }, limits).also { pcs += it }
        suspend fun write(p: Pc, n: String) { time += 1000; p.store.commit(listOf(nodeDraft(n, Change.NodeCreate(NodeType.Note, null, "Note $n")), Draft(n, "p$n", "p$n", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4))), Draft(n, "p$n", "s$n", Change.ObjectAdd(1, stroke(0, 10, 40, 5000, 10, 40))))) }
        try {
            val zero = open("a"); write(zero, "zero"); if (known) zero.sync.sync(null); zero.close(); File(root, "a").copyRecursively(File(root, "old")); val a = open("a"); val b = open("b"); val name = a.store.device
            write(a, "first"); assertIs<SyncState.UpToDate>(a.sync.sync(null).state); b.sync.sync(null); a.close()
            // The old copy is put back, and the next change gets the numbers of the first one.
            File(root, "a").deleteRecursively(); File(root, "old").copyRecursively(File(root, "a")); spoil(cloud, name); var again = open("a"); assertEquals(name, again.store.device); write(again, "second")
            if (twin) { again.close(); File(root, "a").copyRecursively(File(root, "twin")); again = open("twin"); assertNotEquals(name, again.store.device) }
            repeat(4) { time += 660_000; again.sync.sync(null); b.sync.sync(null) }
            for (p in listOf(again, b)) assertEquals(setOf("szero", "sfirst", "ssecond"), p.strokes().map { it.id }.toSet(), p.home.name)
        } finally { scope.cancel(); pcs.drop(1).forEach { try { it.close() } catch (e: IllegalStateException) { /* closed already */ } }; root.deleteRecursively() }
    }
    @Test fun `SYNC-10 SYNC-11 an old copy is noticed, also when its changes are gone from OneDrive`() = oldCopy { cloud, name -> cloud.files.keys.removeAll { it.startsWith("v1/ops/$name/") || "/snapshots/" in it } }
    @Test fun `SYNC-10 SYNC-11 an old copy is noticed, also when OneDrive was emptied`() = oldCopy(known = true) { cloud, _ -> cloud.files.clear() }
    @Test fun `SYNC-10 SYNC-11 an old copy that was never synced is noticed in another folder`() = oldCopy(twin = true) { _, _ -> }
    @Test fun `SYNC-10 SYNC-11 an old copy is noticed, also when its changes are damaged and its report is gone`() = oldCopy { cloud, name -> cloud.files.keys.removeAll { it == "v1/devices/$name.json" }; for (k in cloud.files.keys.filter { it.endsWith(".bin") }) cloud.files[k] = cloud.files[k]!!.let { it.copyOf(it.size / 2) } }

    /** Kinds of trouble, tried alone and together: a failure then says what it needs. The numbers are those in [chaos]. */
    private val kinds = mapOf(
        "ordinary use" to (0..8).toSet(), "old copies and twins" to (5..8).toSet(), "devices that disappear" to setOf(0, 1, 2, 3, 4, 6, 7, 8),
        "an emptied OneDrive" to setOf(0, 1, 2, 3, 4, 5, 7, 8), "files missing in OneDrive" to setOf(0, 1, 2, 3, 4, 5, 6, 8), "damaged files in OneDrive" to (0..7).toSet(), "everything" to emptySet(),
    )

    @Test fun `SYNC-10 SYNC-11 SYNC-6 old copies, twins, an emptied or damaged OneDrive and lost devices lose nothing`() {
        System.getenv("SEED")?.split(":")?.let { (kind, seed) -> 
            // SEED=everything:135 shows what happens. SEED=everything:135x200 repeats it, because the order of what runs at the same time differs, and shows the first run that fails.
            val off = kinds.entries.first { kind in it.key }.value; val times = seed.substringAfter('x', "1").toInt(); val number = seed.substringBefore('x').toInt(); if (times == 1) { chaos(number, off, true); return }
            val first = java.util.concurrent.atomic.AtomicReference<Pair<List<String>, Throwable>>(); IntStream.range(0, times).parallel().forEach { if (first.get() == null) { val lines = java.util.Collections.synchronizedList(ArrayList<String>()); try { chaos(number, off, true) { l -> lines += l } } catch (e: Throwable) { first.compareAndSet(null, lines to e) } } }
            first.get()?.let { (lines, e) -> println("FAILED: ${e.message}"); lines.toList().forEach(::println); throw e }; return }
        val runs = 40 * System.getProperty("stress", "1").toInt(); val failed = java.util.concurrent.ConcurrentSkipListMap<String, Throwable>()
        val pool = java.util.concurrent.ForkJoinPool(maxOf(2, Runtime.getRuntime().availableProcessors() / 2)); val all = kinds.entries.flatMap { k -> List(runs) { k to it } }
        try { pool.submit { all.parallelStream().forEach { (k, s) -> try { chaos(s, k.value) } catch (e: Throwable) { failed["${k.key}:$s"] = e } } }.get() } finally { pool.shutdown() }
        if (failed.isNotEmpty()) throw AssertionError(failed.entries.groupBy { it.key.substringBefore(':') }.entries.joinToString("\n") { (k, l) -> "$k: ${l.size} of $runs failed. " + l.take(4).joinToString(" | ") { "${it.key.substringAfter(':')}: ${it.value.message?.take(170)}" } }, failed.firstEntry().value)
    }
}
