package app.notetaking.domain.merge

import app.notetaking.domain.Ranges
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*

/** The current state and the log. The database implements it, and so does a simple version in memory for tests. */
interface Tables {
    /** Adds an operation to the log. False when it was already there. */
    fun insert(op: Op): Boolean
    fun node(id: Id): NodeState?
    fun page(id: Id): PageState?
    fun obj(id: Id): ObjectState?
    fun put(s: NodeState)
    fun put(s: PageState)
    fun put(s: ObjectState)
    fun item(id: Id): ItemState?
    fun import(id: Id): ImportState?
    fun answer(id: Id): AnswerState?
    fun put(s: ItemState)
    fun put(s: ImportState)
    fun put(s: AnswerState)
    fun putTime(id: Id, t: StudyTime)
    fun goal(): Latest<StudyGoal>?
    fun put(goal: Latest<StudyGoal>)
    fun nodes(): List<NodeState>
    fun pagesOf(note: Id): List<PageState>
    fun objectsOn(page: Id): List<ObjectState>
    /** All operations that create or move folders, lectures and notes. */
    fun treeOps(): List<Op>
    /** What purges have declared void for a node, page or note. */
    fun voided(target: Id): Seen?
    fun putVoided(target: Id, seen: Seen)
    /** Everything in the log that belongs to a node, note or page, except purges. */
    fun opsIn(target: Id): List<Op>
    /** Removes operations from the log (they still count as received) and the states of everything in [target], also its questions and their answers. */
    fun drop(target: Id, ops: List<Op>)
}

/** Something that was purged elsewhere while this device had new work in it. [drafts] bring it back into the bin (BIN-5). */
class Revival(val target: Id, val name: String, val drafts: List<Draft>)

class Changes {
    val ops = ArrayList<Op>()
    val nodes = LinkedHashSet<Id>()
    val pages = LinkedHashSet<Id>()
    val objects = LinkedHashSet<Id>()
    val revivals = ArrayList<Revival>()
    /** Questions, answers, study time or the goal. Lectures and folders are in [nodes]. */
    var study = false
    val notes: Set<Id> get() = ops.mapNotNullTo(LinkedHashSet()) { o -> o.note.ifEmpty { null }.takeIf { o.kind !in Change.STUDY_KINDS } }
}

/**
 * Applies operations to the state. This is the only code that changes it, for the user's own edits and for those from
 * the other device. The result does not depend on the order, on repetitions or on gaps: it is always what the
 * operations in the log add up to, without the void ones.
 */
class Reducer(private val t: Tables, private val device: String, private val nowMs: () -> Long, /** Names this device had before. */ private val former: Set<String> = emptySet()) {
    private fun mine(op: OpId?) = op != null && (op.device == device || op.device in former)

    fun apply(ops: List<Op>): Changes {
        val done = Changes()
        val fresh = ops.filter { t.insert(it) }
        done.ops += fresh
        val purges = fresh.filter { it.change is Change.Purge }
        val valid = fresh.filter { it.change !is Change.Purge && !isVoid(it) }
        val void = fresh.filter { it.change !is Change.Purge && isVoid(it) }
        if (void.isNotEmpty()) void.groupBy { it.target }.forEach { (target, list) -> t.drop("", list); done.objects += target }
        build(valid, done)
        if (purges.isNotEmpty()) purge(purges, done)
        return done
    }

    /** Builds states again from operations that are in the log already. The old states must be gone. */
    fun rebuild(ops: List<Op>): Changes = Changes().also { build(ops, it) }

    /** Operations that are in the log already, but that an older version of the app could not understand. Doing it twice changes nothing. */
    fun catchUp(ops: List<Op>): Changes = rebuild(ops.filterNot(::isVoid))

    private fun isVoid(op: Op) = sequenceOf(op.target, op.page, op.note).any { it.isNotEmpty() && t.voided(it)?.contains(op.id) == true }

