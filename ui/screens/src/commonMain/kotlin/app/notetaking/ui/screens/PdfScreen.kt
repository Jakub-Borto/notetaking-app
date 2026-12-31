package app.notetaking.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.PdfPageSize
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A PDF that is open for reading (PDF-11): which part of it is on the screen. All pages are below each other, each in
 * the middle, the widest one as wide as there is room. Everything here is in pixels. It stays while another tab is open.
 */
class PdfTab(val id: Id) {
    /** On a phone held sideways, the bars are hidden until the page is pressed. */
    var bars by mutableStateOf(false)
    var pages by mutableStateOf<List<PdfPageSize>?>(null)
    /** 1 is as wide as there is room. */
    var zoom by mutableFloatStateOf(1f); private set
    var x by mutableFloatStateOf(0f); private set
    var y by mutableFloatStateOf(0f); private set
    var view by mutableStateOf(Size.Zero); private set
    private var density = 1f

    /** Where every page is, before scrolling. */
    private val places by derivedStateOf {
        val all = pages.orEmpty(); val widest = all.maxOfOrNull { it.width } ?: 1; val gap = GAP * density
        val k = min(view.width - 2 * gap, WIDEST * density).coerceAtLeast(1f) / widest * zoom; val room = max(view.width, widest * k + 2 * gap)
        var top = gap; all.map { p -> Rect(Offset((room - p.width * k) / 2, top), Size(p.width * k, p.height * k)).also { top = it.bottom + gap } }
    }
    private val width get() = (places.maxOfOrNull { it.width } ?: 0f) + 2 * GAP * density
    private val height get() = (places.lastOrNull()?.bottom ?: 0f) + GAP * density
    /** How far it is scrolled, and how much of it is on the screen, from 0 to 1. */
    val progress get() = y / height.coerceAtLeast(1f) to (view.height / height.coerceAtLeast(1f)).coerceAtMost(1f)

    /** For the scroll bar (NAV-15). */
    val scrolled: Float get() { val room = height - view.height; return if (room <= 0) 0f else (y / room).coerceIn(0f, 1f) }
    fun scrollTo(at: Float) { scroll(0f, at * max(0f, height - view.height) - y) }

    fun place(page: Int): Rect = places[page].translate(-x, -y)
    val visible: IntRange by derivedStateOf {
        val first = places.indexOfFirst { it.bottom > y }; if (first < 0) IntRange.EMPTY else first..max(first, places.indexOfLast { it.top < y + view.height })
    }
    /** The page that takes the middle of the screen. */
    val current: Int by derivedStateOf { places.indexOfLast { it.top <= y + view.height / 2 }.coerceAtLeast(0) }

    private fun put(nx: Float, ny: Float) { x = nx.coerceIn(0f, (width - view.width).coerceAtLeast(0f)); y = ny.coerceIn(0f, (height - view.height).coerceAtLeast(0f)) }
    /** Returns how far it really went, so that a throw stops at the end. */
    fun scroll(dx: Float, dy: Float): Offset { val bx = x; val by = y; put(x + dx, y + dy); return Offset(x - bx, y - by) }
    fun show(page: Int) { places.getOrNull(page)?.let { put(x, it.top - GAP * density) } }

    fun resize(size: Size, density: Float) = keeping(Offset(size.width / 2, 0f)) { view = size; this.density = density }
    /** What is at [at] stays there. */
    fun zoomBy(factor: Float, at: Offset) = keeping(at) { zoom = (zoom * factor).coerceIn(SMALLEST, LARGEST) }
    fun fit() = zoomBy(1 / zoom, Offset(view.width / 2, 0f))

    private fun keeping(at: Offset, change: () -> Unit) {
        val i = places.indexOfLast { it.top <= y + at.y }.coerceAtLeast(0); val before = places.getOrNull(i)
        if (before == null || view.width == 0f) { change(); put(x, y); return }
        // Exactly at the top it stays there: the space above the first page does not grow.
        val fx = (x + at.x - before.left) / before.width; val fy = (y + at.y - before.top) / before.height; val atTop = y == 0f && at.y == 0f
        change(); val now = places[i]; put(now.left + fx * now.width - at.x, if (atTop) 0f else now.top + fy * now.height - at.y)
    }

    companion object { const val GAP = 14; const val WIDEST = 1000; const val SMALLEST = .4f; const val LARGEST = 5f; /** Larger pictures would need too much memory. */ const val PIXELS = 2900 }
}

