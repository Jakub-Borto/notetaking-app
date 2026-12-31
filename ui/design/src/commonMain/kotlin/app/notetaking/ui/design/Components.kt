package app.notetaking.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Label(
    text: String, modifier: Modifier = Modifier, size: TextUnit = 16.sp, weight: FontWeight = FontWeight.Normal,
    color: Color = Colors.Text, maxLines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Unspecified, lineHeight: TextUnit = TextUnit.Unspecified,
) = BasicText(text, modifier, textStyle(size, weight, color, lineHeight).copy(textAlign = align), overflow = TextOverflow.Ellipsis, maxLines = maxLines)

/** Quiet second line, one line long. */
@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) = Label(text, modifier, 15.sp, color = Colors.Quiet, maxLines = maxLines)

@Composable
fun Icon(icon: ImageVector, size: Dp = 22.dp, color: Color = Colors.Text, modifier: Modifier = Modifier) =
    Image(icon, null, modifier.size(size), colorFilter = ColorFilter.tint(color))

/** True while the user moves with the keyboard. Only then the focused button gets a ring. */
class KeyboardUse { var active by mutableStateOf(false) }
val LocalKeyboardUse = staticCompositionLocalOf { KeyboardUse() }

/** Notices whether the user is using the keyboard or something else. Belongs to the outermost element. */
fun Modifier.noticeKeyboard(use: KeyboardUse) = onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && (it.key == Key.Tab || it.key == Key.DirectionDown || it.key == Key.DirectionUp || it.key == Key.DirectionLeft || it.key == Key.DirectionRight)) use.active = true; false }
    .pointerInput(use) { awaitPointerEventScope { while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) use.active = false } }

/** A press target with hover, a visible keyboard focus ring and a label for hovering and screen readers. */
@Composable
fun Pressable(
    onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = null, enabled: Boolean = true, round: Dp = 10.dp,
    background: Color = Color.Transparent, hover: Color = Colors.Hover, border: BorderStroke? = null, hoverBorder: Color? = null,
    shortcut: String? = null, role: Role = Role.Button, align: Alignment = Alignment.Center, content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val hasFocus by source.collectIsFocusedAsState(); val focused = hasFocus && LocalKeyboardUse.current.active
    val shape = RoundedCornerShape(round)
    val line = if (hovered && hoverBorder != null && border != null) BorderStroke(border.width, hoverBorder) else border
    Box(
        modifier
            .then(if (label != null) Modifier.hoverLabel(label, shortcut) else Modifier)
            .clip(shape)
            .background(if (hovered && enabled) hover else background)
            .then(if (focused) Modifier.border(2.dp, Colors.Highlight, shape) else if (line != null) Modifier.border(line, shape) else Modifier)
            .clickable(source, null, enabled, label, role, onClick)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = align, content = content,
    )
}

enum class ButtonKind { Normal, Primary, Destructive }

@Composable
fun AppButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, kind: ButtonKind = ButtonKind.Normal, enabled: Boolean = true, /** The key that does the same, shown under the mouse on the laptop. */ shortcut: String? = null) {
    val primary = kind == ButtonKind.Primary
    val color = when (kind) { ButtonKind.Primary -> Colors.OnHighlight; ButtonKind.Destructive -> Colors.Bad; ButtonKind.Normal -> Colors.Text }
    Pressable(
        onClick, modifier.heightIn(min = MinTouch).alpha(if (enabled) 1f else .45f).then(if (shortcut != null && LocalShowShortcuts.current) Modifier.hoverLabel(text, shortcut) else Modifier), enabled = enabled,
        background = if (primary) Colors.Highlight else Colors.Card, hover = if (primary) Colors.HighlightHover else Color(0xFF2B303C),
        border = if (primary) null else BorderStroke(1.dp, Colors.Line),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, 20.dp, color)
            Label(text, weight = FontWeight.SemiBold, color = color, maxLines = 1)
        }
    }
}

@Composable
fun IconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 22.dp, color: Color = Colors.Quiet, enabled: Boolean = true, shortcut: String? = null) =
    Pressable(onClick, modifier.size(MinTouch).alpha(if (enabled) 1f else .35f), label, enabled, shortcut = shortcut) { Icon(icon, size, color) }

@Composable
fun CardBox(modifier: Modifier = Modifier, color: Color = Colors.Card, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.clip(RoundedCornerShape(13.dp)).background(color).border(1.dp, Colors.Line, RoundedCornerShape(13.dp)), content = content)

