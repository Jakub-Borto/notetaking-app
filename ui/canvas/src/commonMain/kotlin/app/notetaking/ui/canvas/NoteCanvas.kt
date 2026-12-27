package app.notetaking.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.notetaking.ui.design.Colors

/** Reads the pen, fingers and mouse, and shows the stroke under the pen. */
@Composable
expect fun PenLayer(c: NoteController, modifier: Modifier)

/** All pages of a note. [overlay] is placed above the pages and gets touches first. */
@Composable
fun NoteCanvas(c: NoteController, modifier: Modifier = Modifier, overlay: @Composable BoxScope.() -> Unit = {}) {
    c.density = LocalDensity.current.density
    val painter = remember(c) { ObjectPainter(c.pictures, c.texts) }
    Box(modifier.clipToBounds().onSizeChanged { c.setSize(it.width, it.height) }.hovering(c)) {
        Canvas(Modifier.fillMaxSize()) { pages(c, painter) }
        PenLayer(c, Modifier.fillMaxSize())
        overlay()
    }
}

/** Follows the pen or mouse while it does not touch, for the eraser circle and for recognizing palms. */
private fun Modifier.hovering(c: NoteController) = pointerInput(c) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial); val p = e.changes.first()
            if (p.type == PointerType.Touch) continue
            c.penSeenAt = p.uptimeMillis
            when (e.type) {
                PointerEventType.Enter, PointerEventType.Move -> if (!p.pressed) c.hover(p.position.x, p.position.y, p.type != PointerType.Mouse && e.buttons.areAnyPressed)
                PointerEventType.Exit -> c.hoverEnd()
            }
        }
    }
}

private fun DrawScope.pages(c: NoteController, painter: ObjectPainter) {
    drawRect(Colors.Desk)
    c.tiles.frame // every finished tile draws the screen again
    val scale = c.view.scale
    if (scale == 0.0) return
    for (p in c.visiblePages()) {
        val part = c.visiblePart(p) ?: continue
        val x = c.originX(p); val y = c.originY(p); val r = p.page.rect
        val left = x + (r.x0 * scale).toFloat(); val top = y + (r.y0 * scale).toFloat(); val right = x + (r.x1 * scale).toFloat(); val bottom = y + (r.y1 * scale).toFloat()
        drawRect(Colors.Page, Offset(left, top), androidx.compose.ui.geometry.Size(right - left, bottom - top))
        drawIntoCanvas { canvas ->
            canvas.save(); canvas.clipRect(left, top, right, bottom)
            c.tiles.draw(canvas, p.page, part, x, y, scale)
            for (f in c.tiles.fresh) if (f.page == p.page.id) {
                canvas.save(); canvas.translate(x, y); canvas.scale(scale.toFloat(), scale.toFloat())
                painter.draw(canvas, f.o, scale, (0.12 / scale).toFloat().coerceAtLeast(.5f))
                canvas.restore()
            }
            canvas.restore()
        }
    }
    c.eraserAt?.let { (x, y) ->
        val r = (c.eraserSize / 2 * scale).toFloat()
        drawCircle(Color(0x33A9B2C3), r, Offset(x, y)); drawCircle(Color(0xFF56607A), r, Offset(x, y), style = Stroke(1.5.dp.toPx()))
    }
}
