package app.notetaking.testkit

import app.notetaking.domain.edit.UndoStep
import app.notetaking.domain.edit.visibleLines
import app.notetaking.domain.merge.*
import app.notetaking.domain.model.*

/** A device without a screen, disk or network: the real domain code, with a clock that can be wrong. */
class SimDevice(val name: String, val clock: () -> Long, val t: Tables = MemoryTables(), private val seenBy: () -> Seen = { (t as MemoryTables).seen }) {
    private val maker = OpMaker(name, HybridClock(clock), 1)
    private val reducer = Reducer(t, name, clock)
    val seen get() = seenBy()
    /** Everything this device has ever made. It stays available to the others, like files in OneDrive. */
    val made = ArrayList<Op>()
    val undo = HashMap<Id, ArrayDeque<UndoStep>>(); val redo = HashMap<Id, ArrayDeque<UndoStep>>()
    private var ids = 0
    fun newId(): Id = "$name-${ids++}"

    fun act(drafts: List<Draft>, note: Id? = null): List<Op> {
        if (drafts.isEmpty()) return emptyList()
        val ops = maker.make(drafts, newId())
        if (note != null) { undo.getOrPut(note) { ArrayDeque() }.addLast(UndoStep.record(drafts, ops, t, seen)); redo.remove(note) }
        made += ops
        reducer.apply(ops)
        return ops
    }
    fun act(vararg d: Draft, note: Id? = null) = act(d.toList(), note)

    fun undo(note: Id) = step(note, undo, redo, false)
    fun redo(note: Id) = step(note, redo, undo, true)
    private fun step(note: Id, from: HashMap<Id, ArrayDeque<UndoStep>>, to: HashMap<Id, ArrayDeque<UndoStep>>, again: Boolean): Boolean {
        val s = from[note]?.removeLastOrNull() ?: return false
        val pairs = s.drafts(t, again, clock())
        val ops = maker.make(pairs.map { it.second }, newId())
        pairs.zip(ops) { (p, _), op -> p.last = op.id }
        made += ops; reducer.apply(ops)
        to.getOrPut(note) { ArrayDeque() }.addLast(s)
        return true
    }

    fun receive(ops: List<Op>): Changes {
        maker.saw(ops)
        val c = reducer.apply(ops)
        for (r in c.revivals) act(r.drafts)
        return c
    }

    fun missing(o: SimDevice) = o.made.filter { it.id !in seen }

    // ---- what the user would see

    fun nodes() = t.nodes().filter { it.exists }
    fun pages(note: Id) = t.pagesOf(note).filter { it.isShown }.sortedWith(PageState.PAGE_ORDER)
    fun objects(page: Id) = t.objectsOn(page).filter { it.isShown }.sortedWith(ObjectState.DRAW_ORDER)

    /** Everything visible, as text. Two devices are identical when these texts are. */
    fun picture(): String = buildString {
        for (n in nodes().sortedBy { it.id }) {
            appendLine("${n.id} ${n.type} '${n.name}' in ${n.parent} ${n.color} prompt=${n.prompt} binned=${n.isBinned} texts=${n.text.sorted.map { it.value.text }}")
            if (n.type == NodeType.Note) for (p in t.pagesOf(n.id).filter { it.exists }.sortedWith(PageState.PAGE_ORDER)) appendLine(page(p))
        }
    }

    fun page(p: PageState) = buildString {
        append("  ${p.id} ${p.type} order=${p.order} ${p.rect} ${p.slide} binned=${p.isBinned}")
        for (o in objects(p.id)) append("\n    ${o.id} z=${o.z} ${look(o)}")
    }

    fun look(o: ObjectState) = "${o.content!!.ink?.color} ${o.shape} ${o.box?.let { "${it.x0},${it.y0},${it.width}" }} ${o.transform} ${o.visibleLines().map { it.hashCode() }} ${o.text.sorted.map { it.value }}"

    /** Exactly what is visible in one note, for undo. */
    fun notePicture(note: Id) = pages(note).joinToString("\n") { page(it) }
}
