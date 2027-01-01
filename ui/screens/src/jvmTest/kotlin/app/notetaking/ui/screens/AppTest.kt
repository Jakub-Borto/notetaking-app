package app.notetaking.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.notetaking.application.*
import app.notetaking.application.errors.*
import app.notetaking.data.files.FileReportStore
import app.notetaking.data.files.JvmLock
import app.notetaking.data.files.formatLocalTime
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.data.storage.StoreFiles
import app.notetaking.domain.model.*
import app.notetaking.ui.canvas.toPng
import app.notetaking.ui.design.ReportActions
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.test.assertNull

/** What the platform was asked to do. */
class FakePlatform(override val isTablet: Boolean, phone: Boolean = false) : Platform, ReportActions {
    override val word = if (phone) "phone" else if (isTablet) "tablet" else "laptop"; override val hasQuickSync = !phone
    var clipboard = ""; var picture: ByteArray? = null; val delivered = ArrayList<OutFile>(); val handedOver = ArrayList<OutFile>()
    /** What came into Downloads: the name and the bytes, because the app cleans up afterwards. */
    val downloads = LinkedHashMap<String, ByteArray>(); override suspend fun toDownloads(file: OutFile): String { check(!isTablet); downloads[file.name] = File(file.path).readBytes(); return file.name }
    var picks: List<PickedFile> = emptyList(); var paste: PickedFile? = null
    override fun copyText(text: String) { clipboard = text }
    override fun copyPicture(png: ByteArray) { picture = png; ownsClipboard = true }
    override var ownsClipboard = false
    override suspend fun pastePicture() = paste
    var pasteText: String? = null
    override suspend fun pasteText() = pasteText
    override suspend fun pick(kind: Pick, many: Boolean, copying: (String, Float) -> Unit) = picks
    override suspend fun takePhoto(): PickedFile? = null
    override suspend fun deliver(files: List<OutFile>, title: String): String? { delivered += files; return "Saved" }
    override suspend fun handOver(folder: String, files: List<OutFile>) { handedOver += files }
    override fun copy(text: String) = copyText(text)
    override fun save(name: String, text: String, done: (String?) -> Unit) = done("Report saved")
}

/** Grades when it is told how, and remembers what it was asked. */
class FakeGrader : app.notetaking.application.study.Grader {
    val asked = java.util.concurrent.CopyOnWriteArrayList<app.notetaking.application.study.OpenAnswer>(); @Volatile var trouble: app.notetaking.application.study.GradeProblem? = null; @Volatile var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    @Volatile var marks = listOf(2, 0); @Volatile var broken: Exception? = null
    override suspend fun grade(key: String, a: app.notetaking.application.study.OpenAnswer): app.notetaking.domain.model.Grade {
        asked += a; gate?.await(); broken?.let { throw it }; trouble?.let { throw it }
        return app.notetaking.domain.model.Grade(app.notetaking.domain.study.Scoring.of(a.points, marks), marks, "You say that the same things are counted.", "", "The order does not change the total.", "", "claude-haiku-5-5", 800, 150, System.currentTimeMillis())
    }
    override suspend fun test(key: String) { if (key != KEY) throw app.notetaking.application.study.GradeProblem.WrongKey() }
    companion object { const val KEY = "invented-key-for-tests-0a1b" }
}

