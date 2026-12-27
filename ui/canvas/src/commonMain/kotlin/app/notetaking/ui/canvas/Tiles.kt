package app.notetaking.ui.canvas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.notetaking.domain.edit.PageObjects
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.Id
import app.notetaking.domain.model.ObjectState
import app.notetaking.domain.model.PageState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** A copy that the screen can show without copying it first. Called on a background thread. */
expect fun ImageBitmap.forScreen(): ImageBitmap
expect fun ImageBitmap.toPng(): ByteArray
expect fun pictureOf(bytes: ByteArray): ImageBitmap?
expect fun pictureOf(pixels: app.notetaking.application.Pixels): ImageBitmap

/** What the tiles need to know about the note. */
interface TileContent {
    fun page(id: Id): PageState?
    fun objects(id: Id): PageObjects?
    /** Lifted by the lasso or being edited: not part of the page at the moment. */
    fun isHidden(o: ObjectState): Boolean
}

/**
 * Draws pages in squares of [SIZE] pixels on background threads and keeps them (PERF-3). A new stroke is only added to
 * the tiles below it. The main thread never draws ink, it only puts finished tiles on the screen.
 *
 * Runs on the main thread, except for the drawing itself.
 */
class Tiles(private val content: TileContent, private val scope: CoroutineScope, private val workers: CoroutineDispatcher, private val workerCount: Int, private val painter: () -> ObjectPainter, private val onError: (Throwable) -> Unit) {
    data class Key(val page: Id, val x: Int, val y: Int)
    class Tile(val key: Key) {
        var image: ImageBitmap? = null
        /** The same picture, already in the memory of the graphics chip where the system has that. */
        var screen: ImageBitmap? = null
        /** The part that no longer fits, in content units. Null and an image: up to date. */
        var dirty: IntRect? = null
        var added: ArrayList<ObjectState>? = null
        var running = false
        var usedAt = 0L
        /** Drawn in a simplified way while the page moved. */
        var coarse = false
        val isReady get() = image != null && !running && dirty == null && added == null
    }
    /** An object that the tiles below it do not show yet. It is drawn directly until they do. */
    class Fresh(val page: Id, val o: ObjectState, val waitFor: HashSet<Key>)

    /** Reading this while drawing makes the screen follow every finished tile. */
    var frame by mutableIntStateOf(0); private set

    /** While moving fast: how far a line may be from its exact shape, in pixels. 0: always exact (PERF-5). */
    var coarse = 0f
        set(v) { val stopped = field > 0 && v == 0f; field = v; if (stopped) { for (t in tiles.values) if (t.coarse) { t.coarse = false; t.dirty = area(t.key); t.added = null }; work() } }

    /** Pixels per unit of the current tiles. */
    var scale = 0.0; private set
    private var tiles = HashMap<Key, Tile>()
    /** Tiles of the zoom before, shown until the new ones are ready. */
    private var old = HashMap<Key, Tile>(); private var oldScale = 0.0
    val fresh = ArrayList<Fresh>()
    /** The tiles now contain this object, so the next frame shows it. */
    var onShown: (ObjectState) -> Unit = {}

    private var wanted: List<Key> = emptyList(); private var visible = emptySet<Key>()
    private var running = 0
    private var tick = 0L
    private val spare = ArrayDeque<Pair<Long, ImageBitmap>>()

    fun setScale(s: Double) {
        if (s == scale) return
        if (tiles.values.any { it.image != null }) { old = tiles; oldScale = scale }
        tiles = HashMap(); scale = s; val gone = fresh.toList(); fresh.clear(); for (f in gone) onShown(f.o)
        frame++
    }

    fun area(k: Key) = IntRect(floor(k.x * SIZE / scale).toInt(), floor(k.y * SIZE / scale).toInt(), ceil((k.x + 1) * SIZE / scale).toInt(), ceil((k.y + 1) * SIZE / scale).toInt())
    private fun range(r: IntRect) = IntRect(floor(r.x0 * scale / SIZE).toInt(), floor(r.y0 * scale / SIZE).toInt(), floor(r.x1 * scale / SIZE).toInt(), floor(r.y1 * scale / SIZE).toInt())

