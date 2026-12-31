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

private val BLUR = androidx.compose.ui.graphics.Paint().apply { filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium }

/** Everything on top of a page that is not part of it: selection, guides, page breaks, things being placed. In page units. */
private fun extras(c: NoteController, painter: ObjectPainter, canvas: androidx.compose.ui.graphics.Canvas, p: PlacedPage, scale: Double) {
    val id = p.page.id; val s = c.select; val px = (1 / scale).toFloat() * c.density
    val line = androidx.compose.ui.graphics.Paint().apply { style = androidx.compose.ui.graphics.PaintingStyle.Stroke; isAntiAlias = true }
    fun stroke(color: Color, width: Float, vararg dash: Float) { line.color = color; line.strokeWidth = width * px; line.pathEffect = if (dash.isEmpty()) null else androidx.compose.ui.graphics.PathEffect.dashPathEffect(FloatArray(dash.size) { dash[it] * px }) }
    val tolerance = (0.12 / scale).toFloat().coerceAtLeast(.5f)
    fun lift(l: Lift, m: app.notetaking.domain.geometry.Affine) { canvas.save(); canvas.concat(m.toMatrix()); canvas.translate(l.area.x0.toFloat(), l.area.y0.toFloat()); val k = l.area.width.toFloat() / l.image.width; canvas.scale(k, k); canvas.drawImage(l.image, Offset.Zero, BLUR); canvas.restore() }
    s.lift?.let { if (it.page == id) lift(it, s.live) }
    s.dropped?.let { (l, m) -> if (l.page == id) lift(l, m) }
    s.reshaped?.let { if (it.page == id) painter.draw(canvas, it, scale, tolerance) }
    c.quick?.let { if (it.page == id) painter.draw(canvas, it, scale, tolerance) }
    c.placing?.let { g -> if (g.page.id == id) for (o in c.placed(g)) painter.draw(canvas, o, scale, tolerance) }
    if (s.pathPage == id && s.path.size > 3) {
        val path = androidx.compose.ui.graphics.Path(); path.moveTo(s.path[0].toFloat(), s.path[1].toFloat()); for (i in 2 until s.path.size step 2) path.lineTo(s.path[i].toFloat(), s.path[i + 1].toFloat())
        stroke(Colors.Handle, 1.8f, 7f, 5f); canvas.drawPath(path, line)
    }
    val sel = s.selection
    if (sel != null && sel.page == id) {
        canvas.save(); canvas.concat(s.live.toMatrix())
        val h = s.handles(); val nw = h[0]; val se = h[2]; val turn = h[8]; val n = h[6]
        stroke(Colors.Handle, 1.5f, 5f, 4f); canvas.drawRect(nw.second.toFloat(), nw.third.toFloat(), se.second.toFloat(), se.third.toFloat(), line)
        stroke(Colors.Handle, 1.5f); canvas.drawLine(Offset(n.second.toFloat(), n.third.toFloat()), Offset(turn.second.toFloat(), turn.third.toFloat()), line)
        val fill = androidx.compose.ui.graphics.Paint().apply { isAntiAlias = true }
        fun dot(x: Double, y: Double, color: Color, size: Float) { fill.color = Color.White; canvas.drawCircle(Offset(x.toFloat(), y.toFloat()), size * px, fill); fill.color = color; canvas.drawCircle(Offset(x.toFloat(), y.toFloat()), (size - 2) * px, fill) }
        for (q in h) dot(q.second, q.third, Colors.Handle, if (q.first == "turn") 8f else 6.5f)
        for ((x, y) in s.corners()) dot(x, y, Color(0xFFE07B00), 7f)
        canvas.restore()
    }
}

