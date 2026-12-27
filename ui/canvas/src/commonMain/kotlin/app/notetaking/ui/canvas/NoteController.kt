package app.notetaking.ui.canvas

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.notetaking.application.OpenNote
import app.notetaking.application.PageChange
import app.notetaking.application.errors.ErrorCenter
import app.notetaking.application.newId
import app.notetaking.domain.Ranges
import app.notetaking.domain.edit.*
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.*
import app.notetaking.domain.model.*
import kotlinx.coroutines.*
import kotlin.math.*

/** The stroke under the pen. On the tablet it goes straight to the screen, on the laptop it is part of the next frame. */
interface LiveInk {
    /** Returns the buffer to fill, in content units. */
    fun begin(color: Int, scale: Double, x: Float, y: Float): StrokeBuffer
    fun clearGuess()
    fun guess(x: Int, y: Int, width: Int)
    fun show(eventNanos: Long)
    /** The pen lifted. The stroke stays visible. Returns its number. */
    fun end(): Int
    fun cancel()
    /** The next frame shows this stroke and all before it on the page. They can go as soon as that frame is really on the screen. */
    fun release(number: Int)
    /** The page is about to move: nothing may stay behind. */
    fun releaseNow(number: Int)
}

sealed interface Tool {
    data class Pen(val pen: PenSettings) : Tool
    data object Eraser : Tool
    data object Lasso : Tool
    data object Text : Tool
    data class Place(val shape: String) : Tool
}

/** Where the note is on the screen: `pixel = units · scale + x`. */
data class View(val scale: Double = 0.0, val x: Double = 0.0, val y: Double = 0.0)

/**
 * Everything that happens on the pages: what is visible, moving and zooming, and what the pen does.
 * It lives on the main thread and knows nothing about Android or Windows.
 */
