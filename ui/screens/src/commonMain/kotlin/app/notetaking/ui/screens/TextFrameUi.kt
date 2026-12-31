package app.notetaking.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import app.notetaking.domain.edit.Snap
import app.notetaking.domain.edit.TextFrame
import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.Change
import app.notetaking.domain.model.PageType
import app.notetaking.domain.model.objectDraft
import app.notetaking.ui.design.Colors
import kotlin.math.max
import kotlin.math.roundToInt

/** Sizes on the paper, in hundredths of a millimeter: they are zoomed with the page. */
private const val DOT = 170; private const val GRIP = 400; private const val GRIP_BELOW = 950
/** How far the frame reaches above and below the box, for what is placed next to it. */
const val FRAME_ABOVE = DOT + 60; const val FRAME_BELOW = GRIP_BELOW + GRIP + 60

/** Changes the open text box while its frame is dragged (TXT-5). [sides]: see [TextFrame], "" moves it. */
private class FrameDrag(private val m: AppModel, private val tab: NoteTab, private val e: TextEditing, private val sides: String) {
    private val c = tab.controller; private val page = c.page(e.page); private val first = Triple(e.box, e.tall, e.transform); private val was = e.transform
    private val box = e.box.copy(y1 = e.box.y0 + e.shown); private val straight = was.b == 0.0 && was.c == 0.0 && was.a > 0 && was.d > 0; private var dx = 0.0; private var dy = 0.0
    private fun needed(w: Int) = m.texts?.height(e.text, w) ?: box.height
    init { c.select.forgetTargets() }

    fun by(x: Float, y: Float) {
        dx += x; dy += y; val p = page ?: return; val near = 8 * c.density / c.view.scale; val b = was.bounds(box); val targets = if (c.snapping && straight) c.select.targets(p.id, setOf(e.id)) else null
        c.select.guidePage = p.id
        if (sides.isEmpty()) {
            var px = was.a * dx + was.c * dy; var py = was.b * dx + was.d * dy
            val n = targets?.let { Snap.box(b.x0 + px, b.y0 + py, b.x1 + px, b.y1 + py, it, near) }; px += n?.dx ?: 0.0; py += n?.dy ?: 0.0; c.select.guides = n?.guides.orEmpty()
            // Whole units, so that the box stays exactly as large as it is.
            val (ix, iy) = TextFrame.keep(b, p.rect, px, py, p.type == PageType.Endless).let { (kx, ky) -> kx.roundToInt() to ky.roundToInt() }
            if (e.exists || was != Affine.IDENTITY) e.transform = was.then(Affine.move(ix.toDouble(), iy.toDouble())) else { e.box = IntRect(box.x0 + ix, box.y0 + iy, box.x1 + ix, box.y1 + iy) }
            return
        }
        var ux = dx; var uy = dy
        if (targets != null) {
            val x0 = b.x0 + if ('w' in sides) dx * was.a else 0.0; val x1 = b.x1 + if ('e' in sides) dx * was.a else 0.0; val y0 = b.y0 + if ('n' in sides) dy * was.d else 0.0; val y1 = b.y1 + if ('s' in sides) dy * was.d else 0.0
            val n = Snap.box(x0, y0, x1, y1, targets, near, if ('w' in sides) doubleArrayOf(x0) else if ('e' in sides) doubleArrayOf(x1) else doubleArrayOf(), if ('n' in sides) doubleArrayOf(y0) else if ('s' in sides) doubleArrayOf(y1) else doubleArrayOf())
            ux += n.dx / was.a; uy += n.dy / was.d; c.select.guides = n.guides
        }
        val limit = if (straight) was.inverse().bounds(p.rect).let { if (p.type == PageType.Endless) it.copy(y1 = Int.MAX_VALUE / 2) else it } else null
        val s = TextFrame.resize(box, first.second, sides, ux.roundToInt(), uy.roundToInt(), limit, ::needed); e.box = s.box; e.tall = s.tall
    }
    private fun over() { c.select.guides = emptyList(); c.select.guidePage = null; c.select.forgetTargets() }
    fun cancel() { over(); e.box = first.first; e.tall = first.second; e.transform = first.third }

