package app.notetaking.application

import app.notetaking.application.errors.ErrorCenter
import app.notetaking.domain.edit.PageObjects
import app.notetaking.domain.edit.UndoStep
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.merge.Reducer
import app.notetaking.domain.merge.Tables
import app.notetaking.domain.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What changed on a page, so that only that part is drawn again. */
class PageChange(val page: Id, /** Null: everything. */ val area: IntRect?, /** One new object on top of all others, which can simply be added to the picture. */ val onTop: ObjectState? = null)

enum class SaveState { Saved, Saving, Failed }

/**
 * A note that is open. Edits appear in memory at once and are written to the disk in the background, in order.
 * Nothing is forgotten before the disk has it: when saving fails, the changes stay here and are tried again.
 *
 * Everything here runs on the main thread.
 */
class OpenNote(val id: Id, private val store: Store, private val scope: CoroutineScope, private val errors: ErrorCenter, private val nowMs: () -> Long) {
    private val tables = NoteTables()
    private val reducer = Reducer(tables, store.device, nowMs)
    private val loaded = HashMap<Id, PageObjects>()
    private val loading = HashMap<Id, CompletableDeferred<PageObjects>>()
    /** Reached the disk while a page was being read. The page may have been read just before that. */
    private val writtenMeanwhile = ArrayList<Op>()
    private val undoSteps = ArrayDeque<UndoStep>(); private val redoSteps = ArrayDeque<UndoStep>()
    private val unsaved = ArrayDeque<List<Op>>()
    private var saving = false
    /** Undo steps can need pages that are not in memory. They run one after the other. */
    private val stepping = MutableStateFlow(false)

    /** The visible pages in order. A new list after every change. */
    val pages = MutableStateFlow<List<PageState>>(emptyList())
    /** Goes up with every change to undo and redo. */
    val undoState = MutableStateFlow(false to false)
    val saveState = MutableStateFlow(SaveState.Saved)
    /** The whole note has disappeared because it was deleted for good on the other device. */
    val isGone = MutableStateFlow(false)
    private val listeners = ArrayList<(PageChange) -> Unit>()
    fun listen(l: (PageChange) -> Unit): () -> Unit { listeners += l; return { listeners -= l } }

    suspend fun load() { for (p in store.pages(id)) tables.pages[p.id] = p; publish(); isLoaded.value = true }
    /** Before that, no pages only means that they have not been read yet. */
    val isLoaded = MutableStateFlow(false)

    // ---- pages in memory (PERF-2)

    fun objects(page: Id): PageObjects? = loaded[page]

    suspend fun loadPage(page: Id): PageObjects {
        loaded[page]?.let { return it }
        loading[page]?.let { return it.await() }
        val wait = CompletableDeferred<PageObjects>(); loading[page] = wait
        try {
            val objects = PageObjects(store.objects(page))
            // Changes that are still on their way to the disk belong to the page too.
            loaded[page] = objects
            for (ops in unsaved + listOf(writtenMeanwhile.toList())) for (op in ops) if (op.page == page && op.target != page) objects.put((objects[op.target] ?: ObjectState(op.target)).apply(op))
            wait.complete(objects)
            listeners.forEach { it(PageChange(page, null)) }
            return objects
        } catch (e: Throwable) { wait.completeExceptionally(e); throw e } finally { loading.remove(page); if (loading.isEmpty()) writtenMeanwhile.clear() }
    }

    /** Keeps only these pages in memory. Pages with changes that are not saved yet always stay (PERF-6). */
    fun keepOnly(pages: Set<Id>) {
        val busy = unsaved.flatMapTo(HashSet()) { ops -> ops.map { it.page } }
        loaded.keys.removeAll { it !in pages && it !in busy }
    }

    // ---- editing

    /** [join]: belongs to the same user action as the edit before, so that one undo takes back both. */
    fun edit(drafts: List<Draft>, undoable: Boolean = true, join: Boolean = false): List<Op> {
        if (drafts.isEmpty()) return emptyList()
        val ops = store.prepare(drafts)
        if (undoable) {
            val step = UndoStep.record(drafts, ops, tables, store.seen); val before = if (join) undoSteps.removeLastOrNull() else null
            undoSteps.addLast(before?.join(step) ?: step); redoSteps.clear()
        }
        apply(ops)
        save(ops)
        publishUndo()
        return ops
    }

    suspend fun undo() = step(undoSteps, redoSteps, false)
    suspend fun redo() = step(redoSteps, undoSteps, true)

    /** Returns the page where something changed, so that the screen can show it. */
    private suspend fun step(from: ArrayDeque<UndoStep>, to: ArrayDeque<UndoStep>, again: Boolean): Id? {
        if (stepping.value) return null
        val s = from.lastOrNull() ?: return null
        stepping.value = true
        try {
            for (p in s.pages) if (tables.pages.containsKey(p)) loadPage(p)
            from.remove(s)
            s.run(tables, again, nowMs()) { drafts -> store.prepare(drafts).also { ops -> apply(ops); save(ops) } }
            to.addLast(s)
            publishUndo()
            return s.pages.firstOrNull()
        } finally { stepping.value = false }
    }

    private fun publishUndo() { undoState.value = undoSteps.isNotEmpty() to redoSteps.isNotEmpty() }