class NoteController(
    val note: OpenNote, private val scope: CoroutineScope, workers: CoroutineDispatcher, workerCount: Int, private val errors: ErrorCenter,
    private val nowMs: () -> Long, val pictures: () -> PictureSource = { PictureSource.None }, val texts: () -> TextPainter? = { null },
) : TileContent {
    var density = 1f
    var width = 0; private set
    var height = 0; private set
    var view by mutableStateOf(View()); private set
    var layout by mutableStateOf(NoteLayout(emptyList())); private set
    var tool by mutableStateOf<Tool>(Tool.Pen(DEFAULT_PENS[0]))
    /** While the S Pen button or the right mouse button is held (INK-5). */
    var isErasing by mutableStateOf(false); private set
    var eraserSize by mutableStateOf(500)
    var sensitivity = DEFAULT_SENSITIVITY
    var live: LiveInk? = null
    var penIsDown = false; private set
    /** The page in the middle of the screen, starting at 0. */
    var currentPage by mutableStateOf(0); private set
    /** Where the eraser is on the screen, for the circle that shows what it will remove. Also while the pen only hovers. */
    var eraserAt by mutableStateOf<Pair<Float, Float>?>(null); private set
    private var erasingNow = false
    /** When the pen was last near the screen. Fingers and palms are ignored for a moment after that. */
    var penSeenAt = 0L

    private val painters = ThreadLocal<ObjectPainter>()
    val tiles = Tiles(this, scope, workers, workerCount, { painters.get() ?: ObjectPainter(pictures, texts).also(painters::set) }) { errors.report(it, "A page could not be drawn.", "drawing a page") }
    private val stopListening = note.listen(::onChange)
    private var quiet = false

    init {
        tiles.onShown = { o -> liveNumbers.remove(o.id)?.let { done -> shownNumbers += done; releaseShown() } }
    }

    fun close() { stopListening(); live = null }

    override fun page(id: Id) = layout.find(id)?.page
    override fun objects(id: Id) = note.objects(id)

    // ---- the view

    fun setSize(w: Int, h: Int) {
        if (w == width && h == height) return
        val first = width == 0
        val middle = if (first) null else docX(width / 2f) to docY(0f)
        width = w; height = h
        if (first) fitWidth() else { view = view.copy(x = w / 2 - middle!!.first * view.scale); clampView() }
    }

    val minScale get() = 0.15 * normalScale
    val maxScale get() = 8.0 * normalScale
    /** The size of a page in the prototype: 880 for the width of A4. */
    private val normalScale get() = 880.0 * density / 21000

    fun fitWidth() {
        if (width == 0 || layout.pages.isEmpty()) return
        val s = min(normalScale, (width - 60.0 * density).coerceAtLeast(100.0) / max(21000, layout.width))
        val top = view.takeIf { it.scale > 0 }?.let { -it.y / it.scale } ?: 0.0
        view = View(s, width / 2.0, if (view.scale > 0) -top * s else (TOP * density).toDouble())
        clampView(); refresh(false)
    }

    private fun relayout(pages: List<PageState>) {
        if (resizing != null) return
        val first = layout.pages.isEmpty()
        // The page the user looks at stays where it is, whatever happened above it.
        val anchor = layout.pages.getOrNull(currentPage)
        layout = NoteLayout(pages)
        if (first) fitWidth() else {
            val same = anchor?.let { layout.find(it.page.id) }
            if (same != null) view = view.copy(x = view.x + (anchor.x - same.x) * view.scale, y = view.y + (anchor.y - same.y) * view.scale)
            clampView(); refresh(false)
        }
    }

    private fun clampView() {
        val v = view; if (v.scale == 0.0) return
        val w = layout.width * v.scale; val side = 28 * density
        val x: Double = if (w + 2 * side <= width) width / 2.0 else v.x.coerceIn((width - side - w / 2).toDouble(), (side + w / 2).toDouble())
        val h = layout.height * v.scale; val top = TOP * density; val bottom = BOTTOM * density
        val y = if (h + top + bottom <= height) top.toDouble() else v.y.coerceIn((height - bottom - h).toDouble(), top.toDouble())
        view = v.copy(x = x, y = y)
    }

    private var flinging: Job? = null
    fun stopMoving() { flinging?.cancel(); flinging = null }

    /** Strokes on the fast layer, by the object they became, and those whose tiles are ready. */
    private val liveNumbers = LinkedHashMap<Id, Int>(); private val shownNumbers = ArrayList<Int>()
    private fun releaseShown() {
        // In order: a stroke can only go when all before it can.
        val oldest = liveNumbers.values.minOrNull() ?: Int.MAX_VALUE
        shownNumbers.filter { it < oldest }.maxOrNull()?.let { n -> live?.release(n); shownNumbers.removeAll { it <= n } }
    }
    private fun beforeMoving() { if (liveNumbers.isNotEmpty() || lastLive > 0) { live?.releaseNow(lastLive); liveNumbers.clear(); shownNumbers.clear(); lastLive = 0 } }
    private var lastLive = 0

    fun panBy(dx: Float, dy: Float) { beforeMoving();  view = view.copy(x = view.x + dx, y = view.y + dy); clampView(); refresh(tiles.scale != view.scale) }

    fun fling(vx: Float, vy: Float) {
        stopMoving()
        flinging = scope.launch {
            val sideways = abs(vx) > abs(vy) * 2; var last = 0f
            AnimationState(0f, if (sideways) vx else vy).animateDecay(exponentialDecay(1.1f)) { val d = value - last; last = value; if (sideways) panBy(d, 0f) else panBy(0f, d) }
        }
    }

    fun zoomBy(factor: Float, atX: Float, atY: Float) {
        beforeMoving()
        val s = (view.scale * factor).coerceIn(minScale, maxScale); val f = s / view.scale
        view = View(s, atX - (atX - view.x) * f, atY - (atY - view.y) * f)
        clampView(); refresh(true)
        sharpen()
    }

    private var sharpening: Job? = null
    /** Tiles are drawn for one exact size. While zooming the old ones are stretched, afterwards everything becomes sharp (PERF-5). */
    private fun sharpen() { sharpening?.cancel(); sharpening = scope.launch { delay(70); refresh(false) } }

    fun showPage(index: Int) {
        val p = layout.pages.getOrNull(index) ?: return
        stopMoving()
        view = view.copy(y = TOP * density - p.rect.y0 * view.scale); clampView(); refresh(false)
    }

    /** After undo: shows the page where something changed, unless it is already visible. */
    fun showIfHidden(page: Id) { val i = layout.pages.indexOfFirst { it.page.id == page }; if (i >= 0 && visiblePages().none { it.page.id == page }) showPage(i) }

    // ---- resizing pages

    class Resizing(val page: Id, val sides: String, val before: PageState, val placed: PlacedPage)
    var resizing by mutableStateOf<Resizing?>(null); private set

    fun startResize(p: PageState, sides: String) { val placed = layout.find(p.id) ?: return; stopMoving(); beforeMoving(); resizing = Resizing(p.id, sides, p, placed) }

    /** The whole way since the start, in units. Only the edge moves; nothing is deleted yet (PAGE-5). */
    fun resizeBy(dx: Int, dy: Int) {
        val r = resizing ?: return
        val now = r.before.copy(rect = Edits.dragged(r.before, r.sides, dx, dy))
        layout = NoteLayout(note.pages.value.map { if (it.id == r.page) now else it }, r.placed)
        refresh(false)
    }

    /** Returns true when something outside the new edge was deleted. */
    fun endResize(): Boolean {
        val r = resizing ?: return false; val now = layout.find(r.page)!!.page.rect
        resizing = null
        if (now == r.before.rect) { relayout(note.pages.value); return false }
        val objects = note.objects(r.page) ?: run { relayout(note.pages.value); return false }
        return resizeTo(r.before, Edits.resize(r.before, objects.all, now, note.seen))
    }
    fun cancelResize() { resizing = null; relayout(note.pages.value) }

    fun resizeTo(p: PageState, drafts: List<Draft>): Boolean {
        note.edit(drafts)
        return drafts.any { it.change is Change.ObjectDelete || it.change is Change.ObjectErase }
    }

    fun docX(px: Float) = (px - view.x) / view.scale
    fun docY(py: Float) = (py - view.y) / view.scale
    /** Where content (0, 0) of a page is on the screen, on a whole pixel, so that tiles stay sharp. */
    fun originX(p: PlacedPage) = round(p.x * view.scale + view.x).toFloat()
    fun originY(p: PlacedPage) = round(p.y * view.scale + view.y).toFloat()

    fun visiblePages(): List<PlacedPage> { val y0 = docY(0f); val y1 = docY(height.toFloat()); return layout.pages.filter { it.rect.y1 >= y0 && it.rect.y0 <= y1 } }

    /** The part of a page that is on the screen, in its content units. */
    fun visiblePart(p: PlacedPage): IntRect? {
        val x0 = floor(docX(0f)).toInt() - p.x; val y0 = floor(docY(0f)).toInt() - p.y; val x1 = ceil(docX(width.toFloat())).toInt() - p.x; val y1 = ceil(docY(height.toFloat())).toInt() - p.y
        val r = p.page.rect
        val part = IntRect(max(x0, r.x0), max(y0, r.y0), min(x1, r.x1) - 1, min(y1, r.y1) - 1)
        return part.takeIf { it.width > 0 && it.height > 0 }
    }

    private fun refresh(zooming: Boolean) {
        if (view.scale == 0.0 || layout.pages.isEmpty()) return
        if (!zooming) tiles.setScale(view.scale)
        val seen = visiblePages()
        val middle = docY(height / 2f)
        currentPage = layout.pages.indices.minByOrNull { val r = layout.pages[it].rect; if (middle < r.y0) r.y0 - middle else if (middle > r.y1) middle - r.y1 else 0.0 } ?: 0
        // The current page and its neighbours stay in memory, and whatever else is on the screen (PERF-2).
        val near = (seen + listOfNotNull(layout.pages.getOrNull(currentPage - 1), layout.pages.getOrNull(currentPage), layout.pages.getOrNull(currentPage + 1))).map { it.page.id }.toSet()
        note.keepOnly(near)
        for (id in near) if (note.objects(id) == null) load(id)
        if (!zooming || tiles.scale > 0) tiles.show(seen.mapNotNull { p -> visiblePart(p)?.let { p.page to it } })
    }

    private val loading = HashSet<Id>()
    private fun load(id: Id) {
        if (!loading.add(id)) return
        scope.launch {
            try { note.loadPage(id) } catch (e: CancellationException) { throw e } catch (e: Exception) { errors.report(e, "A page could not be opened.", "loading a page") { load(id) } } finally { loading.remove(id) }
        }
    }

    private fun onChange(c: PageChange) { if (!quiet) tiles.changed(c.page, c.area, c.onTop) }

    // ---- the pen

    /** The pen or mouse is above the page without touching it. */
    fun hover(x: Float, y: Float, button: Boolean) {
        if (penIsDown) return
        eraserAt = if (tool is Tool.Eraser || button) x to y else null
    }
    fun hoverEnd() { if (!penIsDown) eraserAt = null }

    private var penPage: PlacedPage? = null
    private var buffer: StrokeBuffer? = null
    private var ox = 0f; private var oy = 0f
    private var lastX = 0.0; private var lastY = 0.0
    /** What the eraser has removed since it touched the page. It becomes one operation per stroke when the pen lifts. */
    private val erased = LinkedHashMap<Id, Pair<ObjectState, Ranges>>()

    /** Content units on the page under the pen. */
    private fun cx(px: Float) = ((px - ox) / view.scale).toFloat()
    private fun cy(py: Float) = ((py - oy) / view.scale).toFloat()
    private fun inkWidth(p: PenSettings, pressure: Float) = if (pressure < 0) p.width.toFloat() else Pressure.width(p.width, pressure, sensitivity)

    /** [pressure] is negative for a mouse. [button]: S Pen button or right mouse button. */
    fun penDown(x: Float, y: Float, pressure: Float, button: Boolean, nanos: Long) {
        stopMoving()
        val p = layout.at(docX(x), docY(y)) ?: return
        if (note.objects(p.page.id) == null && (button || tool is Tool.Eraser)) return
        penIsDown = true; errors.setPenDown(true)
        penPage = p; ox = originX(p); oy = originY(p)
        val t = tool
        if (button || t is Tool.Eraser) {
            isErasing = button; erasingNow = true; lastX = cx(x).toDouble(); lastY = cy(y).toDouble(); eraserAt = x to y
            eraseTo(lastX, lastY)
        } else if (t is Tool.Pen) {
            eraserAt = null
            buffer = live?.begin(t.pen.color, view.scale, ox, oy)?.also { add(it, x, y, inkWidth(t.pen, pressure)) }
            live?.show(nanos)
        }
    }

    private fun add(b: StrokeBuffer, x: Float, y: Float, w: Float) {
        val r = penPage!!.page.rect
        b.add(cx(x).coerceIn(r.x0.toFloat(), r.x1.toFloat()), cy(y).coerceIn(r.y0.toFloat(), r.y1.toFloat()), w)
    }

    /** One point. Several can arrive before [penShow]. Creates no objects while a line is drawn. */
    fun penMove(x: Float, y: Float, pressure: Float) {
        if (!penIsDown) return
        val b = buffer
        if (b != null) add(b, x, y, inkWidth((tool as Tool.Pen).pen, pressure))
        else if (erasingNow) { eraserAt = x to y; eraseTo(cx(x).toDouble(), cy(y).toDouble()) }
    }

    fun clearGuess() { if (buffer != null) live?.clearGuess() }
    fun penGuess(x: Float, y: Float) {
        val b = buffer ?: return; if (b.size == 0) return
        val r = penPage!!.page.rect
        live?.guess(cx(x).toInt().coerceIn(r.x0, r.x1), cy(y).toInt().coerceIn(r.y0, r.y1), b.width[b.size - 1])
    }
    fun penShow(nanos: Long) { if (buffer != null) live?.show(nanos) }

    fun penUp() {
        if (!penIsDown) return
        val b = buffer; val p = penPage!!.page; val t = tool
        if (b != null) {
            val id = newId()
            // Remembered first: the tiles can be ready before addStroke returns.
            lastLive = live?.end() ?: 0; liveNumbers[id] = lastLive
            addStroke(p, id, (t as Tool.Pen).pen.color, b.toPoints())
        } else if (erasingNow) finishErasing()
        endPen()
    }

    fun penCancel() {
        if (!penIsDown) return
        if (buffer != null) live?.cancel()
        if (erased.isNotEmpty()) { val objects = note.objects(penPage!!.page.id); for ((o, _) in erased.values) { objects?.put(o); tiles.changed(o.page, o.bounds) }; erased.clear() }
        endPen()
    }

    private fun endPen() { buffer = null; penPage = null; penIsDown = false; isErasing = false; erasingNow = false; if (tool !is Tool.Eraser) eraserAt = null; errors.setPenDown(false) }

    private var lastZ = 0L
    /** Later objects are drawn on top, also when both devices write at the same time. */
    fun nextZ(): Long { lastZ = max(lastZ + 1, nowMs() * 1000); return lastZ }

    private fun addStroke(p: PageState, id: Id, color: Int, points: InkPoints) {
        val ink = Content(ink = Ink(color, Bytes(InkCodec.encode(points)), nowMs()))
        note.edit(preparePage(p, points.bounds.y1) + Draft(p.note, p.id, id, Change.ObjectAdd(nextZ(), ink, pageRect = p.rectOp)))
    }

    /** Endless pages grow while writing, and a size that came from the other device's writing is kept. */
    fun preparePage(p: PageState, bottom: Int): List<Draft> {
        val taller = Edits.grown(p, bottom) ?: return Edits.settle(p, note.seen)
        return listOf(pageDraft(p, Change.PageRect(taller, note.seen)))
    }

    private fun eraseTo(x: Double, y: Double) {
        val p = penPage!!.page; val objects = note.objects(p.id) ?: return
        val r = eraserSize / 2.0
        val eraser = InkCut.eraser(lastX, lastY, x, y, r)
        val box = IntRect(floor(min(lastX, x)).toInt(), floor(min(lastY, y)).toInt(), ceil(max(lastX, x)).toInt(), ceil(max(lastY, y)).toInt()).grow(ceil(r).toInt())
        lastX = x; lastY = y
        var hit: IntRect? = null
        for (o in objects.near(box)) {
            if (o.box != null) continue
            val gone = o.toErase(max(10.0, r / 3), eraser)
            if (gone.isEmpty) continue
            val before = erased[o.id]
            erased[o.id] = (before?.first ?: o) to (before?.second?.union(gone) ?: gone)
            objects.put(o.copy(erases = o.erases + (PREVIEW to (o.erases[PREVIEW] ?: Ranges.EMPTY).union(gone))))
            // Only the surroundings of the eraser change, not the whole stroke.
            hit = box.grow(200 + (o.lines.maxOfOrNull { l -> l.width.maxOrNull() ?: 0 } ?: 0))
        }
        hit?.let { tiles.changed(p.id, it) }
    }

    private fun finishErasing() {
        if (erased.isEmpty()) return
        val p = penPage!!.page; val objects = note.objects(p.id) ?: return
        val drafts = erased.values.flatMap { (o, gone) -> objects.put(o); Edits.erase(o, gone) }
        val done = erased.values.map { it.first }
        erased.clear()
        // The tiles already show the result.
        quiet = true
        try { note.edit(Edits.settle(p, note.seen) + drafts) } finally { quiet = false }
        // A tiny rest that was too small to be ink disappears together with the stroke.
        for (o in done) if (objects[o.id]?.isShown == false) tiles.changed(p.id, o.bounds)
    }

    // Last in the class: this can start at once, and everything above must exist by then.
    init { scope.launch { note.pages.collect { relayout(it) } } }

    companion object { /** The user prefers a light difference. */ const val DEFAULT_SENSITIVITY = 0.25f; private const val TOP = 22; private const val BOTTOM = 150; private val PREVIEW = OpId("preview", 0) }
}
