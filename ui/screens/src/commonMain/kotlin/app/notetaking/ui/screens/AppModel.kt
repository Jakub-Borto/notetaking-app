package app.notetaking.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Rect
import app.notetaking.application.*
import app.notetaking.application.study.*
import app.notetaking.domain.study.StudyBook
import app.notetaking.application.errors.ErrorCenter
import app.notetaking.domain.model.*
import app.notetaking.ui.canvas.NoteController
import app.notetaking.ui.canvas.ComposeTexts
import app.notetaking.ui.canvas.Pictures
import app.notetaking.ui.canvas.Previews
import app.notetaking.ui.canvas.SlideRenderer
import app.notetaking.ui.canvas.Tool
import app.notetaking.ui.canvas.pictureOf
import app.notetaking.ui.design.MenuItem
import app.notetaking.ui.design.ReportActions
import app.notetaking.ui.design.Toasts
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

/** Everything the screens use, put together by each app. */
class Services(
    val store: Store, val prefs: Prefs, val errors: ErrorCenter, val platform: Platform, val reports: ReportActions, val nowMs: () -> Long,
    val files: FileStore, val pdf: PdfTools, /** A folder for files on their way out. */ val outFolder: String, val cache: Cache = NoCache, val sync: SyncControl = NoSync, /** The daily backups in OneDrive. */ val backups: CloudBackups? = null, val updates: UpdateControl = NoUpdates, /** Something about where the app is that the user should change (INST-2). */ val placeWarning: String? = null, val audio: Audio? = null, val packer: Packer = NoPacker, val quick: QuickSync = NoQuickSync, /** The database and its backups. */ val notesFolder: String = "", val workers: CoroutineDispatcher = Dispatchers.Default, val workerCount: Int = 4, /** Opens question files. */ val unpacker: Unpacker = NoUnpacker, /** A development build, in which the days of Study can be skipped (TEST-6). */ val isTest: Boolean = false,
    /** Reads open answers, the only thing that ever contacts an AI service (GRADE-1). */ grader: Grader = NoGrader, secrets: Secrets = MemorySecrets(),
) {
    val organizer = Organizer(store, nowMs)
    val bin = BinKeeper(store, prefs, nowMs)
    val study = Study(store, files, nowMs, ::zoneMinutes)
    val grading = Grading(store, study, grader, secrets)
    val deletions = app.notetaking.application.DeletionWatch(store)
}

/** A note with a tab, together with its pages on the screen. Undo lives here, so it survives switching tabs (INK-9). */
class NoteTab(val note: OpenNote, val controller: NoteController) {
    /** The text box that is open for typing. */
    var text by mutableStateOf<TextEditing?>(null)
}

/** The state of the whole window. Screens read it and call its functions. Main thread only. */
class AppModel(val s: Services, val scope: CoroutineScope) {
    val store get() = s.store
    val errors get() = s.errors
    val toasts = Toasts()
    var nav by mutableStateOf(Navigation()); private set
    /** The dialog on top, if any. */
    var dialog by mutableStateOf<(@Composable () -> Unit)?>(null)
    class Menu(val anchor: Rect, val items: List<MenuItem>)
    var menu by mutableStateOf<Menu?>(null)
    var foldersOpen by mutableStateOf(false)
    var binItems by mutableStateOf<List<BinItem>>(emptyList()); private set
    var ready by mutableStateOf(false); private set
    /** A quiz or flashcards that are open. */
    var session by mutableStateOf<SessionModel?>(null)
    val dragged = Dragged()
    /** All numbers of Study. Null until they are calculated for the first time. */
    var book by mutableStateOf<StudyBook?>(null); private set
    /** What the progress tables and the time of the week count: only one kind, or both (PROG-8). The same on all pages of Study, until the app is closed. */
    var progressOf by mutableStateOf<Deck?>(null)
    /** A sync that the user started is running, and what it does right now. */
    var syncing by mutableStateOf(false); var syncWork: Toasts.Work? = null
    val tabs = mutableStateMapOf<Id, NoteTab>()
    /** PDFs with a tab: where the user is in them. */
    val pdfs = HashMap<Id, PdfTab>()
    /** Goes up when a file from the other device is here. */
    var arrivals by mutableIntStateOf(0); private set
    val panels = NotePanels()
    /** Failed or running saves of any open note, for the status line. */
    var saving by mutableStateOf(SaveState.Saved); private set

