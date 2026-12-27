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
 * It uses the same outline function as the finished ink, so nothing changes when the pen lifts. Only the end of
 * the stroke is redrawn each time. All buffers are created once and reused.
 *
 * Call everything on the UI thread. Drawing happens on the renderer's own thread.
 */
@SuppressLint("ViewConstructor")
class FrontInkView(context: Context, private val onDrawn: (eventNanos: Long) -> Unit = {}, private val onError: (Throwable) -> Unit) : SurfaceView(context) {
    /** Shared between the two threads and only touched while holding [lock]. */
    private val lock = Any()
    private var active: StrokeBuffer? = null
    private var color = 0
    private var newestEvent = 0L
    private val matrix = Matrix()
    private var matrixScale = 1f
    private var strokeNumber = 0
    private val guessX = IntArray(MAX_GUESS); private val guessY = IntArray(MAX_GUESS); private val guessW = IntArray(MAX_GUESS)
    private var guesses = 0

    /** Finished strokes that are still on this layer because the page below has not drawn them yet. */
    private val waiting = ArrayList<StrokeBuffer>()
    private val waitingColors = ArrayList<Int>()

    /** Two pens' worth of buffers would do; four allow very fast writing. */
    private val pool = ArrayDeque<StrokeBuffer>().apply { repeat(4) { add(StrokeBuffer()) } }
    /** When drawing was last asked for and has not happened yet, or 0. */
    private val pending = AtomicLong(0)
    /** The whole layer has to be emptied before anything else is drawn. */
    private var wipe = false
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
        renderer?.release(true); renderer = null
        super.onDetachedFromWindow()
    }

    /** The buffer to add points to, in content units. [toView] turns content units into pixels of this view. */
    fun begin(color: Int, toView: Matrix, scale: Float): StrokeBuffer {
        val buffer = pool.removeFirstOrNull() ?: StrokeBuffer()
        buffer.clear()
        synchronized(lock) { active = buffer; this.color = color; matrix.set(toView); matrixScale = scale; guesses = 0; strokeNumber++ }
        return buffer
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

    /** The pen was lifted. The stroke stays visible here until [clear]. */
    fun end() {
        synchronized(lock) {
            guesses = 0
            active?.let { waiting += it; waitingColors += color }
            active = null
        }
        request()
    }

    /** The stroke turned out to be something else, such as a palm. */
    fun cancel() {
        synchronized(lock) { active?.let(pool::addLast); active = null; guesses = 0; wipe = true; strokeNumber++ }
        request()
    }

    /**
     * The page below now shows everything that was written. The layer is emptied by drawing on it. The library's own
     * clear() must not be used: after several calls in a row it stops showing new strokes.
     */
    fun clear() {
        synchronized(lock) {
            if (active != null || waiting.isEmpty()) return
            waiting.forEach(pool::addLast); waiting.clear(); waitingColors.clear(); wipe = true; strokeNumber++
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
        end()
        postDelayed({ if (!isBusy) clear() }, 120)
    }

    val isBusy get() = synchronized(lock) { active != null }

    /** Lives on the renderer's thread. */
    private inner class Painter {
        private val outline = InkOutline(1 shl 14)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        /** Finished pieces of the current stroke, [PIECE] points each. */
        private val pieces = ArrayList<AndroidPathSink>().apply { repeat(256) { add(AndroidPathSink()) } }
        private var pieceCount = 0
        private val end = AndroidPathSink()
        private val tx = IntArray(PIECE * 2 + MAX_GUESS); private val ty = IntArray(tx.size); private val tw = IntArray(tx.size)
        private var number = -1
        private var drawnPoints = 0
        /** The area that the open end covered the last time and covers now. */
        private val last = Area(); private val now = Area(); private val dirty = Area()
        private val old = ArrayList<AndroidPathSink>()
        private var oldCount = 0

        fun draw(canvas: Canvas) {
            synchronized(lock) {
                pending.set(0)
                if (wipe) {
                    wipe = false
                    canvas.drawColor(Color.TRANSPARENT, BlendMode.CLEAR)
                    last.clear()
                    // After a cancelled stroke, earlier ones may still be waiting here.
                    if (waiting.isNotEmpty()) { start(all = true); canvas.save(); canvas.concat(matrix); for (i in 0 until oldCount) { paint.color = waitingColors[i]; canvas.drawPath(old[i].path, paint) }; canvas.restore() }
                    number = -1
                }
                val stroke = active ?: waiting.lastOrNull() ?: return
                paint.color = if (active != null) color else waitingColors.last()
                if (number != strokeNumber) start()
                val n = stroke.size
                if (n == 0) return
                val event = newestEvent

                while ((pieceCount + 1) * PIECE < n - 1) {
                    if (pieceCount == pieces.size) pieces += AndroidPathSink()
                    val p = pieces[pieceCount]; p.reset()
                    outline.build(stroke.x, stroke.y, stroke.width, n, pieceCount * PIECE, (pieceCount + 1) * PIECE, p)
                    pieceCount++
                }
                // The open end: the newest points plus the predicted ones.
                val from = pieceCount * PIECE
                val keep = max(0, from - 1)
                val real = n - keep
                System.arraycopy(stroke.x, keep, tx, 0, real); System.arraycopy(stroke.y, keep, ty, 0, real); System.arraycopy(stroke.width, keep, tw, 0, real)
                System.arraycopy(guessX, 0, tx, real, guesses); System.arraycopy(guessY, 0, ty, real, guesses); System.arraycopy(guessW, 0, tw, real, guesses)
                val total = real + guesses
                end.reset()
                outline.build(tx, ty, tw, total, from - keep, total, end)

                // Everything that changed since the last time, including the old prediction.
                now.clear()
                include(max(0, min(drawnPoints, n) - 2 - keep), total)
                dirty.set(last); dirty.add(now); last.set(now)
                drawnPoints = n

                paintArea(canvas, floor(dirty.left).toInt(), floor(dirty.top).toInt(), ceil(dirty.right).toInt(), ceil(dirty.bottom).toInt())
                if (active != null) onDrawn(event)
            }
        }

        // Small pictures for the changed area. The graphics chip draws edges more roughly than the finished page has
        // them, which would be visible when the pen lifts. Drawn this way, both are equal to the pixel.
        private val tiles = Array(TILES) { Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888) }
        private val tileCanvas = Array(TILES) { Canvas(tiles[it]) }
        private var nextTile = 0
        private val source = Rect(); private val target = Rect()
        private val replace = Paint().apply { blendMode = BlendMode.SRC }

        private fun paintArea(canvas: Canvas, left: Int, top: Int, right: Int, bottom: Int) {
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
            val current = paint.color
            for (i in 0 until min(oldCount, waitingColors.size)) { paint.color = waitingColors[i]; c.drawPath(old[i].path, paint) }
            paint.color = current
            for (i in 0 until pieceCount) c.drawPath(pieces[i].path, paint)
            c.drawPath(end.path, paint)
        }

        private val corner = FloatArray(2)
        private fun include(from: Int, to: Int) {
            for (i in from until to) {
                corner[0] = tx[i].toFloat(); corner[1] = ty[i].toFloat()
                matrix.mapPoints(corner)
                val r = tw[i] * matrixScale / 2 + 3
                now.add(corner[0] - r, corner[1] - r, corner[0] + r, corner[1] + r)
            }
        }

        /** A new stroke begins: earlier ones that are still on this layer become fixed shapes. */
        private fun start(all: Boolean = false) {
            number = strokeNumber
            val finished = if (active != null || all) waiting.size else waiting.size - 1
            oldCount = max(0, finished)
            for (i in 0 until oldCount) {
                if (i == old.size) old += AndroidPathSink()
                old[i].reset()
                val s = waiting[i]
                outline.build(s.x, s.y, s.width, s.size, 0, s.size, old[i])
            }
            pieceCount = 0; drawnPoints = 0; last.clear()
        }
    }

    /** A box that knows when it is empty. Android's RectF treats an empty box as the point (0, 0). */
    private class Area {
        var left = 0f; var top = 0f; var right = 0f; var bottom = 0f
        init { clear() }
        fun clear() { left = Float.MAX_VALUE; top = Float.MAX_VALUE; right = -Float.MAX_VALUE; bottom = -Float.MAX_VALUE }
        fun set(o: Area) { left = o.left; top = o.top; right = o.right; bottom = o.bottom }
        fun add(o: Area) = add(o.left, o.top, o.right, o.bottom)
        fun add(l: Float, t: Float, r: Float, b: Float) { left = min(left, l); top = min(top, t); right = max(right, r); bottom = max(bottom, b) }
    }

    private companion object { const val PIECE = 48; const val MAX_GUESS = 24; const val TILE = 256; const val TILES = 12 }
}