    private fun build(ops: List<Op>, done: Changes) {
        // Many operations often belong to one object, so states are written once at the end.
        val nodes = HashMap<Id, NodeState>(); val pages = HashMap<Id, PageState>(); val objects = HashMap<Id, ObjectState>()
        fun node(id: Id) = nodes[id] ?: t.node(id) ?: NodeState(id)
        var tree = false; val study = ArrayList<Op>()
        for (op in ops) {
            when {
                op.change == null -> {}
                op.kind in Change.STUDY_KINDS -> { study += op; continue }
                op.page.isEmpty() -> { nodes[op.target] = node(op.target).apply(op); if (op.kind in Change.TREE_KINDS) tree = true }
                op.page == op.target -> pages[op.target] = (pages[op.target] ?: t.page(op.target) ?: PageState(op.target)).apply(op)
                else -> objects[op.target] = (objects[op.target] ?: t.obj(op.target) ?: ObjectState(op.target)).apply(op)
            }
            // "Recent notes" follows the newest change inside a note.
            if (op.note.isNotEmpty()) node(op.note).let { if (op.time > it.changed) nodes[op.note] = it.copy(changed = op.time) }
        }
        nodes.values.forEach(t::put); pages.values.forEach(t::put); if (study.isNotEmpty()) { study(study); done.study = true }
        // A page can grow because of writing the other device had not seen, and shrink again when that is moved or erased.
        val rects = pages.keys.toMutableSet()
        for (o in objects.values) if (o.page !in rects) t.page(o.page)?.let { p -> if (p.isUnseen(o) || t.obj(o.id)?.let(p::isUnseen) == true) rects += o.page }
        objects.values.forEach(t::put)
        for (id in rects) t.page(id)?.let { p -> val q = p.withRect(t.objectsOn(id)); if (q !== p) t.put(q); done.pages += id }
        if (tree) replayTree(done)
        done.nodes += nodes.keys; done.pages += pages.keys; done.objects += objects.keys
    }

    private fun study(ops: List<Op>) {
        val items = HashMap<Id, ItemState>(); val imports = HashMap<Id, ImportState>(); val answers = HashMap<Id, AnswerState>()
        for (op in ops) when (val c = op.change) {
            is ItemCreate, is ItemBin -> items[op.target] = (items[op.target] ?: t.item(op.target) ?: ItemState(op.target, op.note)).apply(op)
            is ImportCreate, is ImportBin -> imports[op.target] = (imports[op.target] ?: t.import(op.target) ?: ImportState(op.target, op.note)).apply(op)
            is AnswerAdd -> answers[c.id] = (answers[c.id] ?: t.answer(c.id) ?: AnswerState(c.id, op.target, op.note)).apply(op)
            is AnswerUpdate -> answers[c.answer] = (answers[c.answer] ?: t.answer(c.answer) ?: AnswerState(c.answer, op.target, op.note)).apply(op)
            is StudyTime -> t.putTime(op.target, c)
            is StudyGoal -> t.put(newer(t.goal(), c, op.stamp))
            else -> {}
        }
        items.values.forEach(t::put); imports.values.forEach(t::put); answers.values.forEach(t::put)
    }

    private fun replayTree(done: Changes) {
        for ((id, parent) in Tree.parents(t.treeOps())) t.node(id)?.let { if (it.parent != parent) { t.put(it.copy(parent = parent)); done.nodes += id } }
    }

    private fun purge(purges: List<Op>, done: Changes) {
        // What this device would need to bring something back, collected before anything is removed.
        val before = LinkedHashMap<Id, () -> List<Draft>>()
        val names = HashMap<Id, String>(); val questions = HashSet<Id>()
        for (op in purges) {
            val target = op.target
            t.putVoided(target, (t.voided(target) ?: Seen()).union((op.change as Change.Purge).seen))
            if (target in before) continue
            val node = t.node(target)?.takeIf { it.exists }
            if (t.item(target) != null || t.import(target) != null) questions += target
            val pages = (if (op.page.isEmpty()) t.pagesOf(target) else listOfNotNull(t.page(target))).filter { it.exists }.map { it to t.objectsOn(it.id) }
            names[target] = node?.name ?: pages.firstOrNull()?.let { t.node(it.first.note)?.name } ?: ""
            before[target] = { Edits.revive(node, pages, nowMs()) }
        }
        val again = LinkedHashSet<Id>()
        for (target in before.keys) {
            val all = t.opsIn(target)
            val void = all.filter(::isVoid)
            if (void.isEmpty()) continue
            t.drop(target, void); if (void.any { it.kind in Change.STUDY_KINDS }) done.study = true
            val rest = all.filterNot(::isVoid)
            build(rest, done)
            // Only the author brings it back, so that it does not happen twice.
            // A question stays deleted, and only new questions bring back a lecture, not a new answer (DATA-3).
            if (target !in questions && rest.any { mine(it.id) && it.kind !in Change.QUIET_KINDS }) again += target
            done.nodes += target; done.pages += target
        }
        replayTree(done)
        // A folder also comes back when this device put something new into it.
        do {
            val more = before.keys.filter { f -> f !in again && t.node(f)?.exists != true && t.nodes().any { it.parent == f && (it.id in again || mine(it.made?.stamp?.op)) } }
            again += more
        } while (more.isNotEmpty())
        for (target in again) done.revivals += Revival(target, names[target].orEmpty(), before.getValue(target)())
    }
}