/** Only for reading: scrolling, zooming, and the same tabs as notes. */
@Composable
fun PdfScreen(m: AppModel, id: Id) {
    val library by m.store.library.collectAsState(); val n = library[id] ?: return; val hash = n.file?.hash ?: return
    val tab = m.pdfs.getOrPut(id) { PdfTab(id) }
    var waiting by remember(id) { mutableStateOf(false) }
    // Tried again when a file arrives from the other device.
    LaunchedEffect(id, m.arrivals) {
        if (tab.pages != null) return@LaunchedEffect
        val path = m.s.files.path(hash); waiting = path == null
        if (path != null) m.launchReporting("The PDF could not be opened.", "opening a PDF") { tab.pages = m.read { m.s.pdf.pages(path) } }
    }
    val focus = remember { FocusRequester() }; var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, m.dialog, m.menu) { if (!focused && m.dialog == null && m.menu == null) { withFrameNanos {}; focus.requestFocus() } }
    Column(Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.focusRequester(focus).focusable().background(Colors.Sidebar).windowInsetsPadding(WindowInsets.safeDrawing).onPreviewKeyEvent { pdfKey(m, tab, it) }) {
        // Held sideways, the page gets the whole height. Pressing it brings the bars back (LAY, PDF).
        val low = LocalRoom.current.low; val bars = !low || tab.bars || tab.pages == null
        if (bars) Tabs(m, id)
        if (bars) Row(Modifier.fillMaxWidth().height(50.dp).background(Colors.Toolbar).padding(horizontal = 12.dp).testTag("toolbar"), verticalAlignment = Alignment.CenterVertically) {
            fun middle() = Offset(tab.view.width / 2, tab.view.height / 2)
            IconButton(Icons.Minus, "Smaller", { tab.zoomBy(1 / STEP, middle()) }, color = Colors.Text, shortcut = "Ctrl+Mouse wheel")
            Pressable(tab::fit, Modifier.size(64.dp, MinTouch), "Fit to the width") { Label("${(tab.zoom * 100).roundToInt()}%", size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1) }
            IconButton(Icons.Plus, "Larger", { tab.zoomBy(STEP, middle()) }, color = Colors.Text, shortcut = "Ctrl+Mouse wheel")
            Spacer(Modifier.weight(1f)); StatusView(m, true); MoreButton(m, n, false)
        }
        if (bars) Line()
        Row(Modifier.weight(1f).fillMaxWidth()) {
        Box(Modifier.weight(1f).fillMaxHeight().background(Colors.Desk).then(if (low) Modifier.pointerInput(tab) { detectTapGestures { tab.bars = !tab.bars } } else Modifier)) {
            if (tab.pages != null) { PdfPages(m, tab, hash); if (bars) PdfPageLabel(tab) }
            else if (waiting) FileOnItsWay(m, "This PDF is still waiting for OneDrive. It opens here as soon as it has arrived.", n.file)
            else Later { Label("Opening…", Modifier.align(Alignment.Center), color = Colors.Quiet) }
        }
        if (!m.s.platform.isTablet && tab.pages != null) ScrollBar({ tab.scrolled }, { tab.progress.second }, tab::scrollTo)
        }
    }
}

private const val STEP = 1.25f