    /** Which part of which page is on the screen, most important first. A ring around it is prepared too. */
    fun show(parts: List<Pair<PageState, IntRect>>) {
        if (scale == 0.0) return
        tick++
        val now = LinkedHashSet<Key>(); val ring = LinkedHashSet<Key>()
        for ((page, part) in parts) {
            val limit = range(page.rect.copy(x1 = page.rect.x1 - 1, y1 = page.rect.y1 - 1)); val r = range(part)
            for (y in maxOf(limit.y0, r.y0 - 1)..minOf(limit.y1, r.y1 + 1)) for (x in maxOf(limit.x0, r.x0 - 1)..minOf(limit.x1, r.x1 + 1)) (if (x in r.x0..r.x1 && y in r.y0..r.y1) now else ring) += Key(page.id, x, y)
        }
        visible = now
        wanted = now.toList() + ring
        for (k in wanted) tiles.getOrPut(k) { Tile(k) }.usedAt = tick
        if (tiles.size > wanted.size + EXTRA) {
            val keep = wanted.toHashSet()
            for (t in tiles.values.filter { it.key !in keep && !it.running }.sortedBy { it.usedAt }.take(tiles.size - wanted.size - EXTRA)) { tiles.remove(t.key); recycle(t.image); forget(t.key) }
        }
        work()
    }

    private fun forget(k: Key) { for (f in fresh) f.waitFor.remove(k); settle() }

    /** Something changed on a page. [area] null: everything. [onTop]: only this was added, above everything else. */
    fun changed(page: Id, area: IntRect?, onTop: ObjectState? = null) {
        if (scale == 0.0) return
        if (area == null) { for (t in tiles.values) if (t.key.page == page) { t.dirty = area(t.key); t.added = null }; work(); return }
        val a = area.grow(ceil(2 / scale).toInt()); val r = range(a)
        val waiting = HashSet<Key>()
        fun mark(t: Tile) {
            if (onTop != null && t.dirty == null) { (t.added ?: ArrayList<ObjectState>().also { t.added = it }) += onTop; if (t.key in visible) waiting += t.key }
            else {
                // What was only going to be added is part of the repair now.
                t.dirty = (t.dirty?.union(a) ?: a).let { d -> t.added?.fold(d) { x, o -> x.union(o.bounds) } ?: d }
                t.added = null
                if (onTop != null && t.key in visible) waiting += t.key
            }
        }
        if ((r.width + 1L) * (r.height + 1L) > tiles.size) { for (t in tiles.values) if (t.key.page == page && t.key.x in r.x0..r.x1 && t.key.y in r.y0..r.y1) mark(t) }
        else for (y in r.y0..r.y1) for (x in r.x0..r.x1) tiles[Key(page, x, y)]?.let(::mark)
        if (onTop != null) { fresh += Fresh(page, onTop, waiting); frame++; if (waiting.isEmpty()) settle() }
        else fresh.filter { it.page == page && content.objects(page)?.get(it.o.id) !== it.o }.let { gone -> fresh.removeAll(gone.toSet()); for (f in gone) onShown(f.o) }
        work()
    }

    private val waitingForAll = ArrayList<() -> Unit>()
    /** Runs [then] as soon as everything on the screen is up to date. */
    fun whenReady(then: () -> Unit) { waitingForAll += then; checkReady() }
    private fun checkReady() { if (waitingForAll.isNotEmpty() && visible.all { k -> tiles[k]?.isReady != false }) { val all = waitingForAll.toList(); waitingForAll.clear(); all.forEach { it() } } }

    private fun settle() {
        val done = fresh.filter { it.waitFor.isEmpty() }
        if (done.isEmpty()) return
        fresh.removeAll(done.toSet()); frame++
        for (f in done) onShown(f.o)
    }

    private fun work() {
        while (running < workerCount) {
            val t = wanted.asSequence().mapNotNull(tiles::get).firstOrNull { !it.running && !it.isReady && content.objects(it.key.page) != null } ?: return
            start(t)
        }
    }

    private fun start(t: Tile) {
        val objects = content.objects(t.key.page)!!; val page = content.page(t.key.page)
        val all = area(t.key)
        val before = t.image; val dirty = t.dirty; val added = t.added
        val whole = before == null || (dirty != null && dirty.contains(all))
        val list = when { whole -> objects.near(all); dirty != null -> objects.near(dirty); else -> added!! }.filterNot(content::isHidden)
        val target = spare.firstOrNull()?.takeIf { tick - it.first > 3 }?.let { spare.removeFirst().second } ?: ImageBitmap(SIZE, SIZE)
        t.running = true; t.dirty = null; t.added = null; running++
        val s = scale; val simple = if (coarse > 0 && objects.shownCount > 700) coarse else 0f; t.coarse = simple > 0 || t.coarse && !whole
        scope.launch {
            try {
                val screen = withContext(workers) { paint(target, t.key, s, page, if (whole) null else before, if (whole) null else dirty, whole || dirty != null, list, simple); target.forScreen() }
                if (tiles[t.key] === t) {
                    recycle(t.image); t.image = target; t.screen = screen
                    if (t.dirty == null && t.added == null) for (f in fresh) f.waitFor.remove(t.key)
                    settle()
                    if (old.isNotEmpty() && visible.all { tiles[it]?.image != null }) { old.values.forEach { recycle(it.image) }; old = HashMap() }
                    frame++
                } else recycle(target)
            } catch (e: Exception) { onError(e) } finally { t.running = false; running--; work(); checkReady() }
        }
    }