/** Keeps everything in memory. */
class MemoryTables : Tables {
    val log = LinkedHashMap<OpId, Op>()
    private val nodes = LinkedHashMap<Id, NodeState>(); private val pages = LinkedHashMap<Id, PageState>(); private val objects = LinkedHashMap<Id, ObjectState>()
    private val onPage = HashMap<Id, LinkedHashSet<Id>>()
    val items = LinkedHashMap<Id, ItemState>(); val imports = LinkedHashMap<Id, ImportState>(); val answers = LinkedHashMap<Id, AnswerState>(); val times = LinkedHashMap<Id, StudyTime>(); private var goal: Latest<StudyGoal>? = null
    private val received = HashMap<String, Ranges>()
    private val void = HashMap<Id, Seen>()
    val seen get() = Seen(received.toMap())

    fun receivedAll(s: Seen) { for ((d, r) in s.devices) received[d] = (received[d] ?: Ranges.EMPTY).union(r) }

    override fun insert(op: Op): Boolean {
        if (received[op.id.device]?.contains(op.id.seq) == true) return false
        log[op.id] = op; received[op.id.device] = (received[op.id.device] ?: Ranges.EMPTY).plus(op.id.seq, op.id.seq)
        return true
    }
    override fun node(id: Id) = nodes[id]
    override fun page(id: Id) = pages[id]
    override fun obj(id: Id) = objects[id]
    override fun put(s: NodeState) { nodes[s.id] = s }
    override fun put(s: PageState) { pages[s.id] = s }
    override fun put(s: ObjectState) { objects[s.id] = s; onPage.getOrPut(s.page) { LinkedHashSet() } += s.id }
    override fun item(id: Id) = items[id]
    override fun import(id: Id) = imports[id]
    override fun answer(id: Id) = answers[id]
    override fun put(s: ItemState) { items[s.id] = s }
    override fun put(s: ImportState) { imports[s.id] = s }
    override fun put(s: AnswerState) { answers[s.id] = s }
    override fun putTime(id: Id, t: StudyTime) { times[id] = t }
    override fun goal() = goal
    override fun put(goal: Latest<StudyGoal>) { this.goal = goal }
    override fun nodes() = nodes.values.toList()
    override fun pagesOf(note: Id) = pages.values.filter { it.note == note }
    override fun objectsOn(page: Id) = onPage[page].orEmpty().mapNotNull { objects[it] }
    override fun treeOps() = log.values.filter { it.kind in Change.TREE_KINDS }
    override fun voided(target: Id) = void[target]
    override fun putVoided(target: Id, seen: Seen) { void[target] = seen }
    override fun opsIn(target: Id) = log.values.filter { (it.target == target || it.page == target || it.note == target) && it.change !is Change.Purge }
    override fun drop(target: Id, ops: List<Op>) {
        ops.forEach { log.remove(it.id) }
        if (target.isEmpty()) return
        // Also pages that are only known from what is on them, because they have not arrived yet.
        val gone = (pages.values.filter { it.id == target || it.note == target }.map { it.id } + target + ops.map { it.page }.filter { it.isNotEmpty() }).toSet()
        for (p in gone) { onPage.remove(p)?.forEach(objects::remove); pages.remove(p) }
        nodes.remove(target)
        items.values.removeAll { it.id == target || it.lecture == target }; imports.values.removeAll { it.id == target || it.lecture == target }; answers.values.removeAll { it.item == target || it.lecture == target }
    }
}
