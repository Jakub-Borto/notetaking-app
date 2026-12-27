package app.notetaking.ui.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.SurfaceView
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import app.notetaking.domain.ink.InkOutline
import app.notetaking.domain.ink.StrokeBuffer
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Draws the stroke under the pen straight into the buffer that is on screen, without waiting for a frame.
 *
 * It uses the same outline function as the finished ink, so nothing changes when the pen lifts. A finished stroke
 * stays here until [release], when the page below certainly shows it. Only small areas are redrawn, and always in one
 * step, so nothing can flicker. All buffers are created once and reused.
 *
 * Call everything on the UI thread. Drawing happens on the renderer's own thread.
 */
@SuppressLint("ViewConstructor")
class FrontInkView(context: Context, private val onDrawn: (eventNanos: Long) -> Unit = {}, private val onError: (Throwable) -> Unit) : SurfaceView(context) {
    /** One stroke on this layer. */
    private class Held {
        val points = StrokeBuffer()
        var color = 0
        var number = 0
        /** Its whole shape, made when a newer stroke begins. */
        val shape = AndroidPathSink(); var hasShape = false
        /** Every place it was ever drawn at, including predictions. */
        val area = Area()
    }

    /** Everything up to [painter] is shared between the two threads and only touched while holding [lock]. */
    private val lock = Any()
    private var active: Held? = null
    private val held = ArrayList<Held>()
    private val released = ArrayList<Held>()
    private val pool = ArrayDeque<Held>().apply { repeat(5) { add(Held()) } }
    private var newestEvent = 0L
    private val matrix = Matrix()
    private var matrixScale = 1f
    private val guessX = IntArray(MAX_GUESS); private val guessY = IntArray(MAX_GUESS); private val guessW = IntArray(MAX_GUESS)
    private var guesses = 0
    private var numbers = 0

