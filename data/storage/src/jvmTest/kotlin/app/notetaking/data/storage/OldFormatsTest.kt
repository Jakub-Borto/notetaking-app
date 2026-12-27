package app.notetaking.data.storage

import app.notetaking.application.commit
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
            var now = 1_800_000_000_000; val rnd = Random(20261227 + n.toInt()); val devices = List(2) { SimDevice("d$it", { now }) }; for (d in devices) { val u = RandomUser(d, rnd); repeat(140) { now += 900; if (it % 4 == 0) u.outside() else u.inside() }; for (o in devices) if (o !== d) o.receive(d.made) }
            t.store.merge(devices.flatMap { it.made })
            // Whatever chance leaves out: a whiteboard with ink, and folders in an order of their own (version 0.12).
            val o = app.notetaking.application.Organizer(t.store) { now }; val a = o.folder("First", null, "blue"); val b = o.folder("Second", null, "red"); o.placeFolder(b, null, a); val board = o.board("Board", a); val p = t.store.pages(board).single()
            t.store.commit(listOf(app.notetaking.domain.model.Draft(board, p.id, "far", app.notetaking.domain.model.Change.ObjectAdd(1, app.notetaking.testkit.stroke(-900_000, 0, 40, -890_000, 0, 40)))))
            t.store.copyTo(File(dir, "notes.db").path); java.sql.DriverManager.getConnection("jdbc:sqlite:${File(dir, "notes.db").path}").use { c -> c.createStatement().execute("UPDATE setting SET value = '/home/someone/notes.db' WHERE key = 'place'"); c.createStatement().execute("VACUUM") }; /* The repository is public: no folder of this computer. */ File(dir, "picture.txt").writeText(t.picture())
        } } }
        val formats = resources.listFiles()!!.filter { it.name.startsWith("format-") }; assertTrue(formats.isNotEmpty())
        for (f in formats) {
            val home = Files.createTempDirectory("old").toFile(); File(home, "notes.db").apply { File(f, "notes.db").copyTo(this) }
            TestStore(home).use { t -> assertNull(t.opened.recovery); runBlocking { assertNull(t.store.findDamage()) }; assertEquals(File(f, "picture.txt").readText().replace("\r\n", "\n"), t.picture(), f.name) }
        }
    }
}