@Composable
internal fun PdfPages(m: AppModel, tab: PdfTab, hash: String) {
    val density = LocalDensity.current.density
    val up = rememberScrollableState { d -> -tab.scroll(0f, -d).y }; val side = rememberScrollableState { d -> -tab.scroll(-d, 0f).x }
    // Pages that only pass by are not drawn. Otherwise the one where the scrolling ends would have to wait for all of them.
    val shown = tab.visible; val pixels = if (shown.isEmpty()) 0 else tab.place(shown.first).width.roundToInt().coerceAtMost(PdfTab.PIXELS)
    LaunchedEffect(hash, shown, pixels, m.arrivals) { if (pixels > 0) { kotlinx.coroutines.delay(70); for (i in shown.first..min(shown.last + 1, tab.pages!!.size - 1)) m.pictures.slide(SlideRef(hash, i, 1000, 1000), pixels / 1000.0) } }
    Canvas(
        Modifier.fillMaxSize().clipToBounds().testTag("pdf").onSizeChanged { tab.resize(Size(it.width.toFloat(), it.height.toFloat()), density) }
            .zooming(tab).scrollable(up, Orientation.Vertical).scrollable(side, Orientation.Horizontal),
    ) {
        m.pictures.version
        for (i in tab.visible) {
            val r = tab.place(i); drawRect(Colors.Page, r.topLeft, r.size)
            m.pictures.ready(hash, i)?.let { drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset(r.left.roundToInt(), r.top.roundToInt()), IntSize(r.width.roundToInt(), r.height.roundToInt()), filterQuality = FilterQuality.Medium) }
        }
        val (at, part) = tab.progress; val w = 5.dp.toPx(); val h = max(part * size.height, 30.dp.toPx())
        // The laptop has a scroll bar next to the pages.
        if (part < 1f && m.s.platform.isTablet) drawRoundRect(Colors.LineStrong, Offset(size.width - w - 3.dp.toPx(), at / (1 - part) * (size.height - h)), Size(w, h), CornerRadius(w / 2))
    }
    m.pictures.version
    for (i in tab.visible) if (m.pictures.ready(hash, i) == null) key(i) { Later(500) {
        Box(Modifier.offset { tab.place(i).let { IntOffset(it.left.roundToInt(), max(it.top, 0f).roundToInt() + 40.dp.roundToPx()) } }.width(with(LocalDensity.current) { tab.place(i).width.toDp() }), Alignment.TopCenter) { Label("Drawing page ${i + 1}…", color = androidx.compose.ui.graphics.Color(0xFF6B7384)) }
    } }
}

/** Two fingers, or Ctrl and the mouse wheel. With the mouse, the page can also be dragged. */
private fun Modifier.zooming(tab: PdfTab) = pointerInput(tab) {
    awaitPointerEventScope {
        var two = false
        while (true) {
            // Before the scrolling sees it.
            val e = awaitPointerEvent(PointerEventPass.Initial); val down = e.changes.filter { it.pressed }
            if (e.type == PointerEventType.Scroll && e.keyboardModifiers.isCtrlPressed) { val c = e.changes.first(); tab.zoomBy(1.15f.pow(-c.scrollDelta.y), c.position); c.consume() }
            else if (down.size >= 2) {
                val a = down[0]; val b = down[1]; val from = (a.previousPosition - b.previousPosition).getDistance(); val to = (a.position - b.position).getDistance(); val middle = (a.position + b.position) / 2f; val before = (a.previousPosition + b.previousPosition) / 2f
                // The first event with two fingers only says where they are.
                if (two) { if (from > 1f && to > 1f) tab.zoomBy(to / from, before); tab.scroll(before.x - middle.x, before.y - middle.y) }
                two = true; e.changes.forEach { it.consume() }
            } else {
                // The finger that is left must not make the page jump.
                if (two) { e.changes.forEach { it.consume() }; if (down.isEmpty()) two = false }
                else down.singleOrNull()?.takeIf { it.type == PointerType.Mouse && e.buttons.isPrimaryPressed && it.previousPressed }?.let { val d = it.position - it.previousPosition; tab.scroll(-d.x, -d.y) }
            }
        }
    }
}

@Composable
private fun BoxScope.PdfPageLabel(tab: PdfTab) = Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).background(Colors.Card, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp).testTag("page-label")) { Label("Page ${tab.current + 1} of ${tab.pages!!.size}", size = 15.sp, weight = FontWeight.SemiBold) }

private fun pdfKey(m: AppModel, tab: PdfTab, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown || m.dialog != null) return false
    val page = tab.view.height * .9f; val middle = Offset(tab.view.width / 2, tab.view.height / 2)
    when {
        e.isCtrlPressed && e.key == Key.W -> m.closeTab(tab.id)
        e.isCtrlPressed && e.key == Key.Tab -> m.nextTab(tab.id, e.isShiftPressed)
        e.isCtrlPressed && (e.key == Key.Plus || e.key == Key.Equals || e.key == Key.NumPadAdd) -> tab.zoomBy(STEP, middle)
        e.isCtrlPressed && (e.key == Key.Minus || e.key == Key.NumPadSubtract) -> tab.zoomBy(1 / STEP, middle)
        e.isCtrlPressed && e.key == Key.Zero -> tab.fit()
        e.isCtrlPressed -> return false
        e.key == Key.PageDown -> tab.scroll(0f, page)
        e.key == Key.PageUp -> tab.scroll(0f, -page)
        e.key == Key.MoveHome -> tab.show(0)
        e.key == Key.MoveEnd -> tab.scroll(0f, Float.MAX_VALUE / 4)
        e.key == Key.Escape && m.foldersOpen -> m.foldersOpen = false
        else -> return false
    }
    return true
}
