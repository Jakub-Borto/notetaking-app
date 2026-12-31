package app.notetaking.ui.canvas

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.runtime.derivedStateOf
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
import app.notetaking.domain.model.Shape
import app.notetaking.domain.shape.HeldShape
import app.notetaking.domain.shape.Recognized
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
    /** Shows something and is gone a few seconds later. It never becomes part of the note (INK-11). */
    data object Laser : Tool
    data class Place(val shape: String) : Tool
    /** One of "My shapes" */ data class PlaceSaved(val id: Id, val objects: List<Content>) : Tool
}

/** One line of the laser pointer, only on this screen. */
class LaserLine(val page: Id, private val points: InkPoints) {
    val path by lazy(LazyThreadSafetyMode.NONE) { ComposePathSink().also { InkOutline().build(points, it, 1f) }.path }
}

/** Where the note is on the screen: `pixel = units · scale + x`. */
data class View(val scale: Double = 0.0, val x: Double = 0.0, val y: Double = 0.0)

/**
 * Everything that happens on the pages: what is visible, moving and zooming, and what the pen does.
 * It lives on the main thread and knows nothing about Android or Windows.
 */
class NoteController(
    val note: OpenNote, val scope: CoroutineScope, val workers: CoroutineDispatcher, workerCount: Int, private val errors: ErrorCenter,
    private val nowMs: () -> Long, val pictures: () -> PictureSource = { PictureSource.None }, val texts: () -> TextPainter? = { null },
) : TileContent {
    var density = 1f
    /** Small pictures of the pages, for those that are not ready. */
    var preview: (Id) -> androidx.compose.ui.graphics.ImageBitmap? = { null }
    var width = 0; private set
    /** Gets smaller when the keyboard opens. */
    var height by mutableStateOf(0); private set
    var view by mutableStateOf(View()); private set
    var layout by mutableStateOf(NoteLayout(emptyList())); private set
    var tool by mutableStateOf<Tool>(Tool.Pen(DEFAULT_PENS[0]))
    /** While the S Pen button or the right mouse button is held (INK-5). */
    var isErasing by mutableStateOf(false); private set
    var eraserSize by mutableStateOf(500)
    var sensitivity = DEFAULT_SENSITIVITY
    var snapping = true
    /** Color and thickness of new shapes and lines. */
    var pen = DEFAULT_PENS[0]
    var live: LiveInk? = null
    val select = SelectionTool(this)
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

    private var hidden = emptySet<Id>()
    override fun isHidden(o: ObjectState) = o.id in hidden
    /** Takes objects off the page while they are moved or edited. */
    fun hide(page: Id, ids: Set<Id>) { val o = note.objects(page) ?: return; hidden = hidden + ids; for (i in ids) o[i]?.let { tiles.changed(page, it.bounds) } }
    fun show(page: Id) { val before = hidden; hidden = emptySet(); val o = note.objects(page) ?: return; for (i in before) o[i]?.let { tiles.changed(page, it.bounds) } }
    fun showAll() { hidden = emptySet(); for (p in layout.pages) tiles.changed(p.page.id, null) }

    /** For everything that takes a moment. Errors open the pop-up. */
    fun launch(what: String, doing: String, block: suspend CoroutineScope.() -> Unit) = scope.launch { try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { errors.report(e, what, doing) } }

    // ---- the view

    fun setSize(w: Int, h: Int) {
        if (w == width && h == height) return
        val first = width == 0 || view.scale == 0.0
        val middle = if (first) null else docX(width / 2f) to docY(0f)
        width = w; height = h
        if (first) fitWidth() else { view = view.copy(x = w / 2 - middle!!.first * view.scale); clampView() }
    }

    /** The whiteboard, when this note is one (PAGE-15). */
    val board: PlacedPage? get() = layout.pages.firstOrNull()?.takeIf { it.page.isBoard }

    /** For the parts of the screen that only want to know this, and not every movement. */
    val isBoard by derivedStateOf { board != null }

    val minScale get() = (if (board != null) 0.03 else 0.15) * normalScale
    val maxScale get() = 8.0 * normalScale
    /** The size of a page in the prototype: 880 for the width of A4. */
    private val normalScale get() = 880.0 * density / 21000

    /** 1: a page has the size of the prototype. */
    val zoom get() = view.scale / normalScale

    private var fitting: Job? = null
    /** Everything on the whiteboard at once, but nothing larger than usual. */
    fun showEverything() {
        val p = board ?: return; stopMoving(); fitting?.cancel()
        fitting = launch("The whiteboard could not be shown.", "showing a whiteboard") {
            // What is on it has to be known first.
            val objects = note.loadPage(p.page.id); val r = Edits.used(objects.all); if (width == 0) return@launch
            beforeMoving(); val s = min((width - 40.0 * density) / r.width, (height - 40.0 * density) / r.height).coerceIn(if (objects.shownCount == 0) normalScale else minScale, normalScale)
            view = View(s, width / 2.0 - (p.x + r.centerX.toDouble()) * s, height / 2.0 - (p.y + r.centerY.toDouble()) * s); clampView(); refresh(false)
        }
    }

    fun fitWidth() {
        if (width == 0 || layout.pages.isEmpty()) return
        if (board != null) { showEverything(); return }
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

    /** Where the buttons after the last page begin, below its edge. The plus of an endless page hangs there and grows with it (PAGE-14). */
    val afterLast: Double get() { val space = 28.0 * density; return if (layout.pages.lastOrNull()?.page?.type == PageType.Endless) max(space, PLUS_HEIGHT / 2 * view.scale + 12 * density) else space }
    private val below get() = BOTTOM * density + afterLast - 28.0 * density

    private fun clampView() {
        val v = view; if (v.scale == 0.0) return
        board?.let { b -> val r = b.rect; view = v.copy(x = v.x.coerceIn(width - r.x1 * v.scale, -r.x0 * v.scale), y = v.y.coerceIn(height - r.y1 * v.scale, -r.y0 * v.scale)); return }
        val w = layout.width * v.scale; val side = 28 * density
        val x: Double = if (w + 2 * side <= width) width / 2.0 else v.x.coerceIn((width - side - w / 2).toDouble(), (side + w / 2).toDouble())
        val h = layout.height * v.scale; val top = TOP * density; val bottom = below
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

    /** How much detail is left out while something moves fast, in pixels. */
    var coarseness = 0f
    private var calming: Job? = null
    private fun moving(fast: Boolean) {
        // Slow movement does not keep it going. A flick runs out over seconds, and by then the writing has to be sharp.
        if (coarseness == 0f || !fast) return
        tiles.coarse = coarseness
        calming?.cancel(); calming = scope.launch { delay(90); tiles.coarse = 0f }
    }

    /** Returns how far the fingers went past the end of the note. */
    fun panBy(dx: Float, dy: Float): Float {
        beforeMoving(); moving(abs(dy) > 40 * density)
        val wanted = view.y + dy
        view = view.copy(x = view.x + dx, y = wanted); clampView(); refresh(tiles.scale != view.scale)
        return if (dy < 0) (view.y - wanted).toFloat().coerceAtLeast(0f) else 0f
    }

    /** Everything from above the first page to below the last one, in pixels. */
    private val whole get() = layout.height * view.scale + TOP * density + below
    /** For the scroll bar (NAV-15): from 0 at the top to 1 at the end, and how much of the note is on the screen. */
    val scrolled: Float get() { val room = whole - height; return if (room <= 0) 0f else ((TOP * density - view.y) / room).toFloat().coerceIn(0f, 1f) }
    val shownPart: Float get() = if (view.scale == 0.0 || whole <= height) 1f else (height / whole).toFloat()
    fun scrollTo(at: Float) { val room = whole - height; if (board != null || room <= 0 || view.scale == 0.0) return; stopMoving(); panBy(0f, (TOP * density - at * room - view.y).toFloat()) }

    /** Pulling up past the end adds a page (PAGE-8). From 0 to 1, where 1 is far enough. */
    var pull by mutableStateOf(0f); private set
    var onPulled: () -> Unit = {}
    fun pullBy(pixels: Float) { pull = (pull + pixels / (130 * density)).coerceIn(0f, 1.2f) }
    /** The last page is as far up as it goes. */
    val isAtEnd get() = board == null && layout.pages.isNotEmpty() && view.y <= height - below - layout.height * view.scale + 2
    fun endPull(calm: Boolean) { val enough = pull >= 1f && calm; pull = 0f; if (enough) onPulled() }

    fun fling(vx: Float, vy: Float) {
        stopMoving()
        flinging = scope.launch {
            var last = 0f
            if (board != null) { val v = hypot(vx, vy); AnimationState(0f, v).animateDecay(exponentialDecay(1.1f)) { val d = value - last; last = value; panBy(d * vx / v, d * vy / v) }; return@launch }
            val sideways = abs(vx) > abs(vy) * 2
            AnimationState(0f, if (sideways) vx else vy).animateDecay(exponentialDecay(1.1f)) { val d = value - last; last = value; if (sideways) panBy(d, 0f) else panBy(0f, d) }
        }
    }

    fun zoomBy(factor: Float, atX: Float, atY: Float) {
        beforeMoving(); moving(true)
        val s = (view.scale * factor).coerceIn(minScale, maxScale); val f = s / view.scale
        view = View(s, atX - (atX - view.x) * f, atY - (atY - view.y) * f)
        clampView(); refresh(true)
        sharpen()
    }

    private var sharpening: Job? = null
    /** Tiles are drawn for one exact size. While zooming the old ones are stretched, afterwards everything becomes sharp (PERF-5). */
    private fun sharpen() { sharpening?.cancel(); sharpening = scope.launch { delay(70); refresh(false) } }

    fun showPage(index: Int) {
        // A page that was added just now belongs to the layout from here on.
        if (resizing == null && layout.pages.map { it.page } != note.pages.value) relayout(note.pages.value)
        val p = layout.pages.getOrNull(index) ?: return
        if (board != null) { showEverything(); return }
        stopMoving()
        view = view.copy(y = TOP * density - p.rect.y0 * view.scale); clampView(); refresh(false)
    }

    /** After undo: shows the page where something changed, unless it is already visible. */
    fun showIfHidden(page: Id) { val i = layout.pages.indexOfFirst { it.page.id == page }; if (i >= 0 && visiblePages().none { it.page.id == page }) showPage(i) }

    // ---- resizing pages

    class Resizing(val page: Id, val sides: String, val before: PageState, val placed: PlacedPage, /** Sizes that pull (PAGE-13). */ val sizes: PageSizes, /** What the size is equal to right now, for the label. */ val match: String? = null)
    var resizing by mutableStateOf<Resizing?>(null); private set

    fun startResize(p: PageState, sides: String) { val placed = layout.find(p.id) ?: return; stopMoving(); beforeMoving(); resizing = Resizing(p.id, sides, p, placed, PageSizes.of(note.pages.value, p)) }

    /** The whole way since the start, in units. Only the edge moves; nothing is deleted yet (PAGE-5). */
    fun resizeBy(dx: Int, dy: Int, snap: Boolean = snapping) {
        val r = resizing ?: return
        val s = if (snap) r.sizes.pull(r.before, r.sides, dx, dy, 8 * density / view.scale) else PageSizes.Pulled(Edits.dragged(r.before, r.sides, dx, dy), null)
        if (s.match != r.match) resizing = Resizing(r.page, r.sides, r.before, r.placed, r.sizes, s.match)
        // The same size again is no change. Otherwise the screen, which reports the resting pointer again after every change, would never come to rest.
        if (layout.find(r.page)?.page?.rect == s.rect) return
        val now = r.before.copy(rect = s.rect)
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

    /** Moves the page just enough that these heights on it can be seen, for example where the user types (NOTE-5). */
    fun reveal(page: Id, y0: Double, y1: Double) {
        val p = layout.find(page) ?: return; val edge = 16 * density; val a = originY(p) + y0 * view.scale; val b = originY(p) + y1 * view.scale
        if (b > height - edge) { stopMoving(); panBy(0f, (height - edge - b).toFloat()) } else if (a < edge) { stopMoving(); panBy(0f, (edge - a).toFloat()) }
    }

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
        // The ones next to what is seen are there too, so that things can line up with them (OBJ-7).
        val first = seen.firstOrNull()?.let { layout.pages.indexOf(it) } ?: currentPage; val last = seen.lastOrNull()?.let { layout.pages.indexOf(it) } ?: currentPage
        val near = (seen + listOfNotNull(layout.pages.getOrNull(first - 1), layout.pages.getOrNull(last + 1), layout.pages.getOrNull(currentPage - 1), layout.pages.getOrNull(currentPage), layout.pages.getOrNull(currentPage + 1))).map { it.page.id }.toSet()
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

    private fun onChange(c: PageChange) { if (!quiet) tiles.changed(c.page, c.area, c.onTop); select.refresh() }
    /** A picture or slide can be drawn better now. */
    fun pictureReady(file: String) { for (p in layout.pages) { if (p.page.slide?.file == file) tiles.changed(p.page.id, p.page.slide!!.rect); note.objects(p.page.id)?.all?.forEach { if (it.isShown && it.content?.image?.file?.hash == file) tiles.changed(p.page.id, it.bounds) } } }

    // ---- the pen

    /** The pen or mouse is above the page without touching it. */
    /** Where the mouse or pen is, for pasting. */
    var pointer: Pair<Float, Float>? = null; private set
    fun hover(x: Float, y: Float, button: Boolean) {
        pointer = x to y
        if (penIsDown) return
        eraserAt = if (tool is Tool.Eraser || button) x to y else null
    }
    /** Where a finger was held still, for the small "Paste" button (OBJ-9). */
    var holdAt by mutableStateOf<Pair<Float, Float>?>(null)
    fun fingerHold(x: Float, y: Float) { if (!penIsDown && layout.at(docX(x), docY(y)) != null) holdAt = x to y }
    fun hoverEnd() { pointer = null; if (!penIsDown) eraserAt = null }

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
        penIsDown = true; errors.setPenDown(true); select.forgetTargets(); holdAt = null
        penPage = p; ox = originX(p); oy = originY(p)
        val t = tool
        if (button || t is Tool.Eraser) {
            isErasing = button; erasingNow = true; lastX = cx(x).toDouble(); lastY = cy(y).toDouble(); eraserAt = x to y
            eraseTo(lastX, lastY)
        } else if (t is Tool.Pen) {
            eraserAt = null
            buffer = live?.begin(t.pen.color, view.scale, ox, oy)?.also { add(it, x, y, inkWidth(t.pen, pressure)) }
            live?.show(nanos)
            stillX = x; stillY = y; stillSince = nanos; watchForShape()
        } else if (t is Tool.Laser) {
            // Everything that is still there lights up again, and stays as long as the pen is down.
            fading?.cancel(); laserLight = 1f; eraserAt = null; laserWidth = (LASER_DP * density / view.scale).toFloat()
            buffer = live?.begin(LASER, view.scale, ox, oy)?.also { add(it, x, y, laserWidth) }; live?.show(nanos)
        } else if (t is Tool.Lasso) select.down(p.page.id, cx(x).toDouble(), cy(y).toDouble())
        else if (t is Tool.Place || t is Tool.PlaceSaved) { val px = cx(x).toDouble(); val py = cy(y).toDouble(); placing = Placing(p.page, px, py, px, py) }
        else { downAt = x to y }
    }

    private fun add(b: StrokeBuffer, x: Float, y: Float, w: Float) {
        val r = penPage!!.page.rect
        b.add(cx(x).coerceIn(r.x0.toFloat(), r.x1.toFloat()), cy(y).coerceIn(r.y0.toFloat(), r.y1.toFloat()), w)
    }

    /** One point. Several can arrive before [penShow]. Creates no objects while a line is drawn. */
    fun penMove(x: Float, y: Float, pressure: Float) {
        if (!penIsDown) return
        val b = buffer
        if (quick != null) { followQuick(x, y); return }
        if (b != null) {
            val t = tool
            add(b, x, y, if (t is Tool.Pen) inkWidth(t.pen, pressure) else laserWidth)
            // A hand is never completely still. A millimeter around the resting place still counts.
            if (abs(x - stillX) + abs(y - stillY) > 5 * density) { stillX = x; stillY = y; stillSince = 0 }
        }
        else if (placing != null) movePlacing(cx(x).toDouble(), cy(y).toDouble())
        else if (tool is Tool.Lasso && !erasingNow) select.move(cx(x).toDouble(), cy(y).toDouble())
        else if (erasingNow) { eraserAt = x to y; eraseTo(cx(x).toDouble(), cy(y).toDouble()) }
    }

    fun clearGuess() { if (buffer != null && quick == null) live?.clearGuess() }
    fun penGuess(x: Float, y: Float) {
        val b = buffer ?: return; if (b.size == 0 || quick != null) return
        val r = penPage!!.page.rect
        live?.guess(cx(x).toInt().coerceIn(r.x0, r.x1), cy(y).toInt().coerceIn(r.y0, r.y1), b.width[b.size - 1])
    }
    fun penShow(nanos: Long) { if (buffer != null && quick == null) { if (stillSince == 0L) stillSince = nanos; live?.show(nanos) } }

    fun penUp() {
        if (!penIsDown) return
        val b = buffer; val p = penPage!!.page; val t = tool; val q = quick
        if (b != null && t is Tool.Laser) {
            lastLive = live?.end() ?: 0; laser = laser + LaserLine(p.id, b.toPoints()); shownNumbers += lastLive; releaseShown()
        } else if (b != null && q != null) addQuickShape(p, (t as Tool.Pen).pen, b.toPoints(), q)
        else if (b != null) {
            val id = newId()
            // Remembered first: the tiles can be ready before addStroke returns.
            lastLive = live?.end() ?: 0; liveNumbers[id] = lastLive
            addStroke(p, id, (t as Tool.Pen).pen.color, b.toPoints())
        } else if (erasingNow) finishErasing()
        else if (placing != null) finishPlacing()
        else if (t is Tool.Lasso) select.up()
        else downAt?.let { (x, y) -> press(x, y) }
        endPen()
    }

    fun penCancel() {
        if (!penIsDown) return
        if (buffer != null && quick == null) live?.cancel()
        select.cancel(); placing = null
        if (erased.isNotEmpty()) { val objects = note.objects(penPage!!.page.id); for ((o, _) in erased.values) { objects?.put(o); tiles.changed(o.page, o.bounds) }; erased.clear() }
        endPen()
    }

    private fun endPen() { if (laser.isNotEmpty()) fadeLaser(); quickWatch?.cancel(); quick = null; found = null; held = null; select.forgetTargets(); downAt = null; buffer = null; penPage = null; penIsDown = false; isErasing = false; erasingNow = false; if (tool !is Tool.Eraser) eraserAt = null; errors.setPenDown(false) }

    // ---- the laser pointer (INK-11)

    /** Lines that are still visible. They are never saved, synced or exported. */
    var laser by mutableStateOf<List<LaserLine>>(emptyList()); private set
    /** 1 is fully visible, 0 is gone. */
    var laserLight by mutableStateOf(1f); private set
    private var laserWidth = 0f; private var fading: Job? = null

    private fun fadeLaser() {
        fading?.cancel()
        fading = scope.launch {
            delay(LASER_STAYS); animate(1f, 0f, animationSpec = tween(LASER_FADES, easing = LinearEasing)) { v, _ -> laserLight = v }
            laser = emptyList(); laserLight = 1f
        }
    }

    // ---- quick shapes (INK-10): hold the pen still at the end

    private var stillX = 0f; private var stillY = 0f; private var stillSince = 0L
    private var quickWatch: Job? = null
    /** The clean shape that replaces the stroke when the pen lifts. */
    var quick by mutableStateOf<ObjectState?>(null); private set

    private fun watchForShape() {
        quickWatch?.cancel()
        quickWatch = scope.launch {
            while (true) {
                delay(100)
                val b = buffer ?: return@launch; val since = stillSince
                if (since == 0L || System.nanoTime() - since < HOLD_NANOS || b.size < 2) continue
                val r = app.notetaking.domain.shape.ShapeRecognizer.recognize(b.toPoints()) ?: return@launch
                val t = tool as? Tool.Pen ?: return@launch
                live?.cancel()
                found = r; quickX = stillX; quickY = stillY; showQuick(r, t.pen)
                // A line goes to the pen at once. Other shapes stay until the pen really moves.
                if (r.kind == "line") { val x = b.x[b.size - 1].toDouble(); val y = b.y[b.size - 1].toDouble(); held = HeldShape(r, x, y).also { moveHeld(it, x, y) } }
                return@launch
            }
        }
    }

    // ---- the shape follows the pen until it lifts

    private var found: Recognized? = null; private var held: HeldShape? = null
    private var quickX = 0f; private var quickY = 0f
    private fun showQuick(r: Recognized, pen: PenSettings) { quick = preview(penPage!!.page, Shape(r.kind, r.corners, pen.color, pen.width), r.transform) }

    private fun followQuick(px: Float, py: Float) {
        val r = penPage!!.page.rect; val x = cx(px).toDouble().coerceIn(r.x0.toDouble(), r.x1.toDouble()); val y = cy(py).toDouble().coerceIn(r.y0.toDouble(), r.y1.toDouble())
        // A hand that only rests or lifts must not change a finished shape.
        val way = abs(px - quickX) + abs(py - quickY); val rest = 5 * density
        // Taken hold of where the resting ended, so that nothing jumps and nothing of a fast movement is lost.
        val h = held ?: if (way > rest) HeldShape(found ?: return, cx(quickX + (px - quickX) * rest / way).toDouble(), cy(quickY + (py - quickY) * rest / way).toDouble()).also { held = it } else return
        moveHeld(h, x, y)
    }

    private fun moveHeld(h: HeldShape, x: Double, y: Double) {
        val pen = (tool as? Tool.Pen)?.pen ?: return; val r = found; val (cx, cy) = if (snapping && r?.kind == "line") Snap.drawn(r.corners[0].toDouble(), r.corners[1].toDouble(), x, y) else h.corner(x, y)
        showQuick(h.at(cx, cy), pen)
    }

    /** An object that is only shown, not part of the note. */
    private fun preview(p: PageState, s: Shape, m: app.notetaking.domain.geometry.Affine = app.notetaking.domain.geometry.Affine.IDENTITY) =
        ObjectState("preview", p.note, p.id, Long.MAX_VALUE, Stamp(0, PREVIEW), Content(shape = s), Latest(m, Stamp(0, PREVIEW)))

    /** First the stroke, then the shape instead of it: one undo brings back the original stroke. */
    private fun addQuickShape(p: PageState, pen: PenSettings, points: InkPoints, q: ObjectState) {
        val id = newId(); addStroke(p, id, pen.color, points)
        val o = note.objects(p.id)?.get(id) ?: return
        note.edit(listOf(Edits.delete(o), Draft(p.note, p.id, newId(), Change.ObjectAdd(nextZ(), q.content!!, q.transform, pageRect = p.rectOp))))
    }

    // ---- placing shapes (OBJ-4)

    class Placing(val page: PageState, val x0: Double, val y0: Double, val x1: Double, val y1: Double)
    var placing by mutableStateOf<Placing?>(null); private set

    /** Drawing never snaps to other things, only what is moved or resized afterwards. But a line gets a straight angle (OBJ-7). */
    private fun movePlacing(x: Double, y: Double) {
        val g = placing ?: return; val t = tool; val (ex, ey) = if (snapping && t is Tool.Place && t.shape in app.notetaking.domain.shape.ShapeLibrary.STRAIGHT) Snap.drawn(g.x0, g.y0, x, y) else x to y
        placing = Placing(g.page, g.x0, g.y0, ex, ey)
    }

    /** What is being placed right now, for the screen and at the end for the note. */
    fun placed(g: Placing): List<ObjectState> = when (val t = tool) {
        is Tool.Place -> { val k = app.notetaking.domain.shape.ShapeLibrary.kind(t.shape); if (k == null) emptyList() else listOf(preview(g.page, Shape(t.shape, app.notetaking.domain.shape.ShapeLibrary.place(k, g.x0.roundToInt(), g.y0.roundToInt(), g.x1.roundToInt(), g.y1.roundToInt()), pen.color, pen.width))) }
        is Tool.PlaceSaved -> {
            val made = t.objects.mapIndexed { i, o -> ObjectState("preview$i", g.page.note, g.page.id, i.toLong(), Stamp(0, PREVIEW), o) }
            val b = made.map { it.bounds }.reduceOrNull(IntRect::union) ?: IntRect(0, 0, 1, 1); val w = g.x1 - g.x0; val h = g.y1 - g.y0
            // Only pressed: its own size around that point. Dragged: as large as the drag, with its proportions.
            val k = if (hypot(w, h) < 200) 1.0 else max(abs(w) / b.width.coerceAtLeast(1), abs(h) / b.height.coerceAtLeast(1))
            val x = if (k == 1.0) g.x0 - b.width / 2.0 else min(g.x0, g.x0 + sign(w) * b.width * k); val y = if (k == 1.0) g.y0 - b.height / 2.0 else min(g.y0, g.y0 + sign(h) * b.height * k)
            val m = app.notetaking.domain.geometry.Affine(k, 0.0, 0.0, k, x - b.x0 * k, y - b.y0 * k)
            made.map { it.copy(move = Latest(m, Stamp(0, PREVIEW))) }
        }
        else -> emptyList()
    }

    private fun finishPlacing() {
        val g = placing ?: return; placing = null
        val p = g.page
        if (tool is Tool.Place && hypot(g.x1 - g.x0, g.y1 - g.y0) < 150) return
        val drafts = placed(g).map { Draft(p.note, p.id, newId(), Change.ObjectAdd(nextZ(), it.content!!, it.transform, pageRect = p.rectOp)) }
        note.edit(preparePage(p, max(g.y0, g.y1).toInt()) + drafts)
    }

    // ---- pressing with the text tool

    private var downAt: Pair<Float, Float>? = null
    /** Where the text tool was pressed: page, x and y in units. The screen opens the editor there. */
    var onPress: (PageState, Double, Double) -> Unit = { _, _, _ -> }
    fun press(x: Float, y: Float) { val p = layout.at(docX(x), docY(y)) ?: return; if (tool is Tool.Text) onPress(p.page, (docX(x) - p.x), (docY(y) - p.y)) }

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

    companion object {
        val LASER = 0xFFFF2A2A.toInt(); /** Always equally wide on the screen, at every zoom. */ private const val LASER_DP = 4.5; const val LASER_STAYS = 1500L; const val LASER_FADES = 2000
        /** The plus button of endless pages, in units: it belongs to the page and is zoomed with it. */ const val PLUS_WIDTH = 1340; const val PLUS_HEIGHT = 525
        /** The user prefers a light difference. */ const val DEFAULT_SENSITIVITY = 0.25f; private const val HOLD_NANOS = 480_000_000L; private const val TOP = 22; private const val BOTTOM = 150; private val PREVIEW = OpId("preview", 0) }
}
