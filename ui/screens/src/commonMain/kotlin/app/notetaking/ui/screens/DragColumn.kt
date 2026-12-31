package app.notetaking.ui.screens

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex

/**
 * Rows that can be dragged into another order: at once with the mouse, after holding on the tablet, so that scrolling
 * still works (as in the hierarchy). [onOrder]: every time a row has passed another one. [onDone]: when it was let go.
 */
@Composable
fun <T> DragColumn(items: List<T>, id: (T) -> Any, hold: Boolean, enabled: Boolean, onOrder: (List<T>) -> Unit, modifier: Modifier = Modifier, gap: Dp = androidx.compose.ui.unit.Dp(0f), onDone: () -> Unit = {}, row: @Composable (Int, T, Boolean) -> Unit) {
    val heights = remember { HashMap<Any, Int>() }; var dragged by remember { mutableStateOf<Any?>(null) }; var offset by remember { mutableFloatStateOf(0f) }
    val now by rememberUpdatedState(items); val order by rememberUpdatedState(onOrder); val done by rememberUpdatedState(onDone); val space = with(LocalDensity.current) { gap.toPx() }
    fun drag(d: Float) {
        offset += d; val list = now.toMutableList(); val i = list.indexOfFirst { id(it) == dragged }; if (i < 0) return
        val next = list.getOrNull(if (offset > 0) i + 1 else i - 1) ?: return; val h = (heights[id(next)] ?: return) + space
        // The middle of the other row was passed.
        if (kotlin.math.abs(offset) > h / 2) { val j = if (offset > 0) i + 1 else i - 1; list.add(j, list.removeAt(i)); offset -= if (offset > 0) h else -h; order(list) }
    }
    Column(modifier, Arrangement.spacedBy(gap)) { items.forEachIndexed { i, x -> key(id(x)) {
        val mine = id(x); val on = dragged == mine
        val gesture = if (!enabled) Modifier else Modifier.pointerInput(mine, hold) {
            val start = { _: Offset -> dragged = mine; offset = 0f }; val end = { if (dragged == mine) { dragged = null; offset = 0f; done() } }; val move = { c: PointerInputChange, d: Offset -> c.consume(); drag(d.y) }
            if (hold) detectDragGesturesAfterLongPress(start, end, end, move) else detectDragGestures(start, end, end, move)
        }
        Box(Modifier.onSizeChanged { heights[mine] = it.height }.zIndex(if (on) 1f else 0f).graphicsLayer { translationY = if (on) offset else 0f }.then(gesture)) { row(i, x, on) }
    } } }
}