fun Modifier.dashedBorder(color: Color, round: Dp = 13.dp) = drawBehind {
    drawRoundRect(color, cornerRadius = CornerRadius(round.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
}

@Composable
fun DashedButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Pressable(onClick, modifier.dashedBorder(Colors.Quiet), hover = Colors.SidebarHover, round = 13.dp) {
        Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            Icon(icon, 22.dp, Colors.Quiet)
            Label(text, size = 17.sp, weight = FontWeight.SemiBold, color = Colors.Quiet, maxLines = 1)
        }
    }

@Composable
fun TextInput(
    value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "", label: String? = null,
    singleLine: Boolean = true, minHeight: Dp = 46.dp, onEnter: (() -> Unit)? = null, monospace: Boolean = false, /** The tablet shows the keyboard for numbers. */ numbers: Boolean = false, enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Column(modifier, Arrangement.spacedBy(6.dp)) {
        if (label != null) Label(label)
        BasicTextField(
            value, onChange,
            Modifier.fillMaxWidth().semantics { contentDescription = label ?: placeholder },
            textStyle = textStyle(lineHeight = 24.sp), singleLine = singleLine, interactionSource = source, cursorBrush = SolidColor(Colors.Highlight),
            enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = if (numbers) androidx.compose.ui.text.input.KeyboardType.Decimal else androidx.compose.ui.text.input.KeyboardType.Unspecified, imeAction = if (onEnter != null) ImeAction.Done else ImeAction.Unspecified),
            keyboardActions = KeyboardActions(onDone = { onEnter?.invoke() }),
        ) { field ->
            Box(
                Modifier.heightIn(min = minHeight).clip(shape).background(Colors.Screen)
                    .border(if (focused) 2.dp else 1.dp, if (focused) Colors.Highlight else Colors.Line, shape).padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                if (value.isEmpty()) Label(placeholder, color = Colors.Quiet.copy(alpha = .8f))
                field()
            }
        }
    }
}

/** Buttons next to each other of which one is chosen. */
@Composable
fun <T> Segments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) =
    Row(modifier, Arrangement.spacedBy(6.dp)) {
        for ((value, text) in options) {
            val on = value == selected
            Pressable({ onSelect(value) }, Modifier.weight(1f).height(MinTouch), text, round = 9.dp, background = if (on) Colors.Active else Color.Transparent, hover = if (on) Colors.Active else Colors.Hover, border = BorderStroke(1.dp, if (on) Colors.Active else Colors.Line), role = Role.RadioButton) {
                Label(text, Modifier.padding(horizontal = 8.dp), weight = FontWeight.SemiBold, color = if (on) Colors.OnActive else Colors.Text, maxLines = 1)
            }
        }
    }

/** A row with a check box or a radio button. */
@Composable
fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit, note: String = "", radio: Boolean = false, enabled: Boolean = true) {
    Column(Modifier.alpha(if (enabled) 1f else .5f)) {
        Line()
        Pressable({ onChange(!checked) }, Modifier.fillMaxWidth().heightIn(min = 46.dp).semantics { if (radio) selected = checked else toggleableState = androidx.compose.ui.state.ToggleableState(checked) }, text, enabled, 6.dp, role = if (radio) Role.RadioButton else Role.Checkbox, align = Alignment.CenterStart) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                val shape = RoundedCornerShape(if (radio) 10.dp else 4.dp)
                Box(Modifier.size(20.dp).clip(shape).background(if (checked) Colors.Highlight else Color.Transparent).border(1.5.dp, if (checked) Colors.Highlight else Colors.Quiet, shape), Alignment.Center) {
                    if (checked) if (radio) Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Colors.OnHighlight)) else Icon(Icons.Check, 16.dp, Colors.OnHighlight)
                }
                Label(text, Modifier.weight(1f))
                if (note.isNotEmpty()) Quiet(note)
            }
        }
    }
}

@Composable
fun Line(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Colors.Line))

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, back: Color = Colors.Line, front: Color = Colors.Highlight) =
    Box(modifier.height(6.dp).clip(RoundedCornerShape(3.dp)).background(back).semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f) }) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(front))
    }

/** A value between 0 and 1. Drag it, press somewhere on it, or use the arrow keys. */
@Composable
fun Slider(value: Float, onChange: (Float) -> Unit, label: String, modifier: Modifier = Modifier) {
    val now by rememberUpdatedState(onChange); val at by rememberUpdatedState(value)
    val source = remember { MutableInteractionSource() }
    val hasFocus by source.collectIsFocusedAsState(); val focused = hasFocus && LocalKeyboardUse.current.active
    BoxWithConstraints(
        modifier.height(MinTouch).hoverLabel(label)
            .semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f); setProgress { now(it.coerceIn(0f, 1f)); true } }
            .onKeyEvent { e ->
                val step = when (e.key) { Key.DirectionLeft, Key.DirectionDown -> -.05f; Key.DirectionRight, Key.DirectionUp -> .05f; else -> return@onKeyEvent false }
                if (e.type == KeyEventType.KeyDown) now((at + step).coerceIn(0f, 1f)); true
            }.focusable(interactionSource = source)
            .pointerInput(Unit) {
                val edge = 12.dp.toPx()
                fun set(x: Float) = now(((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f))
                awaitEachGesture { val d = awaitFirstDown(); d.consume(); set(d.position.x); drag(d.id) { it.consume(); set(it.position.x) } }
            },
        Alignment.CenterStart,
    ) {
        val room = maxWidth - 24.dp
        Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Colors.Line)) { Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).fillMaxHeight().background(Colors.Highlight)) }
        Box(Modifier.offset(x = room * value.coerceIn(0f, 1f)).size(24.dp).clip(RoundedCornerShape(12.dp)).background(Colors.Highlight).then(if (focused) Modifier.border(3.dp, Colors.Text, RoundedCornerShape(12.dp)) else Modifier))
    }
}
