package app.notetaking.ui.canvas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import app.notetaking.application.newId
import app.notetaking.domain.edit.*
import app.notetaking.domain.geometry.*
import app.notetaking.domain.model.*
import app.notetaking.domain.shape.ShapeLibrary
import kotlinx.coroutines.withContext
import kotlin.math.*

/** What is selected on one page. */
class Selection(val page: Id, val picked: List<Picked>, val box: IntRect) { val single get() = picked.singleOrNull()?.o }

/** Things that were lifted off the page and follow the pen, drawn as one picture. */
class Lift(val page: Id, val image: ImageBitmap, val area: IntRect)

/** The lasso: selecting, moving, resizing, turning and reshaping (OBJ-1 to OBJ-4). Belongs to the main thread. */
class SelectionTool(private val c: NoteController) {
    var selection by mutableStateOf<Selection?>(null); private set
    /** The line that is being drawn around things, as x, y pairs in page units. */
    var path by mutableStateOf<List<Double>>(emptyList()); private set
    var pathPage: Id? = null; private set
    /** How the lifted things are moved at the moment. */
    var live by mutableStateOf(Affine.IDENTITY); private set
    var lift by mutableStateOf<Lift?>(null); private set
    /** A shape while one of its corners is dragged. */
    var reshaped by mutableStateOf<ObjectState?>(null); private set
    var guides by mutableStateOf<List<Guide>>(emptyList())
    /** The page of the [guides] while something is moved without being selected, such as an open text box. */
    var guidePage: Id? = null

    private enum class Mode { None, Lasso, Move, Scale, Turn, Corner }
    private var mode = Mode.None; private var sides = ""; private var corner = 0
    private var startX = 0.0; private var startY = 0.0; private var moved = false
    private var lifting = 0

    fun clear() { selection = null; path = emptyList(); mode = Mode.None; guides = emptyList(); dropLift() }

    fun select(page: Id, picked: List<Picked>) {
        val box = picked.map { boundsOf(it) }.unionAll()
        selection = if (box == null) null else Selection(page, picked, box)
    }
    fun selectIds(page: Id, ids: Collection<Id>) { val o = c.note.objects(page) ?: return; select(page, ids.mapNotNull { o[it] }.filter { it.isShown }.map { Picked(it, null) }) }
    fun selectAll(page: Id) { c.note.objects(page)?.let { o -> select(page, o.shown.map { Picked(it, null) }) } }

    private fun boundsOf(p: Picked): IntRect = if (p.pieces == null && p.o.erased.isEmpty) p.o.bounds else Selecting.contents(listOf(p))[0].let { o -> o.visibleLines().map { it.bounds }.unionAll()?.let(o.transform::bounds) ?: o.bounds }

    /** After undo, sync or anything else that changed the page. */
    fun refresh() { val s = selection ?: return; if (mode == Mode.None) { val o = c.note.objects(s.page) ?: return clear(); val still = s.picked.mapNotNull { p -> o[p.o.id]?.takeIf { it.isShown }?.let { Picked(it, p.pieces) } }; if (still.isEmpty()) clear() else select(s.page, still) } }

    // ---- places to grab, in page units

    /** Name and place of every handle of the selection. */
    fun handles(): List<Triple<String, Double, Double>> {
        val s = selection ?: return emptyList(); val b = s.box; val gap = 14 * c.density / c.view.scale
        val x0 = b.x0 - gap; val y0 = b.y0 - gap; val x1 = b.x1 + gap; val y1 = b.y1 + gap; val mx = (x0 + x1) / 2; val my = (y0 + y1) / 2
        return listOf(Triple("nw", x0, y0), Triple("ne", x1, y0), Triple("se", x1, y1), Triple("sw", x0, y1), Triple("e", x1, my), Triple("w", x0, my), Triple("n", mx, y0), Triple("s", mx, y1), Triple("turn", mx, y0 - 34 * c.density / c.view.scale))
    }
    fun corners(): List<Pair<Double, Double>> { val o = selection?.single ?: return emptyList(); val s = o.shape ?: return emptyList(); val m = o.transform; return s.corners.chunked(2).map { (x, y) -> m.x(x.toDouble(), y.toDouble()) to m.y(x.toDouble(), y.toDouble()) } }

