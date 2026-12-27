package app.notetaking.data.onedrive

import app.notetaking.data.files.HashedFiles
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.data.storage.StoreFiles
import app.notetaking.application.commit
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.testkit.stroke
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.*
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.stream.IntStream
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.*

/** A OneDrive that is a folder. Like the real one, it never shows half a file. */
class FolderRemote(private val root: File) : Remote {
    override suspend fun list(folder: String) = File(root, folder).listFiles().orEmpty().filter { !it.name.endsWith(".part") }.map { RemoteFile(it.name, it.length(), it.isDirectory) }
    override suspend fun read(path: String) = try { File(root, path).takeIf { it.exists() }?.readBytes() } catch (e: java.io.FileNotFoundException) { null }
    override suspend fun write(path: String, bytes: ByteArray, replace: Boolean): Boolean { val f = File(root, path); if (f.exists() && !replace) return false; f.parentFile.mkdirs(); val p = File("${f.path}.${System.nanoTime()}.part"); p.writeBytes(bytes); var tries = 0; while (true) try { Files.move(p.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); return true } catch (e: AccessDeniedException) { if (++tries > 200) throw e; delay(5) } }
    override suspend fun upload(path: String, file: String, progress: (Long) -> Unit) { write(path, File(file).readBytes()) }
    override suspend fun download(path: String, file: String, progress: (Long) -> Unit): Boolean { val f = File(root, path); if (!f.exists()) return false; File(file).parentFile.mkdirs(); f.inputStream().use { i -> File(file).outputStream().use { o -> i.copyTo(o, 4096) } }; return true }
    override suspend fun delete(path: String) { File(root, path).delete() }
}

/** One device in its own process: imports files, writes, and syncs all the time. */
class KillDevice(home: File, cloud: File, val scope: CoroutineScope) : AutoCloseable {
    private val one = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val two = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    val opened = StoreFiles(File(home, "notes"), ::JdbcConnections, one, two, System::currentTimeMillis).open(); val store = opened.store; val files = HashedFiles(File(home, "files"), Dispatchers.IO); val errors = ArrayList<Throwable>()
    val sync = OneDriveSync(store, files, FolderRemote(cloud), { true }, scope, File(home, "tmp").path, { home.name }, "1", System::currentTimeMillis, { e, _ -> errors += e }, limits = OneDriveSync.Limits(opsPerFile = 9, filesBeforeSnapshot = 6, quietMs = 1_000_000_000, latestMs = 1_000_000_000, retryMs = 1_000_000_000))
    override fun close() { store.close(); one.close(); two.close() }
}

object SyncWriter {
    @JvmStatic fun main(a: Array<String>) = runBlocking {
        val rnd = Random(a[2].toLong()); val home = File(a[0]); val scope = CoroutineScope(Dispatchers.Default); val d = KillDevice(home, File(a[1]), scope); val out = System.out.bufferedWriter(); val source = File(home, "source")
        val note = "n${home.name}"; if (d.store.library.value.all[note] == null) d.store.commit(listOf(nodeDraft(note, Change.NodeCreate(NodeType.Note, null, "Note")), Draft(note, "p$note", "p$note", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4)))))
        launch(Dispatchers.Default) { while (true) { d.sync.sync(null); d.errors.firstOrNull()?.let { it.printStackTrace(); kotlin.system.exitProcess(9) } } }
        var i = d.store.seen.devices[d.store.device]!!.size
        while (true) {
            val ops = if (rnd.nextInt(3) == 0) { source.writeBytes(rnd.nextBytes(rnd.nextInt(1000, 300_000))); val f = d.files.add(source.path, "pdf"); d.store.commit(listOf(nodeDraft("${home.name}-f${i++}", Change.NodeCreate(NodeType.Pdf, null, "File", file = f)))) }
            else d.store.commit(List(rnd.nextInt(1, 6)) { Draft(note, "p$note", "${home.name}-o${i++}", Change.ObjectAdd(i, stroke(0, 10, 40, 5000, 10, 40))) })
            out.write("${ops.last().id.seq}\n"); out.flush(); delay(rnd.nextLong(0, 12))
        }
    }
}

class SyncKillTest {
    /** Test 1 of PLAN.md for importing and syncing. */
    @Test fun `SYNC-6 SYNC-7 IMG-2 killing both apps during imports and syncs loses nothing`() {
        val groups = 3 * System.getProperty("stress", "1").toInt(); val rounds = 6; val program = File(System.getProperty("java.home"), "bin/java").path; val classpath = System.getProperty("java.class.path")
        val pool = java.util.concurrent.ForkJoinPool(maxOf(2, Runtime.getRuntime().availableProcessors() / 4))
        try { pool.submit { IntStream.range(0, groups).parallel().forEach { g ->
            val root = Files.createTempDirectory("synckill").toFile(); val rnd = Random(g); val promised = LongArray(2)
            try {
                repeat(rounds) { round ->
                    val two = List(2) { i -> val p = ProcessBuilder(program, "-Xmx256m", "-XX:TieredStopAtLevel=1", "-cp", classpath, "app.notetaking.data.onedrive.SyncWriter", File(root, "d$i").path, File(root, "cloud").path, "${g * 1000 + round * 10 + i}").redirectError(ProcessBuilder.Redirect.INHERIT).start(); p to thread { p.inputStream.bufferedReader().forEachLine { it.toLongOrNull()?.let { n -> promised[i] = n } } } }
                    val before = promised.copyOf(); val end = System.nanoTime() + 30_000_000_000; while ((0..1).any { promised[it] == before[it] } && System.nanoTime() < end && two.all { it.first.isAlive }) Thread.sleep(3)
                    for ((p, reader) in two) { Thread.sleep(rnd.nextLong(0, 500)); assertTrue(p.isAlive, "The app ended by itself with ${if (p.isAlive) "" else p.exitValue()}"); p.destroyForcibly().waitFor(10, TimeUnit.SECONDS); reader.join() }
                }
                // Afterwards both finish their sync, and a new device gets everything.
                runBlocking { val scope = CoroutineScope(Dispatchers.Default); val all = List(3) { KillDevice(File(root, "d$it"), File(root, "cloud"), scope) }; try {
                    repeat(4) { for (d in all) { d.sync.sync(null); d.errors.firstOrNull()?.let { e -> throw e } } }
                    val nodes = all.map { d -> d.store.library.value.all.keys.toSet() }; assertEquals(nodes[0], nodes[1]); assertEquals(nodes[0], nodes[2]); assertTrue(nodes[0].size > 4)
                    for ((i, d) in all.withIndex()) {
                        assertNull(d.store.findDamage()); assertNull(d.opened.recovery); assertFalse(d.store.seen.hasGaps); if (i < 2) assertTrue(d.store.seen.devices[d.store.device]!!.ends.last() >= promised[i], "Something that was shown as saved is gone")
                        for (n in listOf("nd0", "nd1")) assertEquals(all[0].store.objects("p$n").map { it.id }.toSet(), d.store.objects("p$n").map { it.id }.toSet())
                        for (f in d.store.usedFiles().values) { val path = assertNotNull(d.files.path(f.hash), "A file is missing"); assertEquals(f.hash, MessageDigest.getInstance("SHA-256").digest(File(path).readBytes()).joinToString("") { "%02x".format(it) }) }
                    }
                } finally { scope.cancel(); all.forEach { it.close() } } }
            } finally { root.deleteRecursively() }
        } }.get() } finally { pool.shutdown() }
    }
}
