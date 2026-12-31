package app.notetaking.data.storage

import app.notetaking.application.commit
import app.notetaking.testkit.RandomUser
import app.notetaking.testkit.SimDevice
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import app.notetaking.domain.model.*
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
            // Study (version 2.0): every type of question, answers with a grade and without, a subject, the queue, time and the goal.
            val lecture = o.lecture("Lecture", a); fun op(target: String, c: Change, note: String = "") = Draft(note, "", target, c)
            t.store.commit(listOf(op(a, SubjectMark(true)), op(lecture, QueueIn(true, now)), op(lecture, QueueStart(now)), op(StudyGoal.TARGET, StudyGoal(45)), op("t1", StudyTime(lecture, now, now + 60_000, 60)), op("t2", StudyTime(lecture, now, now + 120_000, 60, Deck.Cards.ordinal)), op("i", ImportCreate("Questions.zip", now, 7), lecture)) +
                (1..7).flatMap { k -> listOf(op("q$k", ItemCreate("i", k, "Topic", ItemContent("Question $k", "Because"), now, k, pictures = mapOf("img/a.png" to FileRef("pic", 1, "png"))), lecture), op("q$k", AnswerAdd("a$k", now + k, 60, k % 2, if (k == 6) 7 else -1, "given $k", 5000), lecture)) } +
                op("q6", AnswerUpdate("a6", Grade(8, model = "m")), lecture) + op("q7", ItemBin(true, now), lecture))
            File(dir, "study.txt").writeText(t.study())
            t.store.copyTo(File(dir, "notes.db").path); java.sql.DriverManager.getConnection("jdbc:sqlite:${File(dir, "notes.db").path}").use { c -> c.createStatement().execute("UPDATE setting SET value = '/home/someone/notes.db' WHERE key = 'place'"); c.createStatement().execute("VACUUM") }; /* The repository is public: no folder of this computer. */ File(dir, "picture.txt").writeText(t.picture())
        } } }
        val formats = resources.listFiles()!!.filter { it.name.startsWith("format-") }; assertTrue(formats.isNotEmpty())
        for (f in formats) {
            val home = Files.createTempDirectory("old").toFile(); File(home, "notes.db").apply { File(f, "notes.db").copyTo(this) }
            TestStore(home).use { t -> assertNull(t.opened.recovery); runBlocking { assertNull(t.store.findDamage()) }; assertEquals(File(f, "picture.txt").readText().replace("\r\n", "\n"), t.picture(), f.name); File(f, "study.txt").let { if (it.exists()) assertEquals(it.readText().replace("\r\n", "\n"), t.study(), f.name) } }
        }
    }

    /** What Study knows. Only named fields, so that a later version can have more of them. */
    private fun TestStore.study(): String = runBlocking {
        val l = store.library.value; val items = l.all.keys.flatMap { store.items(it) }.sortedBy { it.id }
        val goal = java.sql.DriverManager.getConnection("jdbc:sqlite:${files.database}").use { c -> listOf("study_time", "study_goal").map { t -> c.createStatement().executeQuery("SELECT count(*) FROM $t").let { it.next(); "$t ${it.getInt(1)}" } } }
        (l.subjects.map { s -> "subject ${s.name} queue ${l.queue(s.id).map { it.name }}" } + store.imports().sortedBy { it.id }.mapNotNull { i -> i.made?.value?.let { "import ${it.name} ${it.items} binned=${i.isBinned}" } } +
            items.map { i -> "item ${i.id} ${i.made?.value?.let { "${it.type} ${it.topic} ${it.content.question} ${it.pictures.keys}" }} binned=${i.isBinned}: " + store.answers(i.id).sortedBy { it.id }.map { x -> "${x.made?.value?.let { "${it.result} ${it.score} ${it.given} ${it.atMs}" }} ${x.grade?.value?.score}" } } + goal).joinToString("\n")
    }
}