    val library get() = store.library.value
    private val slides = SlideRenderer { file, index, width -> s.pdf.render(file, index, width)?.let(::pictureOf) }
    /** Set by the screen, which knows the fonts. */
    var texts: ComposeTexts? = null
    val pictures = Pictures({ s.files }, { slides }, scope, s.workers) { errors.report(it, "An image could not be read.", "reading an image") }.also { p -> p.onReady = { f -> for (t in tabs.values) t.controller.pictureReady(f) } }
    /** By the recording. */
    val waves = HashMap<String, SoundWaves>()
    /** What was copied inside the app. */
    var clip: Clip? = null
    var textSize = 430
    val previews = Previews(store, s.cache, scope, s.workers, { pictures }, { texts }) { errors.report(it, "A preview could not be drawn.", "drawing a preview") }

    /** Everything the user starts goes through here, so that no error can stay invisible. */
    fun run(what: String, doing: String, block: suspend CoroutineScope.() -> Unit): Job = scope.launch {
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { errors.report(e, what, doing) { run(what, doing, block) } }
    }

    /** A picture or PDF from the other device is here now. */
    fun fileArrived(hash: String) { pictures.arrived(hash); previews.arrived(hash); arrivals++ }

    /** No window may come up now: the pen is down, a text is being typed, a quiz is open, or there is a window already. */
    private fun canAsk() = ready && dialog == null && menu == null && session == null && tabs.values.none { it.controller.penIsDown || it.text != null }

    /** The tip on the screen, by its key. */
    var tip by mutableStateOf<String?>(null)

    /** Like [run], for work that belongs to a part of the screen and ends with it. */
    suspend fun launchReporting(what: String, doing: String, block: suspend () -> Unit) { try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { errors.report(e, what, doing) } }

    /** For work that handles its own errors. */
    fun launchHere(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)

