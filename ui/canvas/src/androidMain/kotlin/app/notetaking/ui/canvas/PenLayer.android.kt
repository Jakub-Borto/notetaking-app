package app.notetaking.ui.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.input.motionprediction.MotionEventPredictor
import app.notetaking.domain.ink.StrokeBuffer
import kotlin.math.abs
import kotlin.math.hypot

/** Receives how long it took from the pen event to the screen, for the pen test. */
val LocalPenTiming = staticCompositionLocalOf<(Float) -> Unit> { {} }
/** Errors on the drawing thread. */
val LocalPenErrors = staticCompositionLocalOf<(Throwable) -> Unit> { { throw it } }

@Composable
actual fun PenLayer(c: NoteController, modifier: Modifier) {
    val timing = LocalPenTiming.current; val errors = LocalPenErrors.current
    AndroidView({ PenView(it, timing, errors) }, modifier, update = { it.controller = c }, onRelease = { it.release() })
    DisposableEffect(c) { onDispose { c.penCancel() } }
}

/**
 * Turns touch events into what the controller understands. The pen draws, one finger scrolls, two fingers zoom,
 * and while the pen is near the screen fingers and palms do nothing (INK-6).
 */
@SuppressLint("ViewConstructor")
private class PenView(context: Context, timing: (Float) -> Unit, errors: (Throwable) -> Unit) : FrameLayout(context), LiveInk {
    private val front = FrontInkView(context, { timing((System.nanoTime() - it) / 1e6f) }, errors)
    private val predictor by lazy { MotionEventPredictor.newInstance(this) }
    private val matrix = Matrix()
    var controller: NoteController? = null
        set(v) { if (field !== v) { field?.let { if (it.live === this) it.live = null }; field = v; v?.live = this } }

    init { addView(front, LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
    fun release() { controller = null }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); postDelayed({ front.warmUp() }, 250) }

    // ---- live ink

    override fun begin(color: Int, scale: Double, x: Float, y: Float): StrokeBuffer { matrix.setScale(scale.toFloat(), scale.toFloat()); matrix.postTranslate(x, y); return front.begin(color, matrix, scale.toFloat()) }
    override fun clearGuess() = front.clearGuess()
    override fun guess(x: Int, y: Int, width: Int) = front.guess(x, y, width)
    override fun show(eventNanos: Long) = front.show(eventNanos)
    override fun end() = front.end()
    override fun cancel() = front.cancel()
    override fun releaseNow(number: Int) = front.release(number)
    /**
     * A frame that is drawn is not on the screen yet: it still waits for the graphics chip and for the display, which
     * takes one to three more frames. Letting go earlier made strokes disappear for a moment. Both layers show exactly
     * the same, so waiting longer is invisible.
     */
    override fun release(number: Int) {
        viewTreeObserver.registerFrameCommitCallback { post { postDelayed({ front.release(number) }, 60) } }
        rootView.invalidate()
    }

    // ---- input

    private var pen = -1
    private var button = false

    override fun onInterceptTouchEvent(e: MotionEvent) = true