    /** When drawing was last asked for and has not happened yet, or 0. */
    private val pending = AtomicLong(0)
    private val painter = Painter()
    private var renderer: CanvasFrontBufferedRenderer<Unit>? = null

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer = CanvasFrontBufferedRenderer(this, object : CanvasFrontBufferedRenderer.Callback<Unit> {
            override fun onDrawFrontBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, param: Unit) =
                try { painter.draw(canvas) } catch (e: Exception) { onError(e) }
            override fun onDrawMultiBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, params: Collection<Unit>) = Unit
        })
    }

    override fun onDetachedFromWindow() {
        // The library's own clear() is never used: after several calls in a row it stops showing new strokes.
        renderer?.release(true); renderer = null
        super.onDetachedFromWindow()
    }

    /** The buffer to add points to, in content units. [toView] turns content units into pixels of this view. */
    fun begin(color: Int, toView: Matrix, scale: Float): StrokeBuffer = synchronized(lock) {
        // Older strokes were drawn for another position of the page: they cannot stay.
        if (matrix != toView) { released += held; held.clear() }
        val h = pool.removeFirstOrNull() ?: Held()
        h.points.clear(); h.color = color; h.hasShape = false; h.area.clear(); h.number = ++numbers
        active = h; matrix.set(toView); matrixScale = scale; guesses = 0
        h.points
    }

    /** Forgets the predicted points. Call before adding new ones with [guess]. */
    fun clearGuess() = synchronized(lock) { guesses = 0 }

    fun guess(x: Int, y: Int, width: Int) = synchronized(lock) {
        if (guesses < MAX_GUESS) { guessX[guesses] = x; guessY[guesses] = y; guessW[guesses] = width; guesses++ }
    }

    fun show(eventNanos: Long) {
        synchronized(lock) { newestEvent = eventNanos }
        request()
    }

    /** One request at a time: it always draws the newest state. A request that got lost, for example while the app was in the background, is repeated. */
    private fun request() {
        val now = System.nanoTime(); val asked = pending.get()
        if (asked != 0L && now - asked < 50_000_000) return
        pending.set(now)
        renderer?.renderFrontBufferedLayer(Unit) ?: pending.set(0)
    }

    /** The pen was lifted. The stroke stays visible here. Returns the number for [release]. */
    fun end(): Int {
        val n = synchronized(lock) { guesses = 0; val h = active; if (h != null) held += h; active = null; h?.number ?: 0 }
        request()
        return n
    }

    /** The stroke turned out to be something else, such as a palm. */
    fun cancel() { synchronized(lock) { active?.let(released::add); active = null; guesses = 0 }; request() }

    /** The page below shows this stroke and all before it. Also possible while the next one is being drawn. */
    fun release(number: Int) {
        synchronized(lock) {
            var any = false
            while (held.isNotEmpty() && held[0].number <= number) { released += held.removeAt(0); any = true }
            if (!any) return
        }
        request()
    }

    /**
     * Kotlin code is slow the first time it runs. This draws an invisible stroke, so that the first real one is fast.
     */
    fun warmUp() {
        if (isBusy || width == 0) return
        val m = Matrix().apply { setScale(.05f, .05f) }
        val b = begin(Color.TRANSPARENT, m, .05f)
        for (i in 0 until 400) { b.add(i * 40f, 2000f + (i % 20) * 60f, 40f + i % 30); clearGuess(); guess((i + 1) * 40, 2000, 40); show(System.nanoTime()) }
        release(end())
    }

    val isBusy get() = synchronized(lock) { active != null }

    /** Lives on the renderer's thread. */
    private inner class Painter {
        private val outline = InkOutline(1 shl 14)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        /** The stroke that is drawn piece by piece: finished pieces of [PIECE] points each, and the open [end]. */
        private var current: Held? = null
        private val pieces = ArrayList<AndroidPathSink>().apply { repeat(256) { add(AndroidPathSink()) } }
        private var pieceCount = 0
        private val end = AndroidPathSink()
        private val tx = IntArray(PIECE * 2 + MAX_GUESS); private val ty = IntArray(tx.size); private val tw = IntArray(tx.size)
        private var drawnPoints = 0
        /** The area that the open end covered the last time and covers now. */
        private val last = Area(); private val now = Area(); private val dirty = Area()

        fun draw(canvas: Canvas) = synchronized(lock) {
            pending.set(0)
            val h = active ?: current?.takeIf { it in held } ?: held.lastOrNull()
            if (h !== current) begin(h)
            dirty.clear()
            if (h != null && h.points.size > 0) update(h)
            // Released strokes disappear in the same step in which everything else at that place is drawn again.
            for (r in released) if (!r.area.isEmpty) paintArea(canvas, r.area)
            pool += released; released.clear()
            if (!dirty.isEmpty) paintArea(canvas, dirty)
            if (active != null) onDrawn(newestEvent)
        }

        private fun begin(h: Held?) {
            // The stroke before is fixed now and becomes one shape.
            for (o in held) if (o !== h && !o.hasShape) { o.shape.reset(); val p = o.points; outline.build(p.x, p.y, p.width, p.size, 0, p.size, o.shape); o.hasShape = true }
            current = h; pieceCount = 0; drawnPoints = 0; last.clear()
        }

        private fun update(h: Held) {
            val stroke = h.points; val n = stroke.size
            while ((pieceCount + 1) * PIECE < n - 1) {
                if (pieceCount == pieces.size) pieces += AndroidPathSink()
                val p = pieces[pieceCount]; p.reset()
                outline.build(stroke.x, stroke.y, stroke.width, n, pieceCount * PIECE, (pieceCount + 1) * PIECE, p)
                pieceCount++
            }
            // The open end: the newest points plus the predicted ones.
            val from = pieceCount * PIECE; val keep = max(0, from - 1); val real = n - keep
            System.arraycopy(stroke.x, keep, tx, 0, real); System.arraycopy(stroke.y, keep, ty, 0, real); System.arraycopy(stroke.width, keep, tw, 0, real)
            System.arraycopy(guessX, 0, tx, real, guesses); System.arraycopy(guessY, 0, ty, real, guesses); System.arraycopy(guessW, 0, tw, real, guesses)
            val total = real + guesses
            end.reset()
            outline.build(tx, ty, tw, total, from - keep, total, end)
            // Everything that changed since the last time, including the old prediction.
            now.clear()
            for (i in max(0, min(drawnPoints, n) - 2 - keep) until total) {
                corner[0] = tx[i].toFloat(); corner[1] = ty[i].toFloat(); matrix.mapPoints(corner)
                val r = tw[i] * matrixScale / 2 + 3
                now.add(corner[0] - r, corner[1] - r, corner[0] + r, corner[1] + r)
            }
            dirty.set(last); dirty.add(now); last.set(now); h.area.add(now)
            drawnPoints = n
        }
        private val corner = FloatArray(2)

        // Small pictures for the changed area. The graphics chip draws edges more roughly than the finished page has
        // them, which would be visible when the pen lifts. Drawn this way, both are equal to the pixel.
        private val tiles = Array(TILES) { Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888) }
        private val tileCanvas = Array(TILES) { Canvas(tiles[it]) }
        private var nextTile = 0
        private val source = Rect(); private val target = Rect()
        private val replace = Paint().apply { blendMode = BlendMode.SRC }

        private fun paintArea(canvas: Canvas, a: Area) {
            val left = floor(a.left).toInt().coerceAtLeast(0); val top = floor(a.top).toInt().coerceAtLeast(0)
            val right = ceil(a.right).toInt().coerceAtMost(width); val bottom = ceil(a.bottom).toInt().coerceAtMost(height)
            if (right <= left || bottom <= top) return
            val across = (right - left + TILE - 1) / TILE; val down = (bottom - top + TILE - 1) / TILE
            if (across * down > TILES / 2) {
                canvas.save()
                canvas.clipRect(left, top, right, bottom)
                canvas.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)
                paintInk(canvas)
                canvas.restore()
                return
            }
            for (row in 0 until down) for (column in 0 until across) {
                val x = left + column * TILE; val y = top + row * TILE
                val w = min(TILE, right - x); val h = min(TILE, bottom - y)
                val c = tileCanvas[nextTile]
                c.save()
                c.clipRect(0, 0, w, h)
                c.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)
                c.translate(-x.toFloat(), -y.toFloat())
                paintInk(c)
                c.restore()
                source.set(0, 0, w, h); target.set(x, y, x + w, y + h)
                canvas.drawBitmap(tiles[nextTile], source, target, replace)
                nextTile = (nextTile + 1) % TILES
            }
        }

        private fun paintInk(c: Canvas) {
            c.concat(matrix)
            for (i in 0 until held.size) { val h = held[i]; if (h !== current) { paint.color = h.color; c.drawPath(h.shape.path, paint) } }
            val h = current ?: return
            if (h !== active && h !in held) return
            paint.color = h.color
            for (i in 0 until pieceCount) c.drawPath(pieces[i].path, paint)
            c.drawPath(end.path, paint)
        }
    }

    /** A box that knows when it is empty. Android's RectF treats an empty box as the point (0, 0). */
    private class Area {
        var left = 0f; var top = 0f; var right = 0f; var bottom = 0f
        init { clear() }
        val isEmpty get() = right < left
        fun clear() { left = Float.MAX_VALUE; top = Float.MAX_VALUE; right = -Float.MAX_VALUE; bottom = -Float.MAX_VALUE }
        fun set(o: Area) { left = o.left; top = o.top; right = o.right; bottom = o.bottom }
        fun add(o: Area) = add(o.left, o.top, o.right, o.bottom)
        fun add(l: Float, t: Float, r: Float, b: Float) { left = min(left, l); top = min(top, t); right = max(right, r); bottom = max(bottom, b) }
    }

    private companion object { const val PIECE = 48; const val MAX_GUESS = 24; const val TILE = 256; const val TILES = 16 }
}
