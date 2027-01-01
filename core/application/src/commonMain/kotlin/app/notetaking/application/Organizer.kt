package app.notetaking.application

import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*

/** Creating, naming, moving and deleting folders, lectures, notes and everything else in the hierarchy. */
class Organizer(private val store: Store, private val nowMs: () -> Long) {
    private val library get() = store.library.value

    private suspend fun create(c: Change.NodeCreate, vararg more: (Id) -> Draft): Id {
        val id = newId()
        store.commit(listOf(nodeDraft(id, c.copy(createdMs = nowMs()))) + more.map { it(id) })
        return id
    }

    suspend fun folder(name: String, parent: Id?, color: String) = create(Change.NodeCreate(NodeType.Folder, parent, name.trim().ifEmpty { "New folder" }, color))
    suspend fun lecture(name: String, parent: Id?) = create(Change.NodeCreate(NodeType.Lecture, parent, name.trim().ifEmpty { "New lecture" }))
    /** A note of type "Slides" starts with no pages (PDF-2). */
    suspend fun note(name: String, parent: Id?, first: PageType): Id = create(
        Change.NodeCreate(NodeType.Note, parent, name.trim().ifEmpty { "New note" }),
        *(if (first == PageType.Slide) emptyArray() else arrayOf<(Id) -> Draft>({ note -> val p = newId(); Draft(note, p, p, Change.PageCreate(Order.between(null, null, store.device.take(3)), first, Edits.firstRect(first))) })),
    )
    /** A note that is one surface without edges (PAGE-15). */
    suspend fun board(name: String, parent: Id?): Id = create(Change.NodeCreate(NodeType.Note, parent, name.trim().ifEmpty { "New whiteboard" }), { note -> val p = newId(); Draft(note, p, p, Change.PageCreate(Order.between(null, null, store.device.take(3)), PageType.Custom, Edits.BOARD)) })
    suspend fun file(type: NodeType, name: String, parent: Id?, file: FileRef) = create(Change.NodeCreate(type, parent, name, file = file))
    suspend fun aiNote(title: String, parent: Id, text: String) = create(Change.NodeCreate(NodeType.AiNote, parent, title.trim().ifEmpty { "AI note" }, text = text))
    suspend fun savedShape(name: String, objects: List<Content>) = create(Change.NodeCreate(NodeType.Shape, null, name, objects = objects))

    suspend fun rename(id: Id, name: String) { if (name.isNotBlank() && library[id]?.name != name.trim()) store.commit(listOf(nodeDraft(id, Change.NodeName(name.trim())))) }
    suspend fun color(id: Id, color: String) { store.commit(listOf(nodeDraft(id, Change.NodeColor(color)))) }
    /** An empty prompt removes it (ORG-6). */
    suspend fun prompt(id: Id, prompt: String) { store.commit(listOf(nodeDraft(id, Change.NodePrompt(prompt.trim().ifEmpty { null })))) }
    /** Texts and files of the prompts that changed, in one step, so that a file never arrives without its text. */
    suspend fun prompts(id: Id, changes: List<Change>) { if (changes.isNotEmpty()) store.commit(changes.map { nodeDraft(id, it) }) }
    /** [from]: the versions that this text was made from. Others stay next to it (MERGE-5). */
    suspend fun aiText(id: Id, text: String, from: List<OpId>) { if (library[id] != null) store.commit(listOf(nodeDraft(id, Change.TextSet(RichText(text), from)))) }

    /** Where [n] can go. A lecture holds notes and files, never folders or other lectures, and nothing goes into itself (NAV-11). */
    fun canMove(n: NodeState, to: NodeState?): Boolean = when {
        library.parentOf(n)?.id == to?.id -> false
        to == null -> n.type == NodeType.Folder || n.type == NodeType.Lecture || n.type == NodeType.Note
        library.path(to).any { it.id == n.id } -> false
        to.type == NodeType.Folder -> n.type == NodeType.Folder || n.type == NodeType.Lecture || n.type == NodeType.Note
        to.type == NodeType.Lecture -> n.type != NodeType.Folder && n.type != NodeType.Lecture
        else -> false
    }
    suspend fun move(id: Id, to: Id?) { val n = library[id] ?: return; if (canMove(n, library[to])) store.commit(listOf(nodeDraft(id, Change.NodeMove(to)))) }

