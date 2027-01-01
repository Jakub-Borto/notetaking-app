package app.notetaking.application

import app.notetaking.domain.Ranges
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.edit.Restoring
import app.notetaking.domain.merge.MemoryTables
import app.notetaking.domain.merge.Reducer
import app.notetaking.domain.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Goes back to a backup (BACK-8). The database is never replaced. What is different is written as new changes: what is
 * missing comes back, what was changed gets its old state, and what is new since then goes to the bin. So it reaches the
 * other devices like any other change, and all of them end up the same.
 *
 * Answers and study time that came later stay.
 */
class Restorer(private val store: Store, private val nowMs: () -> Long) {
    /** [then]: the backup, opened as a store of its own. */
    suspend fun restore(then: Store, at: (Float) -> Unit = {}): List<Op> {
        val drafts = difference(then, at); val seen = store.seen
        val made = store.commit(drafts)
        remember(seen, made.maxOfOrNull { it.time } ?: (nowMs() shl 16))
        return made
    }

    private suspend fun since(then: Seen): List<Op> = store.seen.devices.flatMap { (d, r) ->
        r.minus(then.devices[d] ?: Ranges.EMPTY).pairs().flatMap { (a, b) -> val out = ArrayList<Op>(); var at = a; while (at <= b) { val l = store.opsOf(d, at, 5000); if (l.isEmpty()) break; l.filterTo(out) { it.id.seq <= b }; at = l.last().id.seq + 1 }; out }
    }

    private suspend fun difference(then: Store, at: (Float) -> Unit): List<Draft> {
        val out = ArrayList<Draft>(); val old = then.library.value.all; val now = store.library.value.all.filterValues { it.exists }; val ms = nowMs(); val new = since(then.seen); val seen = store.seen
        fun depth(n: NodeState): Int { var k = 0; var p = n.parent; while (p != null && k < 1000) { k++; p = old[p]?.parent }; return k }
        // ---- folders, lectures, notes and files. What contains others comes first, so that no move makes a circle.
        // A folder around it that was deleted for good even then counts as none.
        val nodes = old.values.filter { it.exists }.sortedBy(::depth).map { t -> if (t.parent != null && old[t.parent]?.exists != true) t.copy(parent = null) else t }
        for (t in nodes) { val n = now[t.id]; if (n == null) out += again(t) else out += back(n, t, ms) }
        // What was made since then goes to the bin. Things inside it go along, so they are no entries of their own.
        val fresh = now.values.filter { it.id !in old && !it.isBinned }; val ids = fresh.mapTo(HashSet()) { it.id }
        for (n in fresh) if (n.parent == null || n.parent !in ids) out += nodeDraft(n.id, Change.Bin(true, ms, seen = seen))
        // ---- pages, only where something happened
        val touched = new.mapNotNullTo(HashSet()) { o -> o.note.ifEmpty { o.target }.takeIf { it in old } }; val notes = nodes.filter { it.type == NodeType.Note && (it.id in touched || it.id !in now) }
        for ((i, t) in notes.withIndex()) {
            at(i.toFloat() / notes.size); val was = then.pages(t.id).map { Restoring.PageThen(it, then.objects(it.id)) }; val here = if (t.id in now) store.pages(t.id).map { Restoring.PageThen(it, store.objects(it.id)) } else emptyList()
            out += Restoring.drafts(here, was, ms, seen); val have = here.mapTo(HashSet()) { it.page.id }
            // A page that was deleted for good is built again.
            for (p in was) if (p.page.id !in have) { out += Edits.revive(null, listOf(p.page to p.objects.sortedWith(ObjectState.DRAW_ORDER)), ms).filter { p.page.isBinned || it.change !is Change.Bin } }
        }
        // ---- questions
        val purged = new.filter { it.change is Change.Purge }.map { it.target }; val imports = then.imports().associateBy { it.id }; val importsNow = store.imports().associateBy { it.id }
        val lectures = touched + purged.mapNotNull { then.item(it)?.lecture ?: imports[it]?.lecture } + nodes.filter { it.id !in now }.map { it.id }
        for (l in lectures) {
            if (old[l]?.type != NodeType.Lecture) continue
            for (t in imports.values.filter { it.lecture == l }) { val n = importsNow[t.id]; if (n == null) { out += Draft(l, "", t.id, t.made!!.value); if (t.isBinned) out += Draft(l, "", t.id, ImportBin(true, ms)) } else if (n.isBinned != t.isBinned) out += Draft(l, "", t.id, ImportBin(t.isBinned, ms)) }
            for (n in importsNow.values.filter { it.lecture == l && it.id !in imports && !it.isBinned }) out += Draft(l, "", n.id, ImportBin(true, ms))
            val was = then.items(l).associateBy { it.id }; val here = store.items(l).associateBy { it.id }
            for (t in was.values) {
                val n = here[t.id]
                if (n != null) { if (n.isBinned != t.isBinned) out += Draft(l, "", t.id, ItemBin(t.isBinned, ms)); continue }
                out += Draft(l, "", t.id, t.made!!.value); if (t.isBinned) out += Draft(l, "", t.id, ItemBin(true, ms))
                for (a in then.answers(t.id)) { out += Draft(l, "", t.id, a.made!!.value); a.grade?.value?.let { g -> out += Draft(l, "", t.id, AnswerUpdate(a.id, grade = g)) }; a.scoreSet?.value?.let { v -> out += Draft(l, "", t.id, AnswerUpdate(a.id, score = v)) } }
            }
            for (n in here.values) if (n.id !in was && !n.isBinned && n.made!!.value.import in imports) out += Draft(l, "", n.id, ItemBin(true, ms))
        }
        val goal = then.study().goal; if (goal != store.study().goal) out += nodeDraft(StudyGoal.TARGET, StudyGoal(goal))
        at(1f); return out
    }

