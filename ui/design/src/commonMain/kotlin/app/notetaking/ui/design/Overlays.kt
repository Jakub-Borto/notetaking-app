package app.notetaking.ui.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.errors.ErrorCenter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** True on the laptop: hover labels then also show the shortcut (NAV-12). */
val LocalShowShortcuts = staticCompositionLocalOf { false }

/** Holds the one hover label that can be visible. */
class HoverLabels {
    var text by mutableStateOf<String?>(null); private set
    var target by mutableStateOf(Rect.Zero); private set
    /** No label appears while the pen is drawing. */
    var drawing by mutableStateOf(false)
    fun show(label: String, at: Rect) { if (!drawing) { target = at; text = label } }
    fun hide(label: String) { if (text == label) text = null }
    fun hideAll() { text = null }
}

val LocalHoverLabels = staticCompositionLocalOf { HoverLabels() }

/** Hovering with the pen or mouse for half a second, or holding a finger, shows what a button does. */
fun Modifier.hoverLabel(text: String, shortcut: String? = null) = composed {
    val labels = LocalHoverLabels.current
    val shown = if (shortcut != null && LocalShowShortcuts.current) "$text ($shortcut)" else text
    val scope = rememberCoroutineScope()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val waiting = remember { arrayOfNulls<Job>(1) }
    // A button that disappears or changes its meaning takes its label with it, also one that would only appear later.
    DisposableEffect(shown) { onDispose { waiting[0]?.cancel(); labels.hide(shown) } }
    onGloballyPositioned { bounds = it.boundsInRoot() }.pointerInput(shown) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial); val job = waiting[0]
                when (event.type) {
                    PointerEventType.Enter -> if (event.changes.none { it.type == PointerType.Touch }) { job?.cancel(); waiting[0] = scope.launch { delay(500); labels.show(shown, bounds) } }
                    PointerEventType.Press -> {
                        job?.cancel(); labels.hide(shown)
                        if (event.changes.all { it.type == PointerType.Touch }) waiting[0] = scope.launch { delay(500); labels.show(shown, bounds) }
                    }
                    PointerEventType.Exit, PointerEventType.Release -> { job?.cancel(); labels.hide(shown) }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
fun HoverLabelHost(labels: HoverLabels = LocalHoverLabels.current) {
    val text = labels.text ?: return
    Layout({
        Label(text, Modifier.shadow(6.dp, RoundedCornerShape(8.dp)).background(Colors.Text).padding(horizontal = 11.dp, vertical = 7.dp).testTag("hover-label"), 14.sp, FontWeight.SemiBold, Colors.Sidebar)
    }) { items, c ->
        val p = items[0].measure(Constraints(maxWidth = c.maxWidth))
        val t = labels.target
        layout(c.maxWidth, c.maxHeight) {
            val x = (t.center.x - p.width / 2).toInt().coerceIn(8, maxOf(8, c.maxWidth - p.width - 8))
            val below = t.bottom.toInt() + 8.dp.roundToPx()
            p.place(x, if (below + p.height > c.maxHeight) t.top.toInt() - p.height - 8.dp.roundToPx() else below, 10f)
        }
    }
}

/** Takes every press that nothing inside has used. It is invisible to screen readers, which use the buttons. */
private fun Modifier.pressOutside(onPress: () -> Unit) = pointerInput(onPress) { detectTapGestures { onPress() } }

/** The dark layer behind dialogs, with a dialog in the middle. Escape and pressing outside close it. */
@Composable
fun AppDialog(title: String, onClose: () -> Unit, width: Dp = 560.dp, buttons: @Composable FlowRowScope.() -> Unit, body: @Composable ColumnScope.() -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(title) { focus.requestFocus() }
    Box(
        Modifier.fillMaxSize().background(Colors.Scrim).pressOutside(onClose).imePadding()
            .onPreviewKeyEvent { if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { onClose(); true } else false },
        Alignment.Center,
    ) {
        Column(
            Modifier.padding(16.dp).widthIn(max = width).fillMaxWidth().shadow(24.dp, RoundedCornerShape(16.dp)).background(Colors.Card)
                .border(1.dp, Colors.Line, RoundedCornerShape(16.dp))
                .pressOutside {}
                .semantics { paneTitle = title }.testTag("dialog").focusRequester(focus).focusGroup().padding(24.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            Label(title, size = 22.sp, weight = FontWeight.Bold)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp), content = body)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.End), Arrangement.spacedBy(10.dp), content = buttons)
        }
    }
}

class MenuItem(val icon: ImageVector, val text: String, val destructive: Boolean = false, val onClick: () -> Unit)