    /** Whether folder [n] can be put between the things in [parent] (ORG-7). */
    fun canPlace(n: NodeState, parent: NodeState?) = n.type == NodeType.Folder && (parent == null || parent.type == NodeType.Folder && library.path(parent).none { it.id == n.id })

    /** Puts a folder in front of [before], or behind all other folders. Folders that nobody has placed keep the order of their names behind it, as far as possible. */
    suspend fun placeFolder(id: Id, parent: Id?, before: Id?) {
        val n = library[id] ?: return; if (!canPlace(n, library[parent])) return
        val others = library.children(parent, NodeType.Folder).filter { it.id != id }; val at = others.indexOfFirst { it.id == before }.let { if (it < 0) others.size else it }
        if (n.parent == parent && library.children(parent, NodeType.Folder).let { all -> val i = all.indexOfFirst { it.id == id }; i == at }) return
        val drafts = ArrayList<Draft>(); if (n.parent != parent) drafts += nodeDraft(id, Change.NodeMove(parent))
        // Everything in front needs a place too. Those that have one come first already.
        val mark = store.device.take(3); val end = others.getOrNull(at)?.order; var last = others.take(at).lastOrNull { it.order != null }?.order
        if (last != null && end != null && last >= end) {
            // Two folders at the same place: one came back from somewhere else, or both devices chose alike. Then all get a new one.
            last = null
            for (x in others.take(at).map { it.id } + id + others.drop(at).map { it.id }) { last = Order.between(last, null, mark); drafts += nodeDraft(x, Change.NodeOrder(parent, last)) }
        } else {
            for (o in others.take(at)) if (o.order == null) { last = Order.between(last, null, mark); drafts += nodeDraft(o.id, Change.NodeOrder(parent, last)) }
            drafts += nodeDraft(id, Change.NodeOrder(parent, Order.between(last, end, mark)))
        }
        store.commit(drafts)
    }

    // ---- the bin

    suspend fun delete(id: Id) { store.commit(listOf(nodeDraft(id, Change.Bin(true, nowMs(), seen = store.seen)))) }

    /** Back to its place on both devices. When a folder above is in the bin too, it comes back as well (BIN-2). */
    suspend fun restore(id: Id) {
        val n = library.all[id] ?: return
        store.commit(library.path(n).filter { it.isBinned }.map { nodeDraft(it.id, Change.Bin(false, nowMs())) })
    }
    suspend fun restorePage(p: PageState) {
        val note = library.all[p.note]
        store.commit(listOf(pageDraft(p, Change.Bin(false, nowMs()))) + note?.let(library::path).orEmpty().filter { it.isBinned }.map { nodeDraft(it.id, Change.Bin(false, nowMs())) })
    }
}

/** One line in the bin. */
class BinItem(val id: Id, val node: NodeState?, val page: PageState?, val pageNumber: Int, val daysLeft: Int, /** A deleted question or flashcard. */ val item: ItemState? = null, /** An import that was taken back, with everything in it. */ val import: ImportState? = null) {
    val lecture get() = item?.lecture ?: import?.lecture
}

/**
 * Knows how long things have been in the bin, and deletes them for good after 30 days (BIN-3).
 *
 * The time counts from when this device learned about the deletion, on its own clock, because the other device's clock
 * can be wrong. Nothing is deleted for good while operations are missing.
 */
class BinKeeper(private val store: Store, private val prefs: Prefs, private val nowMs: () -> Long) {
    /** [ids]: with the time of the deletion as the operations know it. A clock that is behind must not make something look old when it is right again. */
    private suspend fun since(ids: Map<Id, Long>): Map<Id, Long> {
        val known = prefs.binnedSince()
        val now = ids.mapValues { (id, deleted) -> known[id] ?: maxOf(nowMs(), deleted) }
        if (now != known) prefs.setBinnedSince(now)
        return now
    }