    /** On a background thread. */
    private fun paint(target: ImageBitmap, k: Key, s: Double, page: PageState?, before: ImageBitmap?, only: IntRect?, background: Boolean, list: List<ObjectState>, simple: Float) {
        val c = Canvas(target); val p = painter()
        if (before != null) c.drawImage(before, Offset.Zero, COPY)
        c.save()
        c.translate(-k.x * SIZE.toFloat(), -k.y * SIZE.toFloat())
        if (only != null) {
            // Whole pixels, so that nothing is mixed at the border of the repaired part.
            c.clipRect(floor(only.x0 * s).toFloat(), floor(only.y0 * s).toFloat(), ceil(only.x1 * s).toFloat(), ceil(only.y1 * s).toFloat())
        }
        c.scale(s.toFloat(), s.toFloat())
        val r = only ?: IntRect(floor(k.x * SIZE / s).toInt() - 1, floor(k.y * SIZE / s).toInt() - 1, ceil((k.x + 1) * SIZE / s).toInt() + 1, ceil((k.y + 1) * SIZE / s).toInt() + 1)
        if (background) p.background(c, r, page, s)
        val tolerance = (max(0.12f, simple) / s).toFloat().coerceAtLeast(0.5f)
        for (o in list) p.draw(c, o, s, tolerance)
        c.restore()
    }

    private fun recycle(i: ImageBitmap?) { if (i != null && spare.size < 24) spare += tick to i }

    /** Everything in this part of the page can be drawn. */
    fun isComplete(page: PageState, part: IntRect): Boolean { if (scale == 0.0) return false; val r = range(part); return (r.y0..r.y1).all { y -> (r.x0..r.x1).all { x -> tiles[Key(page.id, x, y)]?.screen != null } } }

    /** Draws what is ready. [x], [y]: where content (0, 0) of the page is, in whole pixels. Returns false when parts are missing. */
    fun draw(canvas: Canvas, page: PageState, part: IntRect, x: Float, y: Float, screenScale: Double): Boolean {
        var complete = true
        if (scale > 0.0) {
            val z = (screenScale / scale).toFloat()
            val r = range(part)
            if (old.isNotEmpty() && !(r.y0..r.y1).all { ty -> (r.x0..r.x1).all { tx -> tiles[Key(page.id, tx, ty)]?.screen != null } }) {
                val oz = (screenScale / oldScale).toFloat()
                for (t in old.values) if (t.key.page == page.id) t.screen?.let { place(canvas, it, t.key, x, y, oz) }
            }
            for (ty in r.y0..r.y1) for (tx in r.x0..r.x1) { val k = Key(page.id, tx, ty); val i = tiles[k]?.screen; if (i != null) place(canvas, i, k, x, y, z) else complete = false }
        }
        return complete
    }

    private fun place(canvas: Canvas, i: ImageBitmap, k: Key, x: Float, y: Float, z: Float) {
        if (z == 1f) canvas.drawImage(i, Offset(x + k.x * SIZE, y + k.y * SIZE), EXACT)
        else {
            // Neighbours meet on the same pixel, so no lines appear between them while zooming.
            val l = floor(x + k.x * SIZE * z).toInt(); val t = floor(y + k.y * SIZE * z).toInt()
            canvas.drawImageRect(i, IntOffset.Zero, IntSize(SIZE, SIZE), IntOffset(l, t), IntSize(floor(x + (k.x + 1) * SIZE * z).toInt() - l, floor(y + (k.y + 1) * SIZE * z).toInt() - t), SMOOTH)
        }
    }

    val isBusy get() = running > 0
    val tileCount get() = tiles.size

    companion object {
        const val SIZE = 512
        private const val EXTRA = 24
        private val COPY = Paint().apply { blendMode = BlendMode.Src }
        private val EXACT = Paint().apply { filterQuality = FilterQuality.None }
        private val SMOOTH = Paint().apply { filterQuality = FilterQuality.Low }
    }
}