    fun start() {
        run("The app could not start completely.", "starting") {
            s.prefs.load()
            nav = s.prefs.settings.value.navigation.repair(library)
            (nav.place as? Place.Note)?.let { openTab(it.id) }
            ready = true
            shown()
            s.bin.purgeOld(); refreshBin()
            s.grading.load(); scope.launch { s.grading.keepTrying { errors.report(it, "Answers could not be graded.", "grading open answers", "They are saved, and grading is tried again later.") } }
            if (!s.prefs.settings.value.firstStartDone) welcomeDialog(this@AppModel)
            sayUpdated(this@AppModel)
            s.placeWarning?.let { w -> show { close -> PlaceWarning(w, close) } }
            delay(3000); warnIfNotSynced(this@AppModel)
        }
        run("An interrupted recording could not be saved.", "saving an interrupted recording") { rescueRecordings(this@AppModel)
        }
        run("A message about syncing could not be shown.", "showing what a sync brought") { s.sync.notices.collect { showNotice(this@AppModel, it) } }
        run("A message about quick sync could not be shown.", "watching quick sync") { watchQuickSync(this@AppModel) }
        run("Something that was deleted on another device could not be shown.", "watching for deleted things") { s.deletions.load(); store.commits.collect { s.deletions.check(it) } }
        run("Files that wait for Wi-Fi could not be shown.", "watching for files that wait") { s.sync.held.collectLatest { h -> if (h != null && !h.asked) { while (!canAsk()) delay(500); wifiDialog(this@AppModel) } } }
        run("Something that was deleted on another device could not be shown.", "asking about deleted things") {
            // Never while the pen is down, while typing or in the middle of a question (SYNC3-9).
            s.deletions.open.collectLatest { if (it.isNotEmpty()) { while (!canAsk()) delay(500); deletedDialog(this@AppModel) } }
        }
        run("The bin could not be cleaned up.", "deleting old things from the bin") {
            // Only after a complete sync is it certain that nothing new is waiting for something in the bin.
            var day = 0L; s.sync.state.collect { val today = s.nowMs() / 86_400_000; if (it is SyncState.UpToDate && today != day && ready) { day = today; if (s.bin.purgeOld() > 0) refreshBin() } }
        }
        run("The numbers of Study could not be calculated.", "calculating Study") { if (s.isTest) s.study.daysAhead = store.setting("test-days")?.toIntOrNull() ?: 0; refreshStudy(); for (x in studyChanged) refreshStudy() }
        run("Formulas cannot be drawn.", "preparing formulas") { delay(1500); Formulas.prepare() }
        run("The list of folders could not be updated.", "watching for changes") {
            store.library.collect { l ->
                errors.redactor.setNames(l.all.values.associate { it.name to it.id })
                if (ready) { val next = nav.repair(l); if (next != nav) setNavigation(next); for (id in tabs.keys.toList()) if (l[id] == null) closeNote(id); pdfs.keys.removeAll { l[it] == null } }
                if (ready) refreshBin()
            }
        }
        run("Changes from the other device could not be shown.", "merging into an open note") {
            store.commits.collect { c ->
                // Not for changes in notes: with many answers this is a lot of work, and nobody should feel it while writing.
                if (c.changes.study || c.changes.nodes.any { id -> library.all[id]?.type.let { it == null || it == NodeType.Folder || it == NodeType.Lecture } }) studyChanged.trySend(Unit)
                for (p in c.changes.ops.mapNotNullTo(HashSet()) { it.page.ifEmpty { null } }) previews.changed(p)
                for (t in tabs.values) t.note.merged(c); if (ready && (c.changes.pages.isNotEmpty() || c.changes.study)) refreshBin() }
        }
    }

    private suspend fun refreshBin() { binItems = s.bin.items() }
    /** Calculated in the background, because it can be thousands of answers (DATA-9). */
    private var calculations = 0; private var shownCalculation = 0
    /** Several can run at the same time. One that began earlier knows less, so it never replaces a later one. */
    suspend fun refreshStudy() { val t = kotlin.time.TimeSource.Monotonic.markNow(); val mine = ++calculations; val b = withContext(Dispatchers.Default) { s.study.book().prepare() }; if (mine > shownCalculation) { shownCalculation = mine; book = b }; /* For measuring on a device (DATA-9). */ if (s.isTest) println("Study calculated in ${t.elapsedNow().inWholeMilliseconds} ms") }
    suspend fun nextDay() { s.study.daysAhead++; store.setSetting("test-days", "${s.study.daysAhead}"); refreshStudy() }
    private val studyChanged = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    // ---- getting around

    private fun setNavigation(n: Navigation) {
        val before = nav; nav = n
        if (before.place != n.place) { foldersOpen = false; menu = null; shown() }
        scope.launch { s.prefs.update { it.copy(navigation = n) } }
    }

    private fun shown() {
        val p = nav.place
        errors.screen = when (p) { is Place.Inside -> "${library[p.id]?.type ?: "Folder"} ${p.id.take(8)}"; is Place.Note -> "Note ${p.id.take(8)}"; is Place.Pdf -> "PDF ${p.id.take(8)}"; else -> p.toString() }
        errors.event("open ${errors.screen}")
        s.sync.entered((p as? Place.Inside)?.id ?: (p as? Place.Tab)?.id)
        s.quick.opened((p as? Place.Note)?.id)
    }

    /** The user has come back to the app: look for changes to what is on the screen (SYNC-3). */
    fun cameBack() { session?.back(); s.grading.wake(); /* Another day may have begun. */ if (book?.let { it.today != s.study.day() } == true) studyChanged.trySend(Unit); if (ready) s.sync.entered((nav.place as? Place.Inside)?.id ?: (nav.place as? Place.Tab)?.id) }