/** A small menu next to [anchor] (in root coordinates). */
@Composable
fun PopMenu(anchor: Rect, items: List<MenuItem>, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.fillMaxSize().pressOutside(onClose).onPreviewKeyEvent { if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { onClose(); true } else false }) {
        Layout({
            Column(Modifier.shadow(16.dp, RoundedCornerShape(12.dp)).background(Colors.Card).border(1.dp, Colors.Line, RoundedCornerShape(12.dp)).padding(6.dp).width(IntrinsicSize.Max).widthIn(min = 220.dp).focusRequester(focus).focusGroup().verticalScroll(rememberScrollState())) {
                for (item in items) Pressable({ onClose(); item.onClick() }, Modifier.fillMaxWidth().height(46.dp), round = 8.dp, align = Alignment.CenterStart) {
                    Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
                        val color = if (item.destructive) Colors.Bad else Colors.Text
                        Icon(item.icon, 20.dp, color)
                        Label(item.text, weight = FontWeight.Medium, color = color, maxLines = 1)
                    }
                }
            }
        }) { list, c ->
            val p = list[0].measure(Constraints(maxWidth = c.maxWidth, maxHeight = c.maxHeight - 16))
            layout(c.maxWidth, c.maxHeight) {
                val x = anchor.left.toInt().coerceIn(8, maxOf(8, c.maxWidth - p.width - 8))
                val below = anchor.bottom.toInt() + 6.dp.roundToPx()
                p.place(x, if (below + p.height > c.maxHeight) maxOf(8, anchor.top.toInt() - p.height - 6.dp.roundToPx()) else below)
            }
        }
    }
}

/** A short message at the bottom, optionally with one action such as "Undo". */
class Toasts {
    /** [busy]: something is still going on. It stays until it is replaced, with a sign that turns. */
    class Toast(val text: String, val action: String?, val onAction: () -> Unit, val busy: Boolean = false)
    var current by mutableStateOf<Toast?>(null)
    fun show(text: String, action: String? = null, onAction: () -> Unit = {}) { current = Toast(text, action, onAction) }
    fun busy(text: String): Toast = Toast(text, null, {}, true).also { current = it }
}

/** Says that something is going on. */
@Composable
fun Turning(color: Color, size: Dp = 18.dp) {
    val turn by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)))
    Icon(Icons.RefreshCw, size, color, Modifier.graphicsLayer { rotationZ = turn })
}

@Composable
fun BoxScope.ToastHost(toasts: Toasts) {
    val toast = toasts.current ?: return
    LaunchedEffect(toast) { if (toast.busy) return@LaunchedEffect; delay(if (toast.action != null) 6000 else 2600); if (toasts.current === toast) toasts.current = null }
    Row(
        Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 104.dp).shadow(12.dp, RoundedCornerShape(12.dp)).background(Colors.Text).padding(horizontal = 18.dp, vertical = 12.dp).testTag("toast"),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (toast.busy) Turning(Colors.Sidebar)
        Label(toast.text, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold, color = Colors.Sidebar)
        if (toast.action != null) Pressable({ toasts.current = null; toast.onAction() }, hover = Color(0xFFD3DAE8)) { Label(toast.action, Modifier.padding(8.dp, 4.dp), weight = FontWeight.Bold, color = Color(0xFF1C379C)) }
    }
}

/** What the platform does with a report. */
interface ReportActions {
    fun copy(text: String)
    /** Returns a message for the user, or null when they cancelled. */
    fun save(name: String, text: String, done: (String?) -> Unit)
}

/** The big error pop-up of SPEC section 12. */
@Composable
fun ErrorPopUp(errors: ErrorCenter, actions: ReportActions, toasts: Toasts) {
    val shown by errors.shown.collectAsState()
    val problem by errors.problem.collectAsState()
    LaunchedEffect(problem) { problem?.let { toasts.show(it); errors.problemShown() } }
    val error = shown ?: return
    val report = error.report
    AppDialog("Something went wrong", errors::close, 860.dp, buttons = {
        AppButton("Close", errors::close)
        AppButton("Save report", { actions.save("error-${report.time.replace(Regex("[ :]"), "-")}.txt", report.asText()) { if (it != null) toasts.show(it) } })
        AppButton("Copy error", { actions.copy(report.asText()); toasts.show("Error copied. Paste it to Claude Code.") }, icon = Icons.ClipboardPaste, kind = if (error.retry == null) ButtonKind.Primary else ButtonKind.Normal)
        if (error.retry != null) AppButton("Try again", errors::retry, icon = Icons.RefreshCw, kind = ButtonKind.Primary)
    }) {
        Column(Modifier.testTag("error-pop-up"), Arrangement.spacedBy(6.dp)) {
            Label(report.what, weight = FontWeight.Bold, lineHeight = 24.sp)
            Label(report.safety, lineHeight = 24.sp)
            if (report.count > 1) Label("This error happened ${report.count} times.", color = Colors.Quiet)
        }
        SelectionContainer {
            Box(Modifier.fillMaxWidth().heightIn(max = 340.dp).clip(RoundedCornerShape(10.dp)).background(Colors.Desk).border(1.dp, Colors.Line, RoundedCornerShape(10.dp)).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(14.dp)) {
                androidx.compose.foundation.text.BasicText(report.details(), Modifier.testTag("error-details"), textStyle(14.sp, lineHeight = 21.sp).copy(fontFamily = FontFamily.Monospace))
            }
        }
        Quiet("Your note content and sign-in are never part of an error report.", maxLines = 3)
    }
}
