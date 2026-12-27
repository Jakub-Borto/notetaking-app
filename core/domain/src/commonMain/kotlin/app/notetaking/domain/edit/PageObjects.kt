package app.notetaking.domain.edit

import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.Id
import app.notetaking.domain.model.ObjectState

/**
 * All objects of one page, with a table of squares that says which objects are near a place (PERF-3).
 * Looking something up costs the same on an empty page and on one with 5,000 strokes.
 * Not thread-safe: give other threads the lists that [near] returns.
 */
class PageObjects(objects: Iterable<ObjectState> = emptyList()) {
    private val byId = HashMap<Id, ObjectState>()
    private val cells = HashMap<Long, ArrayList<ObjectState>>()
    /** Things that cover very many squares are kept in one list instead. */
    private val large = ArrayList<ObjectState>()
    var shownCount = 0; private set

    init { for (o in objects) put(o) }

    operator fun get(id: Id) = byId[id]
    val all: Collection<ObjectState> get() = byId.values
    val shown: List<ObjectState> get() = byId.values.filter { it.isShown }.sortedWith(ObjectState.DRAW_ORDER)

    fun put(o: ObjectState): ObjectState? {
        val old = byId.put(o.id, o)
        if (old != null && old.isShown) { lists(old.bounds) { it.remove(old) }; shownCount-- }
        if (o.isShown) { lists(o.bounds) { it.add(o) }; shownCount++ }
        return old
    }

    /** Everything visible that touches [r], in drawing order. */
    fun near(r: IntRect): List<ObjectState> {
        val found = LinkedHashSet<ObjectState>()
        for (o in large) if (o.bounds.touches(r)) found += o
        val x0 = cell(r.x0); val x1 = cell(r.x1); val y0 = cell(r.y0); val y1 = cell(r.y1)
        if ((x1 - x0 + 1L) * (y1 - y0 + 1L) > cells.size) { for (o in byId.values) if (o.isShown && o.bounds.touches(r)) found += o }
        else for (x in x0..x1) for (y in y0..y1) cells[key(x, y)]?.let { for (o in it) if (o.bounds.touches(r)) found += o }
        return found.sortedWith(ObjectState.DRAW_ORDER)
    }

    private inline fun lists(b: IntRect, use: (MutableList<ObjectState>) -> Unit) {
        val x0 = cell(b.x0); val x1 = cell(b.x1); val y0 = cell(b.y0); val y1 = cell(b.y1)
        if ((x1 - x0 + 1L) * (y1 - y0 + 1L) > 400) { use(large); return }
        for (x in x0..x1) for (y in y0..y1) use(cells.getOrPut(key(x, y)) { ArrayList(4) })
    }

    private fun cell(v: Int) = v.floorDiv(CELL)
    private fun key(x: Int, y: Int) = (x.toLong() shl 32) or (y.toLong() and 0xFFFFFFFFL)
    private companion object { const val CELL = 1500 }
}