    suspend fun items(): List<BinItem> {
        val library = store.library.value; val nodes = library.bin
        val pages = store.binnedPages().filter { p -> library.all[p.note] != null }
        // Questions of a lecture that is in the bin itself are listed with it.
        val imports = store.imports().filter { it.isBinned && library[it.lecture] != null }; val gone = imports.mapTo(HashSet()) { it.id }
        val items = store.binnedItems().filter { library[it.lecture] != null && it.made!!.value.import !in gone }
        val since = since(nodes.associate { it.id to HybridClock.ms(it.bin!!.stamp.time) } + pages.associate { it.id to HybridClock.ms(it.bin!!.stamp.time) } + imports.associate { it.id to HybridClock.ms(it.bin!!.stamp.time) } + items.associate { it.id to HybridClock.ms(it.bin!!.stamp.time) })
        fun left(id: Id) = (DAYS - (nowMs() - since.getValue(id)) / DAY_MS).toInt().coerceIn(0, DAYS)
        return (nodes.map { BinItem(it.id, it, null, 0, left(it.id)) to it.bin!!.value.atMs } + pages.map { p ->
            BinItem(p.id, null, p, store.pages(p.note).count { it.isShown && PageState.PAGE_ORDER.compare(it, p) < 0 } + 1, left(p.id)) to p.bin!!.value.atMs
        } + imports.map { BinItem(it.id, null, null, 0, left(it.id), import = it) to it.bin!!.value.atMs } + items.map { BinItem(it.id, null, null, 0, left(it.id), item = it) to it.bin!!.value.atMs }).sortedByDescending { it.second }.map { it.first }
    }

    /**
     * False for a day after the clock has jumped by more than a week. Either nobody used the app, then it does not matter,
     * or the clock is wrong, and everything in the bin would be gone at once.
     */
    private suspend fun clockIsSteady(): Boolean {
        val now = nowMs(); val (last, jumped) = prefs.binClock() ?: (now to 0L)
        val jump = if (kotlin.math.abs(now - last) > 7 * DAY_MS) now else jumped
        prefs.setBinClock(now to jump); return kotlin.math.abs(now - jump) >= DAY_MS
    }

    /** Returns how many items are gone for good now. Call at the start, once a day, and after a complete sync. */
    suspend fun purgeOld(): Int = if (store.seen.hasGaps || !clockIsSteady()) 0 else purge(items().filter { it.daysLeft <= 0 })

    /**
     * The user deletes these for good, without waiting for the 30 days (BIN-7). Only what still is in the bin goes:
     * the other device can have restored something while the question was on the screen.
     */
    suspend fun deleteForGood(ids: Set<Id>): Int {
        if (store.seen.hasGaps) throw ExpectedProblem("Some changes from another device are still missing here. Sync first, then try again. Nothing was deleted.")
        return purge(items().filter { it.id in ids })
    }

    private suspend fun purge(old: List<BinItem>): Int {
        if (old.isEmpty()) return 0
        val seen = store.seen; val library = store.library.value
        val drafts = old.flatMap { i ->
            if (i.page != null) listOf(pageDraft(i.page, Change.Purge(seen))) else if (i.item != null) listOf(nodeDraft(i.id, Change.Purge(seen)))
            else if (i.import != null) (listOf(i.id) + store.items(i.import.lecture).filter { it.made!!.value.import == i.id }.map { it.id }).map { nodeDraft(it, Change.Purge(seen)) }
            else (listOf(i.node!!) + library.inside(i.node)).map { nodeDraft(it.id, Change.Purge(seen)) }
        }.distinctBy { it.target }
        store.commit(drafts)
        return old.size
    }

    companion object { const val DAYS = 30; const val DAY_MS = 86_400_000L }
}
