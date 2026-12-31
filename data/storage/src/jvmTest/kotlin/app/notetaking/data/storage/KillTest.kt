package app.notetaking.data.storage

import app.notetaking.application.commit
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.testkit.stroke
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.stream.IntStream
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The other process: writes, erases, types, resizes and makes backups, and says after each commit that it is saved. */
object Writer {
    @JvmStatic fun main(args: Array<String>) {
        val t = TestStore(File(args[0])); val out = System.out.bufferedWriter(); val rnd = Random(args[1].toLong())
        runBlocking {
            if (t.store.library.value.all.isEmpty()) t.store.commit(listOf(nodeDraft("n", Change.NodeCreate(NodeType.Note, null, "Note")), Draft("n", "p", "p", Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom)))))
            val start = t.store.seen.devices[t.store.device]!!.size; var i = 0
            while (true) {
                val id = "o$start-${i++}"; val objects = t.store.objects("p").filter { it.isShown }; val page = t.store.page("p")!!
                val drafts = when (rnd.nextInt(8)) {
                    0 -> objects.randomOrNull(rnd)?.let { listOf(Edits.delete(it)) }
                    1 -> Edits.resize(page, objects, Edits.dragged(page, "se", rnd.nextInt(-3000, 3000), rnd.nextInt(-3000, 3000)), t.store.seen)
                    2 -> listOf(Draft("n", "p", id, Change.ObjectAdd(i.toLong(), app.notetaking.testkit.textBox(100, 100, "typed $i"))))
                    3 -> { t.now += 86_400_000; t.files.dailyBackup(t.store); null }
                    else -> List(rnd.nextInt(1, 40)) { k -> Draft("n", "p", "$id-$k", Change.ObjectAdd(i.toLong(), stroke(0, k * 10, 40, 5000, k * 10, 40))) }
                } ?: continue
                val ops = t.store.commit(drafts)
                if (ops.isNotEmpty()) { out.write("${ops.last().id.seq}\n"); out.flush() }
            }
        }
    }
}

class KillTest {
    /** Test 1 of PLAN.md. `-Pstress=10` gives 1,000 kills and more. */
    @Test fun `SAVE-1 killing the app at any moment loses nothing that was shown as saved`() {
        val total = 104 * System.getProperty("stress", "1").toInt(); val perFolder = 8
        val javaExe = File(System.getProperty("java.home"), "bin/java").path; val classpath = System.getProperty("java.class.path")
        val folders = List(total / perFolder) { Files.createTempDirectory("kill").toFile() }
        // Half of the processor cores: enough to be quick, and the computer stays usable.
        val pool = java.util.concurrent.ForkJoinPool(maxOf(2, Runtime.getRuntime().availableProcessors() / 2))
        try {
            pool.submit { IntStream.range(0, folders.size).parallel().forEach { f ->
                val rnd = Random(f); val promised = java.util.concurrent.atomic.AtomicLong()
                repeat(perFolder) { round ->
                    val p = ProcessBuilder(javaExe, "-Xmx256m", "-XX:TieredStopAtLevel=1", "-cp", classpath, "app.notetaking.data.storage.Writer", folders[f].path, "${f * 100 + round}").redirectError(ProcessBuilder.Redirect.INHERIT).start()
                    val reader = thread { p.inputStream.bufferedReader().forEachLine { it.toLongOrNull()?.let(promised::set) } }
                    val from = promised.get(); val limit = System.nanoTime() + 120_000_000_000
                    while (promised.get() == from && System.nanoTime() < limit && p.isAlive) Thread.sleep(2)
                    // Killed before its first save, it would prove nothing. That happened when the computer was very busy.
                    val saved = promised.get() > from
                    Thread.sleep(rnd.nextLong(0, 150))
                    p.destroyForcibly().waitFor(10, TimeUnit.SECONDS); reader.join()
                    assertTrue(saved, "The other process saved nothing in two minutes, or ended by itself")
                    TestStoreAt(folders[f]) { t ->
                        assertNull(t.store.findDamage(), "The database must be healthy"); assertNull(t.opened.recovery)
                        val own = assertNotNull(t.store.seen.devices[t.store.device], "Everything is gone, although operation $promised was shown as saved")
                        assertEquals(1, own.count, "No gaps"); assertTrue(own.ends[1] >= promised.get(), "Operation $promised was shown as saved, but only ${own.ends[1]} are there")
                        assertEquals(own.size, t.store.ownOps(1, 1_000_000).size.toLong())
                    }
                }
            } }.get()
        } finally { pool.shutdownNow(); pool.awaitTermination(150, TimeUnit.SECONDS); folders.forEach { it.deleteRecursively() } }
    }

    private fun TestStoreAt(folder: File, check: suspend (TestStore) -> Unit) { val t = TestStore(folder); try { runBlocking { check(t) } } finally { t.store.close(); t.writing.close(); t.reading.close() } }
}
