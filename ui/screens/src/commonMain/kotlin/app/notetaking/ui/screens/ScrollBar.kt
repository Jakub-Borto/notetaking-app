package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import app.notetaking.ui.design.*
import kotlin.math.max

/**
 * Where you are in a long note or PDF, always visible at the right (NAV-15). Only on the laptop: on the tablet a finger
 * scrolls. [at]: from 0 at the top to 1 at the end. [part]: how much of everything is on the screen.
 */
@Composable
fun ScrollBar(at: () -> Float, part: () -> Float, to: (Float) -> Unit) {
    val over = remember { MutableInteractionSource() }; val hovered by over.collectIsHoveredAsState(); var held by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(at); val seen by rememberUpdatedState(part); val go by rememberUpdatedState(to)
    /** Top and height of the handle. It never becomes too small to be caught. */
    fun handle(height: Float, least: Float): Pair<Float, Float> { val h = max(seen() * height, minOf(least, height)); return now().coerceIn(0f, 1f) * (height - h) to h }
    Box(
        Modifier.width(18.dp).fillMaxHeight().background(Colors.Toolbar).testTag("scroll-bar").hoverable(over)
            .semantics { contentDescription = "Scroll"; progressBarRangeInfo = ProgressBarRangeInfo(at().coerceIn(0f, 1f), 0f..1f); setProgress { go(it.coerceIn(0f, 1f)); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(); down.consume(); val (top, h) = handle(size.height.toFloat(), 44.dp.toPx()); val room = size.height - h
                    // Pressing next to the handle brings its middle there. Then it can be dragged like otherwise.
                    val grip = (down.position.y - top).takeIf { it in 0f..h } ?: (h / 2)
                    fun move(y: Float) { if (room > 0) go(((y - grip) / room).coerceIn(0f, 1f)) }
                    if (down.position.y - top !in 0f..h) move(down.position.y)
                    held = true
                    try { while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (c.changedToUp()) { c.consume(); break }; if (!c.pressed) break; if (c.position != c.previousPosition) move(c.position.y); c.consume() } } finally { held = false }
                }
            }
            .drawBehind {
                val (top, h) = handle(size.height, 44.dp.toPx()); val w = (if (hovered || held) 10.dp else 8.dp).toPx()
                // When everything fits on the screen, there is nothing to move.
                val color = if (seen() >= 1f) Colors.Line else if (held) Colors.Highlight else if (hovered) Colors.Text else Colors.Quiet
                drawRoundRect(color, Offset((size.width - w) / 2, top + 3.dp.toPx()), Size(w, max(0f, h - 6.dp.toPx())), CornerRadius(w / 2))
            },
    )
}
