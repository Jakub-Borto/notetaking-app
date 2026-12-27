package app.notetaking.data.storage

import app.notetaking.testkit.RandomUser
import app.notetaking.testkit.SimDevice
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.*

/**
 * Databases as earlier versions wrote them. The files in `resources/format-<n>` never change again: every later version
 * has to open them and show the same. For a new format, run this once with WRITE_FORMAT=<n> and commit the new folder.
 */
class OldFormatsTest {
    private val resources = File(System.getProperty("repo.root"), "data/storage/src/jvmTest/resources")

    @Test fun `SAVE-5 every older database opens and shows exactly the same`() {
        System.getenv("WRITE_FORMAT")?.let { n -> val dir = File(resources, "format-$n"); check(!File(dir, "notes.db").exists()) { "Old formats are never written again" }; dir.mkdirs(); TestStore().use { t -> runBlocking {
            // Everything a user can do: folders, ink, shapes, text on two devices, images, bins, purges, undo.
            var now = 1_800_000_000_000; val rnd = Random(20261227); val devices = List(2) { SimDevice("d$it", { now }) }; for (d in devices) { val u = RandomUser(d, rnd); repeat(140) { now += 900; if (it % 4 == 0) u.outside() else u.inside() }; for (o in devices) if (o !== d) o.receive(d.made) }
            t.store.merge(devices.flatMap { it.made }); t.store.copyTo(File(dir, "notes.db").path); File(dir, "picture.txt").writeText(t.picture())
        } } }
        val formats = resources.listFiles()!!.filter { it.name.startsWith("format-") }; assertTrue(formats.isNotEmpty())
        for (f in formats) {
            val home = Files.createTempDirectory("old").toFile(); File(home, "notes.db").apply { File(f, "notes.db").copyTo(this) }
            TestStore(home).use { t -> assertNull(t.opened.recovery); runBlocking { assertNull(t.store.findDamage()) }; assertEquals(File(f, "picture.txt").readText().replace("\r\n", "\n"), t.picture(), f.name) }
        }
    }
}
