package app.notetaking.domain.edit

import app.notetaking.domain.Ranges
import app.notetaking.domain.geometry.*
import app.notetaking.domain.ink.InkCut
import app.notetaking.domain.model.*

/** An object in a selection. [pieces]: only these parts of an erased line, or null for the whole object. */
class Picked(val o: ObjectState, val pieces: Ranges?)

object Selecting {
    /** The parts of all lines that are still there. */
    private fun kept(o: ObjectState): List<Pair<Long, Long>> {
        var start = 0L
        return o.lines.flatMap { l -> val end = start + (l.size - 1) * InkCut.ONE; val all = Ranges(longArrayOf(start, end)); start += l.size * InkCut.ONE; all.minus(o.erased).pairs() }
    }

    /** Everything that lies mostly inside the drawn line (OBJ-2). */
    fun inside(objects: Iterable<ObjectState>, xs: DoubleArray, ys: DoubleArray, n: Int): List<Picked> {
        if (n < 3) return emptyList()
        fun has(x: Double, y: Double) = insidePolygon(x, y, xs, ys, n)
        return objects.mapNotNull { o ->
            val m = o.transform
            val box = o.box
            if (box != null) {
                var hit = 0; for (i in 0..4) for (k in 0..4) { val x = box.x0 + box.width * i / 4.0; val y = box.y0 + box.height * k / 4.0; if (has(m.x(x, y), m.y(x, y))) hit++ }
                return@mapNotNull if (hit >= 10) Picked(o, null) else null
            }
            val parts = kept(o)
            fun share(a: Long, b: Long): Double {
                var hit = 0; var all = 0; var start = 0L
                for (l in o.lines) { for (i in 0 until l.size) { val at = start + i * InkCut.ONE; if (at in a..b) { all++; val x = l.x[i].toDouble(); val y = l.y[i].toDouble(); if (has(m.x(x, y), m.y(x, y))) hit++ } }; start += l.size * InkCut.ONE }
                return if (all == 0) 0.0 else hit.toDouble() / all
            }
            if (o.content?.shape != null || parts.size <= 1) { if (share(Long.MIN_VALUE, Long.MAX_VALUE) >= .5) Picked(o, null) else null }
            else {
                val inside = parts.filter { (a, b) -> share(a, b) >= .5 }
                when (inside.size) { 0 -> null; parts.size -> Picked(o, null); else -> Picked(o, Ranges(inside.flatMap { listOf(it.first, it.second) }.toLongArray())) }
            }
        }
    }

    /** The topmost object at a point, for a short press with the lasso. */
    fun at(objects: List<ObjectState>, x: Double, y: Double, near: Double): Picked? = objects.lastOrNull { o ->
        val b = o.box
        if (b != null) { val m = o.transform.inverse(); b.contains(m.x(x, y), m.y(x, y)) }
        else !o.toErase(near, InkCut.eraser(x, y, x, y, near)).isEmpty
    }?.let { Picked(it, null) }

    /**
     * Pieces that were selected alone become objects of their own, so that they can move without the rest.
     * Returns the drafts and what is selected afterwards.
     */
    fun detach(picked: List<Picked>, page: PageState, newId: () -> Id, nextZ: () -> Long): Pair<List<Draft>, List<Id>> {
        val drafts = ArrayList<Draft>(); val ids = ArrayList<Id>()
        for (p in picked) {
            val pieces = p.pieces
            if (pieces == null) { ids += p.o.id; continue }
            val id = newId(); val total = Ranges(longArrayOf(0, p.o.lines.sumOf { it.size.toLong() } * InkCut.ONE))
            drafts += Draft(page.note, page.id, id, Change.ObjectAdd(p.o.z, p.o.currentContent(), p.o.transform, total.minus(pieces), page.rectOp))
            drafts += objectDraft(p.o, Change.ObjectErase(pieces))
            ids += id
        }
        return drafts to ids
    }

    /** The selection in its own small world, for the clipboard and for saved shapes. */
    fun contents(picked: List<Picked>): List<ObjectState> = picked.map { p -> if (p.pieces == null) p.o else p.o.copy(erases = mapOf(OpId("copy", 0) to Ranges(longArrayOf(0, p.o.lines.sumOf { it.size.toLong() } * InkCut.ONE)).minus(p.pieces)), restored = emptySet()) }
}

/** Going back to an earlier state of a note (SAVE-4). Nothing is deleted for good, and it can be undone. */
object Restoring {
    class PageThen(val page: PageState, val objects: List<ObjectState>)

    /** [keepNew]: what was not there then stays. */
    fun drafts(now: List<PageThen>, then: List<PageThen>, atMs: Long, seen: Seen, keepNew: Boolean = false): List<Draft> = buildList {
        val before = then.associateBy { it.page.id }; val current = now.associateBy { it.page.id }
        if (!keepNew) for (p in now) if (p.page.isShown && before[p.page.id]?.page?.isShown != true) add(pageDraft(p.page, Change.Bin(true, atMs)))
        for (t in then) {
            if (!t.page.isShown) continue
            val c = current[t.page.id] ?: continue
            val p = c.page
            if (p.isBinned) add(pageDraft(p, Change.Bin(false, atMs)))
            if (p.type != t.page.type) add(pageDraft(p, Change.PageKind(t.page.type)))
            if (p.rect != t.page.rect) add(pageDraft(p, Change.PageRect(t.page.rect, seen)))
            if (p.order != t.page.order) add(pageDraft(p, Change.PageOrder(t.page.order)))
            val old = t.objects.associateBy { it.id }
            for (o in c.objects) {
                val was = old[o.id]
                if (was == null || !was.isShown) { if (o.isShown && !keepNew) add(Edits.delete(o)); continue }
                // Take back what was deleted and erased since then.
                val back = o.activeDeletes.filter { it !in was.deletes || it in was.restored } + o.erases.keys.filter { it !in o.restored && (it !in was.erases || it in was.restored) }
                if (back.isNotEmpty()) add(objectDraft(o, Change.ObjectRestore(back)))
                val erased = o.erases.filterKeys { it !in o.restored && it !in back }.values.fold(Ranges.EMPTY, Ranges::union)
                if (!erased.containsAll(was.erased)) add(objectDraft(o, Change.ObjectErase(was.erased.minus(erased))))
                if (o.transform != was.transform) add(objectDraft(o, Change.ObjectMove(was.transform, p.rectOp)))
                if (o.shape != was.shape || o.box != was.box) add(objectDraft(o, Change.ObjectShape(was.shape, was.box, p.rectOp)))
                val text = was.text.sorted.firstOrNull()?.value
                if (text != null && o.text.sorted.map { it.value } != listOf(text)) add(objectDraft(o, Change.TextSet(text, o.text.versions.keys.toList())))
            }
        }
    }
}
