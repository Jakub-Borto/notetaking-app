package app.notetaking.application

import app.notetaking.domain.Ranges
import app.notetaking.domain.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Something that was deleted on another device, while this one has new work in it. The user decides (SYNC3-9). */
@Serializable
data class DeletedWork(
    val id: Id, /** Set for a page. */ val note: Id? = null, val name: String, /** The ID of the device that deleted it. */ val device: String, val atMs: Long,
    /** It was not only in the bin, but gone. It came back into the bin because of the new work (BIN-5). */ val forGood: Boolean,
    /** The newest change here, and what is new. [other]: changes that are none of these, such as moved or erased things. */
    val changedMs: Long, val notes: Int = 0, val pages: Int = 0, val strokes: Int = 0, val texts: Int = 0, val pictures: Int = 0, val questions: Int = 0, val other: Int = 0,
)

/**
 * Notices when another device has deleted something in which this device has work that the other one did not know.
 * It works the same for OneDrive and quick sync, because both write through the store. What waits for an answer is saved,
 * so that closing the app does not lose the question. Without an answer it stays in the bin.
 */
class DeletionWatch(private val store: Store) {
    private val waiting = MutableStateFlow<List<DeletedWork>>(emptyList())
    val open: StateFlow<List<DeletedWork>> = waiting

    suspend fun load() { store.setting(KEY)?.let { t -> try { waiting.value = json.decodeFromString(LIST, t) } catch (e: IllegalArgumentException) { store.setSetting(KEY, null) } }; tidy() }
    private suspend fun set(l: List<DeletedWork>) { if (l == waiting.value) return; waiting.value = l; store.setSetting(KEY, if (l.isEmpty()) null else json.encodeToString(LIST, l)) }

    /** Decided, or closed without deciding. */
    suspend fun done(ids: Set<Id>) = set(waiting.value.filter { it.id !in ids })

    /** Somebody has restored it meanwhile, or it is gone: there is nothing to decide any more. */
    private suspend fun tidy() { val l = store.library.value; set(waiting.value.filter { w -> if (w.note == null) l.all[w.id]?.isBinned == true else l[w.note] != null && store.page(w.id)?.isBinned == true }) }

    /** After every change that came from another device. */
    suspend fun check(c: Committed) {
        if (!c.fromOther) { if (waiting.value.isNotEmpty() && c.changes.ops.any { it.change is Change.Bin || it.change is Change.Purge }) tidy(); return }
        val mine = listOf(store.device) + store.former(); val here = c.changes.ops.mapNotNullTo(HashSet()) { o -> o.id.takeIf { it.device in mine } }; val found = ArrayList<DeletedWork>()
        for (o in c.changes.ops) {
            if (o.id.device in mine) continue
            val change = o.change
            if (change is Change.Bin && change.binned && !change.quiet) look(o, change.seen, false, mine, here)?.let(found::add)
            else if (change is Change.Purge && c.changes.revivals.any { it.target == o.target }) look(o, change.seen, true, mine, here)?.let(found::add)
        }
        if (found.isNotEmpty()) {
            val all = (waiting.value.filter { w -> found.none { it.id == w.id } } + found.groupBy { it.id }.map { (_, l) -> l.last() })
            // A note in a deleted folder belongs to the folder's question.
            val ids = all.filter { it.note == null }.mapTo(HashSet()) { it.id }; val library = store.library.value
            set(all.filter { w -> val n = library.all[w.note ?: w.id]; n == null || library.path(n).none { it.id in ids && it.id != w.id } }.sortedByDescending { it.atMs })
        }
        tidy()
    }

    private suspend fun look(o: Op, seen: Seen?, forGood: Boolean, mine: List<String>, except: Set<OpId>): DeletedWork? {
        val library = store.library.value; val isPage = o.page.isNotEmpty()
        val node = if (isPage) library.all[o.note] else library.all[o.target]; if (node == null) return null
        val inside = if (isPage) emptySet() else (listOf(node) + library.inside(node)).mapTo(HashSet()) { it.id }
        val new = mine.flatMap { d -> unknown(d, seen, o.time) }.filter { x -> x.id !in except && x.kind !in Change.QUIET_KINDS && x.change !is Change.Bin && x.change !is Change.Purge && if (isPage) x.page == o.target else x.note.ifEmpty { x.target } in inside }
        if (new.isEmpty()) return null
        var notes = 0; var pages = 0; var strokes = 0; var texts = 0; var pictures = 0; var questions = 0; val touched = HashSet<Id>(); val made = HashSet<Id>()
        for (x in new) when (val c = x.change) {
            is Change.NodeCreate -> { made += x.target; if (c.type == NodeType.Note) notes++ else touched += x.target }
            is Change.PageCreate -> { made += x.target; pages++ }
            is Change.ObjectAdd -> { made += x.target; if (c.content.text != null) texts++ else if (c.content.image != null) pictures++ else strokes++ }
            is ItemCreate -> questions++
            is ImportCreate -> {}
            else -> touched += x.target
        }
        return DeletedWork(o.target, o.note.takeIf { isPage }, node.name, o.id.device, HybridClock.ms(o.time), forGood, HybridClock.ms(new.maxOf { it.time }), notes, pages, strokes, texts, pictures, questions, (touched - made).size)
    }

    /** What device [d] made and the deleting device did not know. An older version does not say what it knew: then what is newer than the deletion. */
    private suspend fun unknown(d: String, seen: Seen?, time: Long): List<Op> {
        val own = store.seen.devices[d] ?: return emptyList()
        val open = if (seen != null) own.minus(seen.devices[d] ?: Ranges.EMPTY) else own.pairs().lastOrNull()?.let { (a, b) -> Ranges(longArrayOf(maxOf(a, b - 5000), b)) } ?: Ranges.EMPTY; val out = ArrayList<Op>()
        for ((a, b) in open.pairs()) { var at = a; while (at <= b) { val l = store.opsOf(d, at, 2000); if (l.isEmpty()) break; l.filterTo(out) { it.id.seq <= b && (seen != null || it.time > time) }; at = l.last().id.seq + 1 } }
        return out
    }

    private companion object { const val KEY = "deletedWork"; val LIST = ListSerializer(DeletedWork.serializer()); val json = Json { ignoreUnknownKeys = true } }
}