    /** Actions that were made here. They are in memory already when the database reports them. */
    private val own = HashSet<Id>()

    /** Changes that were not made in this window of the note: from the other device, or for example a page restored from the bin. */
    suspend fun merged(c: Committed) {
        val ops = c.changes.ops.filter { it.note == id && it.group !in own }
        c.changes.ops.forEach { own -= it.group }
        if (c.changes.ops.any { it.target == id && it.change is Change.Purge } && store.pages(id).isEmpty()) { isGone.value = true; return }
        if (ops.isEmpty()) return
        if (loading.isNotEmpty()) writtenMeanwhile += ops
        apply(ops)
        for (o in ops) if (o.change is Change.Purge && o.target == o.page) forget(o.page)
        // The size of a page can depend on objects that are not in memory. The database knows them all.
        for (p in ops.mapTo(HashSet()) { it.page }) if (p !in loaded) store.page(p)?.let { tables.pages[p] = it }
        publish()
    }

    /**
     * A page was deleted for good. Undo must not show it again: it would only be on the screen, and what is written
     * on it would be lost. If it came back into the bin (BIN-5), everything stays.
     */
    private suspend fun forget(page: Id) {
        if (store.page(page)?.exists == true) return
        tables.pages.remove(page); loaded.remove(page)
        for (steps in listOf(undoSteps, redoSteps)) { val rest = steps.mapNotNull { it.without(page) }; steps.clear(); steps += rest }
        publishUndo()
    }

    private fun apply(ops: List<Op>) {
        tables.touched.clear()
        reducer.apply(ops)
        val changes = tables.touched.toList()
        if (ops.any { it.page == it.target }) publish()
        for (c in changes) listeners.forEach { it(c) }
    }

    private fun publish() { pages.value = tables.pages.values.filter { it.isShown }.sortedWith(PageState.PAGE_ORDER) }

    // ---- saving

    private fun save(ops: List<Op>) { ops.firstOrNull()?.let { own += it.group }; unsaved.addLast(ops); saveState.value = SaveState.Saving; saveNow() }

    fun saveNow() {
        if (saving || unsaved.isEmpty()) return
        saving = true
        scope.launch {
            try {
                while (unsaved.isNotEmpty()) {
                    val batch = unsaved.toList()
                    store.write(batch.flatten())
                    if (loading.isNotEmpty()) writtenMeanwhile += batch.flatten()
                    repeat(batch.size) { unsaved.removeFirst() }
                }
                saveState.value = SaveState.Saved
            } catch (e: Exception) {
                saveState.value = SaveState.Failed
                errors.report(e, "The last changes couldn't be saved.", "saving a note", "They are still on the page and in memory. The app will try again with your next change.") { saveNow() }
            } finally { saving = false }
        }
    }

    /** Waits until everything is on the disk. False when that failed: then the note must stay open (PERF-6). */
    suspend fun flush(): Boolean {
        saveNow()
        saveState.first { it != SaveState.Saving }
        return saveState.value == SaveState.Saved
    }

    val hasUnsaved get() = unsaved.isNotEmpty()
    val seen get() = store.seen

    /** The part of the tables that belongs to this note. The log stays in the database. */
    private inner class NoteTables : Tables {
        val pages = LinkedHashMap<Id, PageState>()
        val touched = ArrayList<PageChange>()
        override fun insert(op: Op) = true
        override fun node(id: Id): NodeState? = null
        override fun page(id: Id) = pages[id]
        override fun obj(id: Id): ObjectState? { for (p in loaded.values) p[id]?.let { return it }; return null }
        override fun put(s: NodeState) = Unit
        override fun put(s: PageState) { pages[s.id] = s }
        override fun put(s: ObjectState) {
            val page = loaded[s.page] ?: return
            val old = page.put(s)
            val wasShown = old?.isShown == true
            if (!wasShown && !s.isShown) return
            val area = if (wasShown && s.isShown) old!!.bounds.union(s.bounds) else if (wasShown) old!!.bounds else s.bounds
            val onTop = s.takeIf { !wasShown && page.near(s.bounds).lastOrNull() === s }
            touched += PageChange(s.page, area, onTop)
        }
        override fun nodes() = emptyList<NodeState>()
        override fun pagesOf(note: Id) = pages.values.toList()
        override fun objectsOn(page: Id) = loaded[page]?.all?.toList().orEmpty()
        override fun treeOps() = emptyList<Op>()
        override fun voided(target: Id): Seen? = null
        override fun putVoided(target: Id, seen: Seen) = Unit
        override fun opsIn(target: Id) = emptyList<Op>()
        override fun drop(target: Id, ops: List<Op>) = Unit
        // Questions never belong to a note.
        override fun item(id: Id): ItemState? = null
        override fun import(id: Id): ImportState? = null
        override fun answer(id: Id): AnswerState? = null
        override fun put(s: ItemState) = Unit
        override fun put(s: ImportState) = Unit
        override fun put(s: AnswerState) = Unit
        override fun putTime(id: Id, t: StudyTime) = Unit
        override fun goal(): Latest<StudyGoal>? = null
        override fun put(goal: Latest<StudyGoal>) = Unit
    }
}