    /** Samsung sends numbers of its own while the S Pen button is held: 211 down, 212 up, 213 move, 214 cancel. */
    private fun action(e: MotionEvent) = when (e.actionMasked) { 211 -> MotionEvent.ACTION_DOWN; 212 -> MotionEvent.ACTION_UP; 213 -> MotionEvent.ACTION_MOVE; 214 -> MotionEvent.ACTION_CANCEL; else -> e.actionMasked }
    private fun isPen(e: MotionEvent, i: Int) = when (e.getToolType(i)) { MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER, MotionEvent.TOOL_TYPE_MOUSE -> true; else -> false }
    private fun buttonHeld(e: MotionEvent, i: Int) = e.actionMasked in 211..213 || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER ||
        e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY) != 0
    private fun pressure(e: MotionEvent, i: Int, p: Float) = if (e.getToolType(i) == MotionEvent.TOOL_TYPE_MOUSE) -1f else p

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val c = controller ?: return false
        val a = action(e); val i = e.actionIndex.coerceAtMost(e.pointerCount - 1)
        if (pen < 0 && !(isPen(e, i) && (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN))) { if (!isPen(e, 0)) fingers(e, c); return true }
        c.penSeenAt = e.eventTime
        if (e.actionMasked < 200) predictor.record(e)
        when (a) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> if (pen < 0) {
                requestUnbufferedDispatch(e); endFingers()
                pen = e.getPointerId(i); button = buttonHeld(e, i)
                c.penDown(e.getX(i), e.getY(i), pressure(e, i, e.getPressure(i)), button, e.eventTimeNanos)
            }
            MotionEvent.ACTION_MOVE -> move(e, c)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(i) == pen) {
                if (e.flags and MotionEvent.FLAG_CANCELED != 0) c.penCancel() else { c.penMove(e.getX(i), e.getY(i), if (c.isErasing) -1f else pressure(e, i, lastPressure)); c.penUp() }
                pen = -1
            }
            MotionEvent.ACTION_CANCEL -> { c.penCancel(); pen = -1 }
        }
        return true
    }

    private var lastPressure = 0.3f

    private fun move(e: MotionEvent, c: NoteController) {
        val i = e.findPointerIndex(pen); if (i < 0) return
        // Pressing the button in the middle of a line ends the line and erases from there. Letting go does nothing yet:
        // it stays the eraser until the pen has also left the screen (INK-5).
        if (!button && buttonHeld(e, i)) {
            c.penUp(); button = true
            c.penDown(e.getX(i), e.getY(i), pressure(e, i, e.getPressure(i)), true, e.eventTimeNanos); return
        }
        for (h in 0 until e.historySize) c.penMove(e.getHistoricalX(i, h), e.getHistoricalY(i, h), pressure(e, i, e.getHistoricalPressure(i, h)))
        lastPressure = e.getPressure(i)
        c.penMove(e.getX(i), e.getY(i), pressure(e, i, lastPressure))
        c.clearGuess()
        if (!button && e.actionMasked < 200) predictor.predict()?.let { g ->
            val k = g.findPointerIndex(pen)
            if (k >= 0) { for (h in 0 until g.historySize) c.penGuess(g.getHistoricalX(k, h), g.getHistoricalY(k, h)); c.penGuess(g.getX(k), g.getY(k)) }
            g.recycle()
        }
        c.penShow(e.eventTimeNanos)
    }

    private var count = 0; private var fx = 0f; private var fy = 0f; private var spread = 0f
    private var startedAtEnd = false; private var way = 0f; private var downTime = 0L
    private var speed: VelocityTracker? = null
    private fun endFingers() { count = 0; speed?.recycle(); speed = null; removeCallbacks(hold) }

    /** One finger that stays where it is offers to paste there (OBJ-9). A resting hand covers more than a fingertip. */
    private val hold = Runnable {
        val c = controller ?: return@Runnable
        if (count == 1 && pen < 0 && android.os.SystemClock.uptimeMillis() - c.penSeenAt > 1000 && widest < PALM * resources.displayMetrics.xdpi / 25.4f) { c.fingerHold(fx, fy); if (c.holdAt != null) performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
    }
    private var widest = 0f

    private fun fingers(e: MotionEvent, c: NoteController) {
        // A palm that lands just before or after the pen must not move the page.
        if (e.eventTime - c.penSeenAt < 300) { endFingers(); return }
        val lifted = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
        var x = 0f; var y = 0f; var n = 0
        for (i in 0 until e.pointerCount) if (i != lifted) { x += e.getX(i); y += e.getY(i); n++ }
        if (n == 0) return
        x /= n; y /= n
        var s = 0f
        for (i in 0 until e.pointerCount) if (i != lifted) s += hypot(e.getX(i) - x, e.getY(i) - y) / n
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { c.holdAt = null; widest = 0f; removeCallbacks(hold); postDelayed(hold, android.view.ViewConfiguration.getLongPressTimeout() + 100L); way = 0f; downTime = e.eventTime; startedAtEnd = c.isAtEnd; c.stopMoving(); speed = VelocityTracker.obtain() }
            MotionEvent.ACTION_MOVE -> if (n == count) {
                if (n > 1 && spread > 20 && s > 20) c.zoomBy(s / spread, x, y)
                val past = c.panBy(x - fx, y - fy)
                if (n == 1 && startedAtEnd && (past > 0 || c.pull > 0)) c.pullBy(if (past > 0) past else fy - y)
                way += hypot(x - fx, y - fy)
                if (n > 1 || way > 12 * resources.displayMetrics.density) { removeCallbacks(hold); c.holdAt = null }
            }
            MotionEvent.ACTION_UP -> {
                // A quick flick is scrolling. Only a calm pull adds a page.
                val calm = speed?.let { v -> v.addMovement(e); v.computeCurrentVelocity(1000); abs(v.yVelocity) < 700 * resources.displayMetrics.density } == true
                c.endPull(calm); if (count == 1 && way < 12 * resources.displayMetrics.density && e.eventTime - downTime < 400) c.press(x, y)
                speed?.let { v -> v.addMovement(e); v.computeCurrentVelocity(1000); if (count == 1 && hypot(v.xVelocity, v.yVelocity) > 200) c.fling(v.xVelocity, v.yVelocity) }; endFingers(); return }
            MotionEvent.ACTION_CANCEL -> { c.endPull(false); endFingers(); return }
        }
        speed?.addMovement(e); if (n > 1) removeCallbacks(hold); widest = maxOf(widest, e.touchMajor)
        count = n; fx = x; fy = y; spread = s
    }

    private companion object { /** Millimeters. A fingertip is about 10 wide. */ const val PALM = 20f }
}