    /** The app is in the background, or another window is used: study time does not go on (GOAL-3). */
    fun wentAway() { session?.away() }

    fun go(p: Place) {
        if (p is Place.Inside) expand(p.id)
        if (p is Place.Note) openTab(p.id)
        setNavigation(nav.go(p))
    }
    fun open(n: NodeState) = when (n.type) { NodeType.Folder, NodeType.Lecture -> go(Place.Inside(n.id)); NodeType.Note -> go(Place.Note(n.id)); NodeType.Pdf, NodeType.AiNote -> if (n.file != null) go(Place.Pdf(n.id)) else aiNoteDialog(this, n); else -> Unit }
    /** The tab next to [id] (Ctrl+Tab). */
    fun nextTab(id: Id, back: Boolean) { val t = nav.tabs; go(Place.tab(t[(t.indexOf(id) + (if (back) t.size - 1 else 1)) % t.size], library)) }
    /** Android's Back first ends typing or a selection. */
    fun stepOutOfTool(): Boolean { val t = (nav.place as? Place.Note)?.let { tabs[it.id] } ?: return false; if (t.text != null) { finishText(this, t); return true }; if (t.controller.select.selection != null) { t.controller.select.clear(); return true }; return false }
    /** One level up (NAV-5). */
    fun back() = setNavigation(nav.back(library))
    val backLabel get() = "Back to ${nav.upName(library)}"

    /** Folders above a place are opened in the hierarchy, so that the user sees where they are. */
    private fun expand(id: Id) { val path = library[id]?.let(library::path)?.map { it.id }.orEmpty(); scope.launch { s.prefs.update { it.copy(expanded = it.expanded + path) } } }
    fun toggle(id: Id) { scope.launch { s.prefs.update { it.copy(expanded = if (id in it.expanded) it.expanded - id else it.expanded + id) } } }

    /** The folder or lecture where new things go (NAV-10). */
    val here: NodeState? get() = when (val p = nav.place) { is Place.Inside -> library[p.id]; is Place.Tab -> library[p.id]?.let(library::parentOf); else -> null }

    // ---- open notes

    /** The note as it is before the user writes (SAVE-4). [o]: from the moment it was opened, because on a slow computer there can be new strokes before this is done. */
    internal suspend fun keepOpening(id: Id, o: Opening) { if ((store.history(id).firstOrNull { it.atMs <= o.atMs }?.atMs ?: 0) < HybridClock.ms(o.changed)) store.addHistory(id, HistoryPoint.Reason.SessionStart, o.seen, o.atMs) }

    fun openTab(id: Id): NoteTab = tabs.getOrPut(id) {
        val note = OpenNote(id, store, scope, errors, s.nowMs)
        val settings = s.prefs.settings.value
        val c = NoteController(note, scope, s.workers, s.workerCount, errors, s.nowMs, { pictures }, { texts }).also { it.preview = previews::of }
        val now = Opening(store.seen, s.nowMs(), library[id]?.changed ?: 0)
        run("The note could not be opened.", "opening a note") { note.load(); keepOpening(id, now) }
        scope.launch { note.saveState.collect { saving = tabs.values.map { t -> t.note.saveState.value }.maxOrNull() ?: SaveState.Saved } }
        // With a mouse, things are mostly looked at and moved. The pen writes on the tablet.
        if (!s.platform.isTablet) c.tool = Tool.Lasso
        NoteTab(note, c).also { t -> applySettings(this, listOf(t)); c.onPress = { p, x, y -> pressText(this, t, p, x, y) }; c.onPulled = { addNextPage(this, t) } }
    }

    fun closeTab(id: Id) { setNavigation(nav.closeTab(id, library)); (nav.place as? Place.Note)?.let { openTab(it.id) }; pdfs.remove(id); closeNote(id) }

