package app.notetaking.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.notetaking.domain.ink.InkOutline
import app.notetaking.domain.ink.Pressure
import app.notetaking.domain.ink.StrokeBuffer
import app.notetaking.ui.canvas.ComposePathSink
import app.notetaking.ui.design.*

/** The pressure slider with a place to try it (INK-2). */
@Composable
fun PressureTest(m: AppModel) {
    val settings by m.s.prefs.settings.collectAsState()
    var value by remember { mutableFloatStateOf(settings.pressure) }
    val lines = remember { mutableStateListOf<androidx.compose.ui.graphics.Path>() }
    val pen = settings.pens.getOrElse(settings.activePen) { settings.pens[0] }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Slider(value, { value = it; m.scope.launchUpdate(m) { s -> s.copy(pressure = it) } }, "Pressure sensitivity", Modifier.weight(1f)); Label("${(value * 100).toInt()}%", Modifier.width(48.dp), color = Colors.Quiet)
    }
    val scale = with(androidx.compose.ui.platform.LocalDensity.current) { 880.dp.toPx() / 21000 }
    Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(10.dp)).background(Colors.Page), Alignment.Center) {
        if (lines.isEmpty()) Label("Try it here with your pen", color = Color(0xFF5B6478))
        Canvas(Modifier.fillMaxSize().hoverLabel("Test area").pointerInput(pen) {
            val buffer = StrokeBuffer(5000); val outline = InkOutline()
            awaitEachGesture {
                val d = awaitFirstDown(); d.consume(); buffer.clear(); lines += androidx.compose.ui.graphics.Path()
                fun add(p: Offset, pressure: Float) { buffer.add(p.x / scale, p.y / scale, if (d.type == PointerType.Mouse) pen.width.toFloat() else Pressure.width(pen.width, pressure, value)); val s = ComposePathSink(); outline.build(buffer.x, buffer.y, buffer.width, buffer.size, 0, buffer.size, s); lines[lines.size - 1] = s.path }
                add(d.position, d.pressure)
                while (true) { val c = awaitPointerEvent().changes.first(); if (!c.pressed) break; for (h in c.historical) add(h.position, c.pressure); add(c.position, c.pressure); c.consume() }
                if (lines.size > 30) lines.removeAt(0)
            }
        }) { scale(scale, scale, Offset.Zero) { for (l in lines) drawPath(l, Color(pen.color)) } }
        if (lines.isNotEmpty()) IconButton(Icons.X, "Clear the test area", { lines.clear() }, Modifier.align(Alignment.TopEnd), 18.dp, Color(0xFF5B6478))
    }
}