    /** What was typed is one step for undo, and the new place or size is another one. */
    fun end() {
        over(); if (Triple(e.box, e.tall, e.transform) == first) return
        saveText(m, tab, e); val p = c.page(e.page) ?: return; val o = tab.note.objects(e.page)?.get(e.id) ?: return
        e.box = e.box.copy(y1 = e.box.y0 + max(needed(e.box.width), e.tall))
        val drafts = listOfNotNull(if (o.box != e.box) objectDraft(o, Change.ObjectShape(box = e.box, pageRect = p.rectOp)) else null, if (o.transform != e.transform) objectDraft(o, Change.ObjectMove(e.transform, p.rectOp)) else null)
        if (drafts.isEmpty()) return
        tab.note.edit(c.preparePage(p, e.transform.bounds(e.box).y1) + drafts); e.firstSave = true
    }
}

/** Follows one finger, pen or mouse from the frame on. It looks at a press before the text does, and leaves everything else to it. */
private fun Modifier.dragsFrame(key: Any, at: (Offset) -> String?, start: (String) -> FrameDrag) = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture
        val sides = at(down.position) ?: return@awaitEachGesture; down.consume(); val drag = start(sides); var done = false
        try {
            while (!done) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                val moved = change.positionChangeIgnoreConsumed(); if (moved != Offset.Zero) drag.by(moved.x, moved.y); done = change.changedToUpIgnoreConsumed(); change.consume()
            }
        } finally { if (done) drag.end() else drag.cancel() }
    }
}

/** A size and a place in page units, whatever the density is. The place does not count for the size of what is around it. */
private fun Modifier.units(x: Int, y: Int, w: Int, h: Int) = layout { m, _ -> val q = m.measure(Constraints.fixed(w, h)); layout(0, 0) { q.place(x, y) } }

/** The frame around the text that is typed: dots for the size, the edge and a handle below for moving. Inside, one pixel is one unit of the page. */
@Composable
fun TextFrameBox(m: AppModel, tab: NoteTab, e: TextEditing, field: @Composable () -> Unit) {
    val density = LocalDensity.current; val reach = with(density) { max(DOT * 2f, 20.dp.toPx()) }; val band = reach.roundToInt(); val w = e.box.width; val h = e.shown
    val start by rememberUpdatedState { sides: String -> FrameDrag(m, tab, e, sides) }; val at by rememberUpdatedState { o: Offset -> TextFrame.at((o.x - band).toDouble(), (o.y - band).toDouble(), e.box.width, e.shown, reach.toDouble()) }
    // Around the box and not inside, so that the frame can also be grabbed from outside.
    Box(Modifier.layout { q, c -> val p = q.measure(c); layout(p.width, p.height) { p.place(-band, -band) } }.testTag("text-frame").pointerHoverIcon(PointerIcon.Hand).dragsFrame(e.id, { at(it) }, { start(it) }).drawWithContent {
        drawContent()
        for ((_, x, y) in TextFrame.handles(e.box.width, e.shown)) { val o = Offset(x + band.toFloat(), y + band.toFloat()); drawCircle(Color.White, DOT.toFloat(), o); drawCircle(Colors.Handle, DOT - 50f, o) }
    }.layout { q, c -> val p = q.measure(c.offset(-2 * band, -2 * band)); layout(p.width + 2 * band, p.height + 2 * band) { p.place(band, band) } }) { field() }
    val half = with(density) { max(GRIP.toFloat(), 20.dp.toPx()) }.roundToInt()
    Box(Modifier.units(w / 2 - half, h + GRIP_BELOW - half, 2 * half, 2 * half).testTag("text-grip").semantics { contentDescription = "Move the text box" }.pointerHoverIcon(PointerIcon.Hand).dragsFrame(e.id, { "" }, { start(it) }).drawWithContent {
        val r = GRIP.toFloat(); drawCircle(Color.White, r); drawCircle(Colors.Handle, r - 50f); val a = r * .52f; val t = r * .2f; fun line(x0: Float, y0: Float, x1: Float, y1: Float) = drawLine(Color.White, center + Offset(x0, y0), center + Offset(x1, y1), 55f, StrokeCap.Round)
        line(-a, 0f, a, 0f); line(0f, -a, 0f, a)
        for (s in listOf(-1f, 1f)) { line(s * a, 0f, s * (a - t), -t); line(s * a, 0f, s * (a - t), t); line(0f, s * a, -t, s * (a - t)); line(0f, s * a, t, s * (a - t)) }
    })
}
