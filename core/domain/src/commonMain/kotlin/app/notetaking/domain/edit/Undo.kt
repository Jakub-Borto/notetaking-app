package app.notetaking.domain.edit

import app.notetaking.domain.merge.Tables
import app.notetaking.domain.model.*

/**
 * One user action that can be taken back and repeated. It remembers operations and the values before them,
 * never copies of whole pages, so undo costs the same on a page with 5,000 strokes.
 */
class UndoStep(private val parts: List<Part>) {
    /** The pages that must be in memory before this step can run. */
    val pages: Set<Id> get() = parts.mapTo(LinkedHashSet()) { it.page }

    /** [last]: the operation that this step made most recently for this part. */
    class Part(val note: Id, val page: Id, val target: Id, val before: Change?, val after: Change, var last: OpId)

    /** The changes that take this step back, or repeat it when [redo]. Work of the other device in the meantime stays untouched. */
    fun drafts(t: Tables, redo: Boolean, atMs: Long): List<Pair<Part, Draft>> = (if (redo) parts else parts.reversed()).mapNotNull { p ->
        change(p, t, redo, atMs)?.let { p to Draft(p.note, p.page, p.target, it) }
    }

    private fun change(p: Part, t: Tables, redo: Boolean, atMs: Long): Change? = when (val a = p.after) {
        is Change.ObjectAdd -> if (redo) Change.ObjectRestore(listOf(p.last)) else Change.ObjectDelete(versions(p, t))
        // The text can have a new version number by now, also when it looks the same.
        is Change.ObjectDelete -> if (redo) Change.ObjectDelete(versions(p, t)) else Change.ObjectRestore(listOf(p.last))
        is Change.ObjectErase -> if (redo) a else Change.ObjectRestore(listOf(p.last))
        is Change.ObjectRestore -> if (redo) a else p.before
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
        fun record(drafts: List<Draft>, ops: List<Op>, t: Tables, seen: Seen): UndoStep = UndoStep(drafts.zip(ops) { d, op ->
            val before: Change? = when (val c = d.change) {
                is Change.ObjectMove -> t.obj(d.target)?.let { Change.ObjectMove(it.transform, it.placed?.value?.let(::opId)) }
                is Change.ObjectShape -> t.obj(d.target)?.let { Change.ObjectShape(it.shape, it.box, c.pageRect) }
                is Change.PageRect -> t.page(d.target)?.let { Change.PageRect(it.rect, seen) }
                is Change.PageKind -> t.page(d.target)?.let { Change.PageKind(it.type) }
                is Change.PageOrder -> t.page(d.target)?.let { Change.PageOrder(it.order) }
                is Change.TextSet -> t.obj(d.target)?.text?.sorted?.firstOrNull()?.let { Change.TextSet(it.value) }
                else -> null
            }
            Part(d.note, d.page, d.target, before, d.change, op.id)
        })
        private fun opId(s: String): OpId? = if (s.isEmpty()) null else OpId(s.substringBeforeLast(':'), s.substringAfterLast(':').toLong())
    }
}