    /** Something that was deleted for good, as it was. */
    private fun again(t: NodeState) = Edits.revive(t, emptyList(), nowMs()).filter { t.isBinned || it.change !is Change.Bin }

    /** One value after the other, and only those that are different. */
    private fun back(n: NodeState, t: NodeState, ms: Long): List<Draft> = buildList {
        fun set(c: Change) { add(nodeDraft(n.id, c)) }
        if (n.name != t.name) set(Change.NodeName(t.name)); if (n.parent != t.parent) set(Change.NodeMove(t.parent)); t.color?.let { if (n.color != it) set(Change.NodeColor(it)) }; if (n.prompt != t.prompt) set(Change.NodePrompt(t.prompt))
        t.order?.let { if (n.order != it || n.parent != t.parent) set(Change.NodeOrder(t.parent, it)) }
        val text = t.text.sorted.firstOrNull()?.value; if (text != null && n.text.sorted.map { it.value } != listOf(text)) set(Change.TextSet(text, n.text.versions.keys.toList()))
        if (n.isBinned != t.isBinned) set(Change.Bin(t.isBinned, ms))
        if (n.isSubject != t.isSubject) set(SubjectMark(t.isSubject)); if (n.limit != t.limit) set(SubjectLimit(t.limit)); if (n.quizPrompt != t.quizPrompt) set(PromptOf(PromptOf.QUIZ, t.quizPrompt)); if (n.morePrompt != t.morePrompt) set(PromptOf(PromptOf.MORE, t.morePrompt))
        for (u in n.promptFiles.keys + t.promptFiles.keys) if (n.promptFile(u) != t.promptFile(u)) set(t.promptFile(u) ?: PromptFile(u))
        if (n.queueSet?.value != t.queueSet?.value) set(t.queueSet?.value ?: QueueIn(false, ms)); t.placeSet?.value?.let { if (n.placeSet?.value != it) set(it) }; t.startSet?.value?.let { if (n.startSet?.value != it) set(it) }
        for ((id, r) in n.resets) { val was = t.resets[id]?.value; if (was == null) { if (!r.value.undone) set(r.value.copy(undone = true)) } else if (was != r.value) set(was) }
    }

