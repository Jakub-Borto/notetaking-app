package app.notetaking.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.*
import app.notetaking.domain.ink.InkOutline
import app.notetaking.domain.ink.StrokeBuffer

/** On the laptop the stroke under the mouse is drawn with the next frame. That is enough for a mouse (INK-7). */
private class FrameInk : LiveInk {
    var frame by mutableIntStateOf(0)
    val buffer = StrokeBuffer(); var color = 0; var scale = 1.0; var x = 0f; var y = 0f; var visible = false
    private val outline = InkOutline(); val sink = ComposePathSink()
    override fun begin(color: Int, scale: Double, x: Float, y: Float): StrokeBuffer { buffer.clear(); this.color = color; this.scale = scale; this.x = x; this.y = y; visible = true; return buffer }
    override fun clearGuess() = Unit
    override fun guess(x: Int, y: Int, width: Int) = Unit
    override fun show(eventNanos: Long) { sink.reset(); outline.build(buffer.x, buffer.y, buffer.width, buffer.size, 0, buffer.size, sink); frame++ }
    // The finished stroke is on the page in the same frame.
    override fun end(): Int { visible = false; frame++; return 0 }
    override fun cancel() { end() }
    override fun release(number: Int) = Unit
    override fun releaseNow(number: Int) = Unit
}

@Composable
actual fun PenLayer(c: NoteController, modifier: Modifier) {
    val live = remember(c) { FrameInk() }
    DisposableEffect(c) { c.live = live; onDispose { c.penCancel(); if (c.live === live) c.live = null } }
    Canvas(modifier.pointerInput(c) {
        awaitPointerEventScope {
            var button: PointerButton? = null
            while (true) {
                val e = awaitPointerEvent(); val m = e.changes.first()
                val at = m.position
                when (e.type) {
                    PointerEventType.Press -> if (button == null && (e.button == PointerButton.Primary || e.button == PointerButton.Secondary)) { button = e.button; c.penDown(at.x, at.y, -1f, button == PointerButton.Secondary, System.nanoTime()); m.consume() }
                    PointerEventType.Move -> if (button != null) { for (h in m.historical) c.penMove(h.position.x, h.position.y, -1f); c.penMove(at.x, at.y, -1f); c.penShow(System.nanoTime()); m.consume() }
                    PointerEventType.Release -> if (button != null && e.button == button) { button = null; c.penUp(); m.consume() }
                    PointerEventType.Scroll -> {
                        val d = m.scrollDelta; c.stopMoving()
                        if (e.keyboardModifiers.isCtrlPressed) c.zoomBy(Math.pow(1.15, -d.y.toDouble()).toFloat(), at.x, at.y)
                        else if (e.keyboardModifiers.isShiftPressed) c.panBy(-(d.x + d.y) * 60 * density, 0f) else c.panBy(-d.x * 60 * density, -d.y * 60 * density)
                    }
                }
            }
        }
    }) {
        live.frame
        if (live.visible) withTransform({ translate(live.x, live.y); scale(live.scale.toFloat(), live.scale.toFloat(), androidx.compose.ui.geometry.Offset.Zero) }) { drawPath(live.sink.path, Color(live.color)) }
    }
}