    // ---- the pen

    fun down(page: Id, x: Double, y: Double) {
        startX = x; startY = y; moved = false; live = Affine.IDENTITY
        val s = selection; val reach = 20 * c.density / c.view.scale
        if (s != null && s.page == page) {
            val near = corners().withIndex().minByOrNull { (_, p) -> hypot(p.first - x, p.second - y) }
            if (near != null && hypot(near.value.first - x, near.value.second - y) < reach * .8) { mode = Mode.Corner; corner = near.index; return }
            val h = handles().minBy { (_, hx, hy) -> hypot(hx - x, hy - y) }
            // On small and flat selections the handles are very close. Pressing the things themselves always moves them.
            val away = hypot(max(0.0, max(s.box.x0 - x, x - s.box.x1)), max(0.0, max(s.box.y0 - y, y - s.box.y1))); val toHandle = hypot(h.second - x, h.third - y)
            if (toHandle < reach && toHandle < away) { mode = if (h.first == "turn") Mode.Turn else Mode.Scale; sides = h.first; liftUp(s); return }
            if (away < reach / 2) { mode = Mode.Move; liftUp(s); return }
        }
        clear(); mode = Mode.Lasso; pathPage = page; path = listOf(x, y)
    }

    fun move(x: Double, y: Double) {
        val s = selection; val dx = x - startX; val dy = y - startY
        if (hypot(dx, dy) > 4 * c.density / c.view.scale) moved = true
        val near = 8 * c.density / c.view.scale
        when (mode) {
            Mode.None -> {}
            Mode.Lasso -> if (hypot(x - path[path.size - 2], y - path.last()) > 2 / c.view.scale) path = path + listOf(x, y)
            Mode.Move -> { val b = s!!.picked.map { it.o.snapBox }.unionAll()!!.takeIf { s.picked.all { it.pieces == null } } ?: s.box; val snap = if (c.snapping) Snap.box(b.x0 + dx, b.y0 + dy, b.x1 + dx, b.y1 + dy, targets(s), near) else null; guides = snap?.guides.orEmpty(); live = Affine.move(dx + (snap?.dx ?: 0.0), dy + (snap?.dy ?: 0.0)) }
            Mode.Scale -> live = scaling(s!!, dx, dy, near)
            Mode.Turn -> { val b = s!!.box; val cx = b.centerX.toDouble(); val cy = b.centerY.toDouble(); val a = atan2(y - cy, x - cx) - atan2(startY - cy, startX - cx); live = Affine.rotate(if (c.snapping) Snap.angle(a) else a, cx, cy) }
            Mode.Corner -> reshape(s!!, x, y, near)
        }
    }

    private fun scaling(s: Selection, dx: Double, dy: Double, near: Double): Affine {
        val b = s.box; var x0 = b.x0.toDouble(); var y0 = b.y0.toDouble(); var x1 = b.x1.toDouble(); var y1 = b.y1.toDouble()
        if ('w' in sides) x0 += dx; if ('e' in sides) x1 += dx; if ('n' in sides) y0 += dy; if ('s' in sides) y1 += dy
        if (c.snapping) {
            val xs = if ('w' in sides) doubleArrayOf(x0) else if ('e' in sides) doubleArrayOf(x1) else doubleArrayOf(); val ys = if ('n' in sides) doubleArrayOf(y0) else if ('s' in sides) doubleArrayOf(y1) else doubleArrayOf()
            val n = Snap.box(x0, y0, x1, y1, targets(s), near, xs, ys); guides = n.guides
            if ('w' in sides) x0 += n.dx; if ('e' in sides) x1 += n.dx; if ('n' in sides) y0 += n.dy; if ('s' in sides) y1 += n.dy
        }
        val w = max(1, b.width).toDouble(); val h = max(1, b.height).toDouble()
        var sx = ((x1 - x0) / w).coerceAtLeast(.03); var sy = ((y1 - y0) / h).coerceAtLeast(.03)
        // Corners keep the proportions, the middle of an edge stretches.
        if (sides.length == 2) { val k = if (abs(sx - 1) > abs(sy - 1)) sx else sy; sx = k; sy = k } else if ('n' in sides || 's' in sides) sx = 1.0 else sy = 1.0
        return Affine.scale(sx, sy, if ('w' in sides) b.x1.toDouble() else b.x0.toDouble(), if ('n' in sides) b.y1.toDouble() else b.y0.toDouble())
    }