    // ---- what comes later, but is older

    @Serializable private data class NodeThen(val id: Id, val name: String, val parent: Id?, val color: String?, val prompt: String?, val binned: Boolean)
    /** A restoring that this device did: what it knew, when it was, and how everything was afterwards. */
    @Serializable private data class Done(val time: Long, val seen: Map<String, List<Long>>, val nodes: List<NodeThen>)
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun remember(seen: Seen, time: Long) {
        val all = store.library.value.all.values.filter { it.exists }.map { NodeThen(it.id, it.name, it.parent, it.color, it.prompt, it.isBinned) }
        store.setSetting(KEY, json.encodeToString(Done.serializer(), Done(time, seen.devices.mapValues { it.value.ends.toList() }, all)))
    }

    /**
     * Another device was offline and now sends changes from before the restoring. They must not undo it: whatever they
     * deleted or changed is set back. New notes and strokes in them stay, because nothing may be lost. Only the device that
     * did the restoring does this, so that it does not happen twice.
     */
    suspend fun check(c: Committed) {
        if (!c.fromOther) return
        val done = store.setting(KEY)?.let { try { json.decodeFromString(Done.serializer(), it) } catch (e: IllegalArgumentException) { null } } ?: return
        if (nowMs() - HybridClock.ms(done.time) > DAYS * 86_400_000L) return store.setSetting(KEY, null)
        val seen = Seen(done.seen.mapValues { Ranges(it.value.toLongArray()) }); val mine = store.device
        val late = c.changes.ops.filter { it.id.device != mine && it.time < done.time && it.id !in seen }; if (late.isEmpty()) return
        val ids = late.mapTo(HashSet()) { it.id }; val out = ArrayList<Draft>(); val ms = nowMs(); val all = store.library.value.all; val then = done.nodes.associateBy { it.id }
        for (id in late.filter { it.note.isEmpty() || it.note == it.target }.mapTo(LinkedHashSet()) { it.target }) {
            val n = all[id]?.takeIf { it.exists } ?: continue; val t = then[id] ?: continue; fun won(x: Latest<*>?) = x != null && x.stamp.op in ids
            if (won(n.nameSet) && n.name != t.name) out += nodeDraft(id, Change.NodeName(t.name)); if (won(n.colorSet) && t.color != null && n.color != t.color) out += nodeDraft(id, Change.NodeColor(t.color)); if (won(n.promptSet) && n.prompt != t.prompt) out += nodeDraft(id, Change.NodePrompt(t.prompt))
            if (won(n.bin) && n.isBinned != t.binned) out += nodeDraft(id, Change.Bin(t.binned, ms)); if (n.parent != t.parent && late.any { it.target == id && it.change is Change.NodeMove }) out += nodeDraft(id, Change.NodeMove(t.parent))
        }
        for (note in late.mapNotNullTo(LinkedHashSet()) { o -> o.note.takeIf { it.isNotEmpty() && o.kind !in Change.STUDY_KINDS } }) {
            if (note !in then) continue
            // The note without what came late: that is how it should be, plus what is new in it.
            val without = MemoryTables().also { m -> Reducer(m, "restore", nowMs).apply(store.noteOpsAt(note, store.seen).filter { it.id !in ids }) }
            val was = without.pagesOf(note).filter { it.exists }.map { Restoring.PageThen(it, without.objectsOn(it.id)) }; val now = store.pages(note).map { Restoring.PageThen(it, store.objects(it.id)) }
            out += Restoring.drafts(now, was, ms, store.seen, keepNew = true)
        }
        if (out.isNotEmpty()) store.commit(out)
    }

    private companion object { const val KEY = "restored"; const val DAYS = 60 }
}