/** The laser pointer, above everything (INK-11). All lines fade as one, so that crossings do not look darker. */
private fun DrawScope.laser(c: NoteController) {
    val lines = c.laser; if (lines.isEmpty()) return
    val light = c.laserLight; val scale = c.view.scale.toFloat(); val paint = androidx.compose.ui.graphics.Paint().apply { isAntiAlias = true; color = Color(NoteController.LASER) }
    drawIntoCanvas { canvas ->
        if (light < 1f) canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), androidx.compose.ui.graphics.Paint().apply { alpha = light })
        for (l in lines) { val p = c.layout.find(l.page) ?: continue; canvas.save(); canvas.translate(c.originX(p), c.originY(p)); canvas.scale(scale, scale); canvas.drawPath(l.path, paint); canvas.restore() }
        if (light < 1f) canvas.restore()
    }
}

/** What something lines up with (OBJ-7). Above all pages, because it can be on the next one. */
private fun DrawScope.guides(c: NoteController) {
    val all = c.select.guides; if (all.isEmpty()) return
    val p = c.layout.find(c.select.selection?.page ?: c.select.guidePage ?: return) ?: return
    val x = c.originX(p); val y = c.originY(p); val k = c.view.scale.toFloat()
    for (g in all) { val at = g.at * k; val a = g.from * k; val b = g.to * k; drawLine(Color(0xFFE0457B), if (g.vertical) Offset(x + at, y + a) else Offset(x + a, y + at), if (g.vertical) Offset(x + at, y + b) else Offset(x + b, y + at), 1.2.dp.toPx()) }
}

private fun DrawScope.pages(c: NoteController, painter: ObjectPainter) {
    drawRect(Colors.Desk)
    c.tiles.frame // every finished tile draws the screen again
    val scale = c.view.scale
    if (scale == 0.0) return
    for (p in c.visiblePages()) {
        val part = c.visiblePart(p) ?: continue
        val x = c.originX(p); val y = c.originY(p); val r = p.page.rect
        // Nothing is drawn far beyond the screen, where the numbers would get too large for the graphics chip.
        fun near(v: Double, size: Float) = v.coerceIn(-100.0, size + 100.0).toFloat()
        val board = p.page.isBoard
        val left = if (board) near(x + r.x0 * scale, size.width) else x + (r.x0 * scale).toFloat(); val top = if (board) near(y + r.y0 * scale, size.height) else y + (r.y0 * scale).toFloat()
        val right = if (board) near(x + r.x1 * scale, size.width) else x + (r.x1 * scale).toFloat(); val bottom = if (board) near(y + r.y1 * scale, size.height) else y + (r.y1 * scale).toFloat()
        drawRect(Colors.Page, Offset(left, top), androidx.compose.ui.geometry.Size(right - left, bottom - top))
        drawIntoCanvas { canvas ->
            canvas.save(); canvas.clipRect(left, top, right, bottom)
            if (!board && !c.tiles.isComplete(p.page, part)) c.preview(p.page.id)?.let { i ->
                // Not ready yet: a small picture of the page, stretched and therefore blurred (PERF-4).
                val h = (bottom - top).coerceAtMost((right - left) * i.height / i.width + 1)
                canvas.drawImageRect(i, androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(i.width, i.height), androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()), androidx.compose.ui.unit.IntSize((right - left).toInt(), h.toInt()), BLUR)
            }
            c.tiles.draw(canvas, p.page, part, x, y, scale)
            for (f in c.tiles.fresh) if (f.page == p.page.id) {
                canvas.save(); canvas.translate(x, y); canvas.scale(scale.toFloat(), scale.toFloat())
                painter.draw(canvas, f.o, scale, (0.12 / scale).toFloat().coerceAtLeast(.5f))
                canvas.restore()
            }
            canvas.restore()
            canvas.save(); canvas.translate(x, y); canvas.scale(scale.toFloat(), scale.toFloat()); extras(c, painter, canvas, p, scale); canvas.restore()
        }
    }
    guides(c); laser(c)
    c.eraserAt?.let { (x, y) ->
        val r = (c.eraserSize / 2 * scale).toFloat()
        drawCircle(Color(0x33A9B2C3), r, Offset(x, y)); drawCircle(Color(0xFF56607A), r, Offset(x, y), style = Stroke(1.5.dp.toPx()))
    }
}