    private fun reshape(s: Selection, x: Double, y: Double, near: Double) {
        val o = s.single!!; val shape = o.shape!!; var px = x; var py = y
        if (c.snapping) {
            val n = if (shape.kind in ShapeLibrary.STRAIGHT) { val other = corners()[1 - corner]; Snap.end(other.first, other.second, px, py, targets(s), near) } else Snap.point(px, py, targets(s), near)
            guides = n.guides; px += n.dx; py += n.dy
        }
        val back = o.transform.inverse(); val list = shape.corners.toMutableList(); list[2 * corner] = back.x(px, py).roundToInt(); list[2 * corner + 1] = back.y(px, py).roundToInt()
        if (reshaped == null) c.hide(s.page, setOf(o.id))
        reshaped = o.copy(shapeSet = Latest(Change.ObjectShape(shape.copy(corners = list)), o.added!!))
    }

    /** What things can snap to: images, text boxes, shapes, the slide and the page (OBJ-7). */
    fun targets(s: Selection?): Targets = known ?: targets(s?.page ?: return Targets(emptyList()), s.picked.mapTo(HashSet()) { it.o.id })
    fun targets(page: Id, except: Set<Id> = emptySet()): Targets {
        known?.let { return it }
        val i = c.layout.pages.indexOfFirst { it.page.id == page }; val p = c.layout.pages.getOrNull(i) ?: return Targets(emptyList())
        // The whole page, also what is not on the screen. The pages next to it are shifted to where they are seen from here.
        fun things(q: PlacedPage) = c.note.objects(q.page.id)?.all.orEmpty().filter { it.isShown && (it.box != null || it.content?.shape != null) && it.id !in except }.map { it.snapBox } + listOfNotNull(q.page.slide?.rect)
        val beside = listOfNotNull(c.layout.pages.getOrNull(i - 1), c.layout.pages.getOrNull(i + 1)).flatMap { q -> things(q).map { r -> IntRect(r.x0 + q.x - p.x, r.y0 + q.y - p.y, r.x1 + q.x - p.x, r.y1 + q.y - p.y) } }
        // What can be seen wins. On a long page, a hundred things have nearly the same edge somewhere far above.
        val x0 = c.docX(0f) - p.x; val y0 = c.docY(0f) - p.y; val x1 = c.docX(c.width.toFloat()) - p.x; val y1 = c.docY(c.height.toFloat()) - p.y
        fun seen(r: IntRect) = r.x0 <= x1 && r.x1 >= x0 && r.y0 <= y1 && r.y1 >= y0
        val (here, away) = things(p).partition(::seen); val (near, far) = beside.partition(::seen)
        return Targets(if (p.page.isBoard) here else here + p.page.rect, near, Targets(away, far)).also { known = it }
    }
    /** Collected once each time the pen touches the page, because a page can have thousands of things. */
    private var known: Targets? = null
    fun forgetTargets() { known = null }

