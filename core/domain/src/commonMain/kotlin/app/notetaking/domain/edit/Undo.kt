package app.notetaking.domain.edit

import app.notetaking.domain.merge.Tables
import app.notetaking.domain.model.*

/**
 * One user action that can be taken back and repeated. It remembers operations and the values before them,
 * never copies of whole pages, so undo costs the same on a page with 5,000 strokes.
 */
class UndoStep(private val parts: List<Part>) {
    /** This step and [next] as one, for example everything that was typed into a text box in one go. */
    fun join(next: UndoStep): UndoStep {
        val all = parts.toMutableList()
        for (p in next.parts) {
            val same = all.indexOfLast { it.target == p.target && it.after::class == p.after::class && (p.after is Change.TextSet || p.after is Change.ObjectShape) }
            if (same >= 0) all[same] = Part(p.note, p.page, p.target, all[same].before, p.after, p.last) else all += p
        }
        return UndoStep(all)
    }

    /** What is left of this step when [page] is gone for good, or null. */
    fun without(page: Id): UndoStep? = parts.filter { it.page != page }.let { if (it.isEmpty()) null else if (it.size == parts.size) this else UndoStep(it) }

    /** The pages that must be in memory before this step can run. */
    val pages: Set<Id> get() = parts.mapTo(LinkedHashSet()) { it.page }

    /** [last]: the operation that this step made most recently for this part. */
    class Part(val note: Id, val page: Id, val target: Id, val before: Change?, val after: Change, var last: OpId)

    /** The changes that take this step back, or repeat it when [redo]. Work of the other device in the meantime stays untouched. */
    fun run(t: Tables, redo: Boolean, atMs: Long, commit: (List<Draft>) -> List<Op>) {
        val all = drafts(t, redo, atMs)
        // A deletion has to know the newest version of a text. So it comes last, when that version has its number.
        val (deletes, rest) = all.partition { (p, d) -> d.change is Change.ObjectDelete && all.any { it.first !== p && it.first.target == p.target } }
        for (part in listOf(rest, deletes)) if (part.isNotEmpty()) {
            val now = part.map { (p, d) -> p to if (d.change is Change.ObjectDelete) Draft(d.note, d.page, d.target, Change.ObjectDelete(versions(p, t))) else d }
            now.zip(commit(now.map { it.second })) { (p, _), op -> p.last = op.id }
        }
    }

    private fun drafts(t: Tables, redo: Boolean, atMs: Long): List<Pair<Part, Draft>> = (if (redo) parts else parts.reversed()).filter { p ->
        // What was made in this step disappears and comes back as a whole. Changing its text at the same time would bring it back.
        p.after is Change.ObjectAdd || p.after is Change.PageCreate || parts.none { it.target == p.target && (it.after is Change.ObjectAdd || it.after is Change.PageCreate) }
    }.mapNotNull { p ->
        change(p, t, redo, atMs)?.let { p to Draft(p.note, p.page, p.target, it) }
    }

    private fun change(p: Part, t: Tables, redo: Boolean, atMs: Long): Change? = when (val a = p.after) {
        is Change.ObjectAdd -> if (redo) Change.ObjectRestore(listOf(p.last)) else Change.ObjectDelete(versions(p, t))
        // The text can have a new version number by now, also when it looks the same.
        is Change.ObjectDelete -> if (redo) Change.ObjectDelete(versions(p, t)) else Change.ObjectRestore(listOf(p.last))
        is Change.ObjectErase -> if (redo) a else Change.ObjectRestore(listOf(p.last))
        // Going back in the history brings things back. Undoing that deletes and erases them again, with new operations.
        is Change.ObjectRestore -> if (redo) Change.ObjectRestore(listOf(p.last)) else p.before
        is Change.PageCreate -> Change.Bin(!redo, atMs, quiet = true)
        is Change.Bin -> if (redo) a.copy(atMs = atMs) else Change.Bin(!a.binned, atMs)
        is Change.TextSet -> {
            // Only this device's own version is replaced. A version from the other device stays next to it.
            val own = t.obj(p.target)?.text?.versions?.keys?.filter { it.device == p.last.device }.orEmpty()
            val value = if (redo) a.text else (p.before as? Change.TextSet)?.text
            if (value == null || own.isEmpty()) null else Change.TextSet(value, own)
        }
        // Single values: only when the other device has not set a newer one.
        else -> if (current(p, t)?.device == p.last.device) (if (redo) a else p.before) else null
    }

    private fun versions(p: Part, t: Tables) = t.obj(p.target)?.text?.versions?.keys?.toList().orEmpty()

    private fun current(p: Part, t: Tables): OpId? = when (p.after) {
        is Change.ObjectMove -> t.obj(p.target)?.move?.stamp?.op
        is Change.ObjectShape -> t.obj(p.target)?.shapeSet?.stamp?.op ?: t.obj(p.target)?.added?.op
        is Change.PageRect -> t.page(p.target)?.rectSet?.stamp?.op
        is Change.PageKind -> t.page(p.target)?.typeSet?.stamp?.op
        is Change.PageOrder -> t.page(p.target)?.orderSet?.stamp?.op
        else -> null
    }

    companion object {
        /** Call before the drafts are applied: it needs the values that are about to be replaced. */
        fun record(drafts: List<Draft>, ops: List<Op>, t: Tables, seen: Seen): UndoStep = UndoStep(drafts.zip(ops).flatMap { (d, op) ->
            val back = d.change as? Change.ObjectRestore; val o = if (back != null) t.obj(d.target) else null
            if (back != null && o != null) {
                val gone = back.ops.mapNotNull { o.erases[it] }.fold(app.notetaking.domain.Ranges.EMPTY, app.notetaking.domain.Ranges::union)
                return@flatMap listOfNotNull(
                    if (gone.isEmpty) null else Change.ObjectErase(gone), if (back.ops.any { it in o.deletes }) Change.ObjectDelete(o.text.versions.keys.toList()) else null,
                ).map { Part(d.note, d.page, d.target, it, d.change, op.id) }
            }
            val before: Change? = when (val c = d.change) {
                is Change.ObjectMove -> t.obj(d.target)?.let { Change.ObjectMove(it.transform, it.placed?.value?.let(::opId)) }
                is Change.ObjectShape -> t.obj(d.target)?.let { Change.ObjectShape(it.shape, it.box, c.pageRect) }
                is Change.PageRect -> t.page(d.target)?.let { Change.PageRect(it.rect, seen) }
                is Change.PageKind -> t.page(d.target)?.let { Change.PageKind(it.type) }
                is Change.PageOrder -> t.page(d.target)?.let { Change.PageOrder(it.order) }
                is Change.TextSet -> t.obj(d.target)?.text?.sorted?.firstOrNull()?.let { Change.TextSet(it.value) }
                else -> null
            }
            listOf(Part(d.note, d.page, d.target, before, d.change, op.id))
        })
        private fun opId(s: String): OpId? = if (s.isEmpty()) null else OpId(s.substringBeforeLast(':'), s.substringAfterLast(':').toLong())
    }
}
