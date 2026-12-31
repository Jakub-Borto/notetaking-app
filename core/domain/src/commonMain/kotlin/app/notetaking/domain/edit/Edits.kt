package app.notetaking.domain.edit

import app.notetaking.domain.Ranges
import app.notetaking.domain.geometry.*
import app.notetaking.domain.ink.InkCut
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.ink.Keep
import app.notetaking.domain.model.*

/** Lines of ink and shapes as they are drawn: without erased parts, before the transform. */
fun ObjectState.visibleLines(): List<InkPoints> {
    if (erased.isEmpty) return lines
    var start = 0L
    return lines.flatMap { l -> val own = shifted(erased, start, l.size); start += l.size * InkCut.ONE; InkCut.pieces(l, own) }
}

/** The part of [r] that belongs to the line that begins at [start], counted from its own beginning. */
private fun shifted(r: Ranges, start: Long, size: Int): Ranges {
    val end = start + (size - 1) * InkCut.ONE
    return Ranges(r.pairs().filter { it.second >= start && it.first <= end }.flatMap { listOf(maxOf(it.first, start) - start, minOf(it.second, end) - start) }.toLongArray())
}

/** What has to be erased so that only places that pass [keep] stay. Empty when nothing changes. */
fun ObjectState.toErase(step: Double, keep: Keep): Ranges {
    var start = 0L; var out = Ranges.EMPTY
    for (l in lines) {
        val r = InkCut.removed(l, transform, step, keep)
        if (!r.isEmpty) out = out.union(Ranges(LongArray(r.ends.size) { r.ends[it] + start }))
        start += l.size * InkCut.ONE
    }
    return if (erased.containsAll(out)) Ranges.EMPTY else out
}

fun ObjectState.isGoneWith(more: Ranges): Boolean {
    val all = erased.union(more); var start = 0L
    return lines.all { l -> val own = shifted(all, start, l.size); start += l.size * InkCut.ONE; InkCut.isAllGone(l, own) }
}

/** Turns what the user does into operations. Pure functions: they look at the state and change nothing. */
object Edits {
    const val MIN_PAGE = 2000
    const val MAX_WIDTH = 100_000
    const val MAX_HEIGHT = 5_000_000
    val SLIDE_SPACE = IntRect(-3100, -600, 3100, 10000)
    const val SLIDE_WIDTH = 14300

    /** 50 meters in every direction from the middle: nobody gets there, and numbers of this size are still exact on the screen. */
    val BOARD = IntRect(-5_000_000, -5_000_000, 5_000_000, 5_000_000)

    /** The part of a whiteboard that has something on it, for pictures and PDFs. [wide]: at least that many times as wide as high, and the other way round. */
    fun used(objects: Iterable<ObjectState>, wide: Double? = null): IntRect {
        val all = objects.filter { it.isShown }.map { it.bounds }.unionAll()?.grow(1000) ?: IntRect(-A4_WIDTH / 2, -A4_WIDTH * 9 / 32, A4_WIDTH / 2, A4_WIDTH * 9 / 32)
        if (wide == null) return all
        val w = maxOf(all.width, (all.height * wide).toInt()); val h = maxOf(all.height, (w / wide).toInt())
        return IntRect(all.centerX - w / 2, all.centerY - h / 2, all.centerX - w / 2 + w, all.centerY - h / 2 + h)
    }

    /** What a picture of a whole page shows. */
    fun pictured(page: PageState, objects: Iterable<ObjectState>): IntRect = if (page.isBoard) used(objects, 16.0 / 9) else page.rect

    /** The size of a new page (PAGE-2). */
    fun firstRect(type: PageType, slide: SlideRef? = null): IntRect = when (type) {
        PageType.A4, PageType.Custom -> IntRect(0, 0, A4_WIDTH, A4_HEIGHT)
        PageType.Endless -> IntRect(0, 0, A4_WIDTH, A4_HEIGHT)
        PageType.Slide -> slide!!.rect.let { IntRect(it.x0 + SLIDE_SPACE.x0, it.y0 + SLIDE_SPACE.y0, it.x1 + SLIDE_SPACE.x1, it.y1 + SLIDE_SPACE.y1) }
    }