/** The whole app without a window: real database, real screens, real logic. */
class TestApp(val test: ComposeUiTest, tablet: Boolean, val folder: File, sync: app.notetaking.application.SyncControl = app.notetaking.application.NoSync, updates: app.notetaking.application.UpdateControl = app.notetaking.application.NoUpdates, warning: String? = null, audio: app.notetaking.application.Audio? = null, quick: app.notetaking.application.QuickSync = app.notetaking.application.NoQuickSync, private val tips: Boolean = false, phone: Boolean = false) {
    /** Lets the clock of the app run ahead. */
    var ahead = 0L
    /** What the next question for the time waits for, when it comes from a calculation in the background. */
    val slow = java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CountDownLatch?>()
    private fun now(): Long { if ("DefaultDispatcher" in Thread.currentThread().name) slow.getAndSet(null)?.await(10, java.util.concurrent.TimeUnit.SECONDS); return System.currentTimeMillis() + ahead }
    val writing = Executors.newSingleThreadExecutor().asCoroutineDispatcher(); private val reading = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    val errors = ErrorCenter(AppInfo("1.0.0", "1", "Test", "Test"), FileReportStore(File(folder, "errors")), nowMs = System::currentTimeMillis, formatTime = ::formatLocalTime, newId = { newId().take(8) }, lock = JvmLock())
    val store = StoreFiles(File(folder, "notes"), ::JdbcConnections, writing, reading, System::currentTimeMillis).open().store
    val platform = FakePlatform(tablet, phone)
    val grader = FakeGrader(); val secrets = app.notetaking.application.MemorySecrets()
    val services = Services(store, Prefs(store), errors, platform, platform, ::now, app.notetaking.data.files.HashedFiles(File(folder, "files"), Dispatchers.IO), app.notetaking.data.pdf.PdfBoxTools(Dispatchers.IO, ::fontFile, emptyList(), ::asPng), folder.path, app.notetaking.data.files.FolderCache(File(folder, "cache"), Dispatchers.IO), workers = Dispatchers.Default, workerCount = 4, sync = sync, backups = sync as? app.notetaking.application.CloudBackups, updates = updates, placeWarning = warning, audio = audio, packer = app.notetaking.data.files.FilePacker(folder, Dispatchers.IO), quick = quick, notesFolder = File(folder, "notes").path, unpacker = app.notetaking.data.files.ZipReader(File(folder, "zips"), Dispatchers.IO), grader = grader, secrets = secrets)
    lateinit var model: AppModel
    val cache get() = services.cache
    val library get() = store.library.value
    fun named(name: String) = library.all.values.first { it.name == name }