    /** Leaving a note saves it, then removes it from memory. If saving fails, it stays (PERF-6). */
    private fun closeNote(id: Id) {
        val t = tabs[id] ?: return
        scope.launch { if (t.note.flush()) { t.controller.close(); tabs.remove(id) } }
    }

    /** Before the app goes to the background or closes. */
    suspend fun saveEverything(): Boolean { for (t in tabs.values) t.text?.let { saveText(this, t, it) }; return tabs.values.toList().map { it.note.flush() }.all { it } }

    // ---- changing things

    fun create(name: String, block: suspend () -> Id, then: (Id) -> Unit = {}) = run("“$name” could not be created.", "creating an item") {
        val id = block(); here?.let { expand(it.id) }; then(id)
    }

    fun delete(n: NodeState) = run("The item could not be moved to the bin.", "deleting") {
        s.organizer.delete(n.id)
        toasts.show("“${n.name}” is in the bin", "Undo") { restore(n.id, n.name) }
    }
    fun restore(id: Id, name: String) = run("The item could not be restored.", "restoring") { if (library.all[id] == null) return@run toasts.show("“$name” was already deleted permanently"); s.organizer.restore(id); toasts.show("“$name” restored on all devices") }
    fun restore(item: BinItem) = run("The item could not be restored.", "restoring") {
        item.item?.let { s.study.restore(it); refreshBin(); return@run toasts.show("The question was restored on all devices") }
        item.import?.let { s.study.restoreImport(it.id); refreshBin(); return@run toasts.show("The import was restored on all devices") }
        val p = item.page ?: return@run Unit.also { restore(item.id, item.node!!.name) }
        s.organizer.restorePage(p); refreshBin(); toasts.show("“Page ${item.pageNumber}” restored on all devices")
    }
    /** Between two other folders, here or in another folder (ORG-7). */
    fun placeFolder(id: Id, parent: Id?, before: Id?) = run("The folder could not be moved.", "changing the order of folders") {
        val n = library[id] ?: return@run; val away = library.parentOf(n)?.id != parent; s.organizer.placeFolder(id, parent, before)
        if (away) toasts.show("“${n.name}” moved to ${library[parent]?.name ?: "the top level"}")
    }
    /** Not only into the bin but gone, on all devices (BIN-7). [ids]: what the user was asked about, and nothing that came into the bin since then. */
    fun deleteForGood(ids: Set<Id>, name: String?) = run("The bin could not be emptied.", "deleting for good") {
        val n = toasts.during(if (ids.size > 1) "Deleting ${ids.size} items…" else "Deleting…", 400) { s.bin.deleteForGood(ids) }; refreshBin()
        toasts.show(if (n == 0) "Nothing was deleted. It isn’t in the bin any more." else if (name != null) "“$name” deleted permanently" else "${plural(n, "item")} deleted permanently")
    }
    fun move(id: Id, to: Id?) = run("The item could not be moved.", "moving") { val n = library[id] ?: return@run; s.organizer.move(id, to); toasts.show("“${n.name}” moved to ${library[to]?.name ?: "the top level"}") }

    /** For parts of the screen that read notes by themselves: they belong to the app too, so that closing waits for them. */
    suspend fun <T> read(block: suspend () -> T): T { if (finishing) awaitCancellation(); val d = scope.async { block() }; try { return d.await() } finally { d.cancel() } }
    private var finishing = false

    /** Before the database is closed: waits until nothing in the background reads from it any more. */
    suspend fun finish() {
        finishing = true
        for (t in tabs.values) t.controller.close(); tabs.clear()
        val me = currentCoroutineContext().job; fun Job.hasMe(): Boolean = this === me || children.any { it.hasMe() }
        val others = scope.coroutineContext.job.children.filter { !it.hasMe() }.toList(); others.forEach { it.cancel() }; withTimeoutOrNull(5000) { others.joinAll() }
    }
}

/** What was known when a note was opened. [changed]: its newest change then. */
internal class Opening(val seen: app.notetaking.domain.model.Seen, val atMs: Long, val changed: Long)