    /**
     * The rectangle while an edge or corner is dragged by [dx], [dy]. [sides]: any of n, s, e, w.
     * It never cuts into the slide (PAGE-4) and never turns inside out.
     */
    fun dragged(page: PageState, sides: String, dx: Int, dy: Int): IntRect {
        val r = page.rect; val s = page.slide?.rect
        var (x0, y0, x1, y1) = r
        if ('w' in sides) x0 = (x0.toLong() + dx).coerceIn(r.x1.toLong() - MAX_WIDTH, (s?.x0 ?: (r.x1 - MIN_PAGE)).toLong()).toInt()
        if ('e' in sides) x1 = (x1.toLong() + dx).coerceIn((s?.x1 ?: (r.x0 + MIN_PAGE)).toLong(), r.x0.toLong() + MAX_WIDTH).toInt()
        if ('n' in sides) y0 = (y0.toLong() + dy).coerceIn(r.y1.toLong() - MAX_HEIGHT, (s?.y0 ?: (r.y1 - MIN_PAGE)).toLong()).toInt()
        if ('s' in sides) y1 = (y1.toLong() + dy).coerceIn((s?.y1 ?: (r.y0 + MIN_PAGE)).toLong(), r.y0.toLong() + MAX_HEIGHT).toInt()
        return IntRect(x0, y0, x1, y1)
    }

    /**
     * Gives a page a new size and deletes what falls outside (PAGE-5): ink and shapes are cut at the edge,
     * images and text boxes stay as long as any part is visible.
     */
    fun resize(page: PageState, objects: Iterable<ObjectState>, to: IntRect, seen: Seen, type: PageType = page.type): List<Draft> {
        val rect = page.slide?.let { to.union(it.rect) } ?: to
        val out = ArrayList<Draft>()
        if (type != page.type) out += pageDraft(page, Change.PageKind(type))
        if (rect != page.rect || type != page.type) out += pageDraft(page, Change.PageRect(rect, seen))
        if (rect.contains(page.rect)) return out
        val inside = InkCut.insideOf(rect)
        for (o in objects) {
            if (!o.isShown || rect.contains(o.bounds)) continue
            if (o.box != null) { if (!o.bounds.overlaps(rect)) out += delete(o) } else out += erase(o, o.toErase(100.0, inside))
        }
        return out
    }

    /** Erases part of an object, or deletes it when nothing would be left. */
    fun erase(o: ObjectState, ranges: Ranges): List<Draft> = when {
        ranges.isEmpty -> emptyList()
        o.isGoneWith(ranges) -> listOf(delete(o))
        else -> listOf(objectDraft(o, Change.ObjectErase(ranges)))
    }

    fun delete(o: ObjectState) = objectDraft(o, Change.ObjectDelete(o.text.versions.keys.toList()))

    /** A page whose size was grown by the other device's writing keeps that size as soon as anyone works on it again. */
    fun settle(page: PageState, seen: Seen): List<Draft> =
        if (page.rectSet != null && page.rectSet.value.rect != page.rect) listOf(pageDraft(page, Change.PageRect(page.rect, seen))) else emptyList()

    /** Endless pages grow when something is written near the bottom (PAGE-2). */
    fun grown(page: PageState, below: Int): IntRect? {
        if (page.type != PageType.Endless || below < page.rect.y1 - 7500) return null
        var y = page.rect.y1
        while (below >= y - 7500) y += A4_HEIGHT / 2
        return page.rect.copy(y1 = y)
    }

    /** Longer when the user asks for it, by as much as writing near the end does (PAGE-14). */
    fun longer(page: PageState): IntRect? = page.rect.let { r -> if (page.type != PageType.Endless || r.height >= MAX_HEIGHT) null else r.copy(y1 = r.y1 + A4_HEIGHT / 2) }