    /** Waits for the disk, the drawing threads and the screen. */
    fun until(what: String, limit: Long = 8000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + limit
        while (true) {
            test.waitForIdle()
            errors.shown.value?.let { throw AssertionError("The error pop-up opened:\n${it.report.asText()}") }
            if (test.runOnIdle { try { ok() } catch (e: NoSuchElementException) { false } }) return
            if (System.currentTimeMillis() > end) throw AssertionError("Waited too long for: $what")
            Thread.sleep(10); test.mainClock.advanceTimeBy(40)
        }
    }
    private fun node(text: String, nth: Int = 0): SemanticsNodeInteraction {
        fun all() = test.onAllNodes(hasText(text) and hasClickAction() or (hasContentDescription(text) and hasClickAction()), useUnmergedTree = false)
        until("'$text' on the screen") { all().fetchSemanticsNodes().size > nth }
        // Like a person: what lies on top is pressed, not something with the same name below it.
        return if (nth == 0 && (model.dialog != null || model.menu != null)) all().onLast() else all()[nth]
    }
    fun press(text: String, nth: Int = 0) { node(text, nth).visible().performClick(); test.waitForIdle() }
    /** Scrolls like a person when a button is further down. */
    private fun SemanticsNodeInteraction.visible() = apply { try { performScrollTo() } catch (e: AssertionError) { /* not inside something that scrolls */ } }
    fun pressFirst(text: String) { until("'$text'") { test.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }; test.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick(); test.waitForIdle() }
    fun pressTag(tag: String) { until("tag $tag") { test.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }; test.onNodeWithTag(tag).performClick(); test.waitForIdle() }
    fun type(label: String, text: String) { until("field $label") { test.onAllNodes(hasSetTextAction() and hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty() }; test.onNode(hasSetTextAction() and hasContentDescription(label)).performTextReplacement(text); test.waitForIdle() }
    fun sees(text: String, part: Boolean = false) = until("text '$text'") { test.onAllNodesWithText(text, substring = part).fetchSemanticsNodes().isNotEmpty() || test.onAllNodesWithText(text, substring = part, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    fun seesNot(text: String) = until("no text '$text'") { test.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    fun toast(text: String) = sees(text, true)

    // ---- drawing with the mouse, in units of the page
    val tab get() = model.tabs.getValue((model.nav.place as Place.Note).id)
    fun screen(page: Int, x: Int, y: Int): Offset { val c = tab.controller; val p = c.layout.pages[page]; return Offset(c.originX(p) + (x * c.view.scale).toFloat(), c.originY(p) + (y * c.view.scale).toFloat()) }
    fun draw(page: Int, vararg points: Pair<Int, Int>, button: MouseButton = MouseButton.Primary) {
        test.onNodeWithTag("canvas").performMouseInput { moveTo(screen(page, points[0].first, points[0].second)); press(button); for ((x, y) in points.drop(1)) moveTo(screen(page, x, y)); release(button) }
        test.waitForIdle()
    }
    fun objects(page: Int = 0) = tab.note.pages.value.getOrNull(page)?.let { tab.note.objects(it.id) }?.shown.orEmpty()
    fun settled() = until("everything saved and drawn") { model.tabs.values.none { it.note.hasUnsaved } && tab.controller.let { c -> !c.tiles.isBusy && c.visiblePages().all { p -> note(p.page.id) } } }
    private fun note(id: Id) = tab.note.objects(id) != null

    fun picture(name: String) { val f = File(System.getProperty("repo.root"), "build/pictures/$name.png"); f.parentFile.mkdirs(); f.writeBytes(test.onNodeWithTag("window").captureToImage().toPng()) }

    /** After an error in the middle of drawing, the screen never becomes idle again. */
    var failed = false
    fun close() { if (!failed) { var saved = false; test.runOnIdle { model.scope.launch { model.saveEverything(); model.finish(); saved = true } }; until("saved before closing") { saved } }; store.close(); writing.close(); reading.close() }
}

fun appTest(tablet: Boolean = false, lastVersion: String? = null, width: Int = 1280, height: Int = 800, sync: app.notetaking.application.SyncControl = app.notetaking.application.NoSync, updates: app.notetaking.application.UpdateControl = app.notetaking.application.NoUpdates, warning: String? = null, audio: app.notetaking.application.Audio? = null, quick: app.notetaking.application.QuickSync = app.notetaking.application.NoQuickSync, tips: Boolean = false, phone: Boolean = tablet && minOf(width, height) < 600, /** How much of the height a keyboard takes. */ keyboard: androidx.compose.runtime.State<Int> = androidx.compose.runtime.mutableStateOf(0), run: TestApp.() -> Unit) {
    val folder = Files.createTempDirectory("app").toFile()
    try {
        runSkikoComposeUiTest(size = androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat()), density = Density(1f), testTimeout = kotlin.time.Duration.parse("300s")) {
            val app = TestApp(this, tablet, folder, sync, updates, warning, audio, quick, tips, phone = phone)
            val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob() + app.errors.handler("Something failed.", "test"))
            setContent { CompositionLocalProvider(LocalDensity provides Density(1f)) { Box(Modifier.requiredSize(width.dp, height.dp).testTag("window").padding(bottom = keyboard.value.dp)) { 
                val frames = androidx.compose.runtime.rememberCoroutineScope()
                androidx.compose.runtime.remember { app.model = AppModel(app.services, CoroutineScope(frames.coroutineContext + SupervisorJob() + app.errors.handler("Something failed.", "test")))
                    // Before the start: afterwards the app writes its settings itself, and a test that blocks this thread would wait for it forever. The welcome and the tips have their own test.
                    if (!tips) runBlocking { app.services.prefs.update { it.copy(tipsSeen = TIPS.keys, firstStartDone = true, lastVersion = lastVersion ?: updates.version) } }
                    app.model.start(); 0 }
                App(app.model)
            } } }
            app.until("the app is ready") { app.model.ready }
            try { app.run(); app.errors.shown.value?.let { throw AssertionError(it.report.asText()) }; assertNull(app.errors.shown.value) } catch (e: Throwable) { app.failed = true; throw e } finally { app.close(); scope.cancel() }
        }
    } finally { folder.deleteRecursively() }
}

/** The folders and notes of the prototype, with real ink. */
fun TestApp.samples() = runBlocking {
    val o = services.organizer; val prompt = "Explain this lecture step by step in simple words. Then give me 5 practice questions with answers."
    val math = o.folder("Math", null, "blue"); val algos = o.folder("Algorithms", null, "green"); o.folder("Digital systems", null, "orange"); val projects = o.folder("Projects", null, "purple"); val personal = o.folder("Personal", null, "pink")
    val algebra = o.folder("Algebra", math, "yellow"); o.folder("Geometry", math, "red"); o.folder("Old exams", algebra, "grey"); o.folder("Robot arm", projects, "grey")
    o.prompt(math, prompt); o.prompt(algebra, prompt)
    o.lecture("Lecture 1: Vectors", algebra); val l2 = o.lecture("Lecture 2: Matrices", algebra); val l3 = o.lecture("Lecture 3: Eigenvalues", algebra); o.lecture("Lecture 4: Sorting", algos); val l5 = o.lecture("Lecture 5: Graphs", algos)
    o.prompt(l2, "Focus on matrix multiplication. Show every step.")
    for ((n, p) in listOf("To do" to personal, "Worked examples" to l3, "Formula sheet" to algebra, "Graph search" to l5, "Eigenvalues" to l3)) {
        val id = o.note(n, p, PageType.A4); val page = store.pages(id)[0]
        store.commit(app.notetaking.testkit.handwriting(id, page.id, n.length))
    }
    until("samples") { library.all.size >= 19 }
}