    fun up() {
        val s = selection; val m = mode; mode = Mode.None; guides = emptyList()
        when (m) {
            Mode.Lasso -> {
                val page = pathPage!!; val objects = c.note.objects(page); val pts = path; path = emptyList()
                if (objects == null) return
                if (!moved || pts.size < 8) { Selecting.at(objects.near(IntRect((startX - 300).toInt(), (startY - 300).toInt(), (startX + 300).toInt(), (startY + 300).toInt())), startX, startY, 12 * c.density / c.view.scale)?.let { select(page, listOf(it)) } }
                else {
                    val xs = DoubleArray(pts.size / 2) { pts[2 * it] }; val ys = DoubleArray(pts.size / 2) { pts[2 * it + 1] }
                    select(page, Selecting.inside(objects.near(IntRect(floor(xs.min()).toInt(), floor(ys.min()).toInt(), ceil(xs.max()).toInt(), ceil(ys.max()).toInt())), xs, ys, xs.size))
                }
            }
            Mode.Move, Mode.Scale, Mode.Turn -> if (moved && s != null) drop(s) else dropLift()
            Mode.Corner -> { val o = reshaped; if (o != null) { val p = c.page(s!!.page)!!; c.show(s.page); c.note.edit(Edits.settle(p, c.note.seen) + objectDraft(o, Change.ObjectShape(o.shape, pageRect = p.rectOp))); selectIds(s.page, listOf(o.id)); c.tiles.whenReady { reshaped = null } } }
            Mode.None -> {}
        }
    }

    fun cancel() { mode = Mode.None; path = emptyList(); guides = emptyList(); reshaped = null; dropLift() }

    // ---- lifting things off the page

    private fun liftUp(s: Selection) {
        val number = ++lifting; val area = s.box.grow(60); val p = c.page(s.page) ?: return
        val width = (area.width * c.view.scale).roundToInt().coerceIn(1, 3000); val objects = Selecting.contents(s.picked).sortedWith(ObjectState.DRAW_ORDER)
        c.launch("The selection could not be moved.", "lifting a selection") {
            val image = withContext(c.workers) { ObjectPainter(c.pictures, c.texts).picture(p, objects, area, width, background = false).forScreen() }
            if (number != lifting || mode == Mode.None && lift == null) return@launch
            lift = Lift(s.page, image, area)
            c.hide(s.page, s.picked.filter { it.pieces == null }.mapTo(HashSet()) { it.o.id })
        }
    }

    private fun drop(s: Selection) {
        val p = c.page(s.page) ?: return; val by = live
        val (first, ids) = Selecting.detach(s.picked, p, ::newId, c::nextZ)
        val one = s.single
        val drafts = Edits.settle(p, c.note.seen) + first + if (one?.content?.text != null && s.picked[0].pieces == null && sides.length == 1 && (sides == "e" || sides == "w") && by.b == 0.0 && by.d == 1.0 && by.a != 1.0) {
            // The side of a text box changes its width, so the lines break differently.
            val b = one.box!!; val k = one.transform.a; val w = max(1200, (b.width * by.a).roundToInt()); val x0 = if (sides == "w") b.x1 - w else b.x0
            listOf(objectDraft(one, Change.ObjectShape(box = IntRect(x0, b.y0, x0 + w, b.y0 + (c.texts()?.height(one.text.sorted[0].value, w) ?: b.height)), pageRect = p.rectOp))).also { check(k != 0.0) }
        } else s.picked.zip(ids) { x, id -> Draft(p.note, p.id, id, Change.ObjectMove(x.o.transform.then(by), p.rectOp)) }
        c.show(s.page)
        c.note.edit(drafts)
        selectIds(s.page, ids); live = Affine.IDENTITY
        // The picture stays until the tiles show the things at their new place, so nothing blinks.
        lift?.let { l -> dropped = l to by }
        lift = null
        c.tiles.whenReady { dropped = null }
    }
    /** Drawn at its final place until the page itself shows it. */
    var dropped by mutableStateOf<Pair<Lift, Affine>?>(null); private set

    private fun dropLift() { lifting++; if (lift != null) { lift = null; selection?.let { c.show(it.page) } ?: c.showAll() }; live = Affine.IDENTITY }

    // ---- commands

    fun delete() { val s = selection ?: return; val p = c.page(s.page) ?: return; clear(); c.note.edit(Edits.settle(p, c.note.seen) + s.picked.flatMap { x -> if (x.pieces == null) listOf(Edits.delete(x.o)) else Edits.erase(x.o, x.pieces!!) }) }
}