    fun changeType(page: PageState, objects: Iterable<ObjectState>, to: PageType, seen: Seen): List<Draft> {
        val r = page.rect
        val rect = when (to) {
            PageType.A4 -> IntRect(r.x0, r.y0, r.x0 + A4_WIDTH, r.y0 + A4_HEIGHT)
            PageType.Endless -> IntRect(r.x0, r.y0, r.x0 + A4_WIDTH, maxOf(r.y1, r.y0 + A4_HEIGHT))
            else -> r
        }
        return resize(page, objects, rect, seen, to)
    }

    /** Moves, scales or rotates a selection. */
    fun transform(selection: Collection<ObjectState>, by: Affine, page: PageState): List<Draft> =
        selection.map { objectDraft(it, Change.ObjectMove(it.transform.then(by), page.rectOp)) }

    /** The same objects again, with new IDs, for another place, page or note. */
    fun copies(objects: List<ObjectState>, page: PageState, by: Affine, newId: () -> Id, z: Long): List<Draft> =
        objects.sortedWith(ObjectState.DRAW_ORDER).mapIndexed { i, o -> Draft(page.note, page.id, newId(), Change.ObjectAdd(z + i, o.currentContent(), o.transform.then(by), o.erased, page.rectOp)) }

    /**
     * Where a duplicate goes: one square of the grid to the right and down, or to another side where the page ends.
     * [taken]: something the same lies there already, for example the original, and the duplicate would be invisible.
     */
    fun beside(box: IntRect, page: IntRect, bottomless: Boolean, taken: (Int, Int) -> Boolean): Pair<Int, Int> {
        for (k in 1..40) for ((sx, sy) in listOf(1 to 1, -1 to 1, 1 to -1, -1 to -1)) {
            val dx = sx * k * SQUARE; val dy = sy * k * SQUARE
            if (box.x0 + dx >= page.x0 && box.x1 + dx <= page.x1 && box.y0 + dy >= page.y0 && (bottomless || box.y1 + dy <= page.y1) && !taken(dx, dy)) return dx to dy
        }
        // As large as the page, or partly outside already.
        return SQUARE to SQUARE
    }
    private const val SQUARE = 500

    /** Everything needed to rebuild something that the other device has purged. It comes back into the bin (BIN-5). */
    fun revive(node: NodeState?, pages: List<Pair<PageState, List<ObjectState>>>, atMs: Long): List<Draft> = buildList {
        if (node != null) {
            val made = node.made!!.value
            add(nodeDraft(node.id, made.copy(parent = node.parent, name = node.name, color = node.color, prompt = node.prompt, text = null)))
            node.text.sorted.firstOrNull()?.let { add(nodeDraft(node.id, Change.TextSet(it.value, node.text.versions.keys.toList()))) }
            node.order?.let { add(nodeDraft(node.id, Change.NodeOrder(node.parent, it))) }
            addAll(node.studyDrafts())
            add(nodeDraft(node.id, Change.Bin(true, atMs)))
        }
        for ((p, objects) in pages) {
            add(pageDraft(p, p.made!!.value.copy(order = p.order, type = p.type, rect = p.rect)))
            if (node == null || p.isBinned) add(pageDraft(p, Change.Bin(true, atMs)))
            for (o in objects) if (o.isShown) add(objectDraft(o, Change.ObjectAdd(o.z, o.currentContent(), o.transform, o.erased, null, o.text.versions.keys.toList())))
        }
    }
}

/** The content as it is now, including later changes to shape and text. */
fun ObjectState.currentContent(): Content {
    val c = content!!
    val newest = text.sorted.firstOrNull()?.value
    return when {
        c.shape != null -> c.copy(shape = shape)
        c.text != null -> { val b = shapeSet?.value?.box; c.copy(text = TextBox(b?.x0 ?: c.text.x, b?.y0 ?: c.text.y, b?.width ?: c.text.width, newest ?: c.text.text, b?.height ?: c.text.height)) }
        c.image != null -> c.copy(image = c.image.copy(rect = box!!))
        else -> c
    }
}
