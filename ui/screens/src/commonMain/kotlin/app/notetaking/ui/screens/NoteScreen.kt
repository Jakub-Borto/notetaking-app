package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.domain.model.*
import app.notetaking.ui.canvas.NoteCanvas
import app.notetaking.ui.canvas.NoteController
import app.notetaking.ui.canvas.Tool
import app.notetaking.ui.design.*
import kotlin.math.roundToInt

/** Panels next to the page. Kept per window, not per note. */
class NotePanels { var side by mutableStateOf<String?>(null); var pages by mutableStateOf(false); /** The PDF that was chosen in the slide panel. */ var pdf by mutableStateOf<Id?>(null) }

@Composable
fun NoteScreen(m: AppModel, id: Id) {
    val tab = m.tabs[id] ?: return; val c = tab.controller
    val panels = m.panels
    val settings by m.s.prefs.settings.collectAsState()
    val labels = LocalHoverLabels.current
    SideEffect { labels.drawing = c.penIsDown }
    // Another tool ends the selection and the text box.
    LaunchedEffect(c.tool) { c.holdAt = null; if (c.tool != Tool.Lasso) c.select.clear(); if (c.tool != Tool.Text) finishText(m, tab) }
    LaunchedEffect(c.tool, panels.side, panels.pages) {
        val key = when { panels.side == "slides" -> "slides"; panels.side == "shapes" -> "shapes"; panels.pages -> "pages"; c.tool == Tool.Eraser -> "eraser"; c.tool == Tool.Lasso -> "lasso"; c.tool == Tool.Laser -> "laser"; c.tool == Tool.Text -> "text"; m.s.platform.isTablet -> "write"; else -> "draw" }
        m.tip = null; m.showTip(key)
        // One thing at a time: resizing is explained when writing is known.
        if (m.tip == null && !c.isBoard && tab.note.pages.value.getOrNull(c.currentPage).let { it != null && !it.isFixed && (it.type == PageType.Custom || it.type == PageType.Slide) }) m.showTip("resize")
    }
    DisposableEffect(Unit) { onDispose { m.tip = null } }
    // Shortcuts work whenever no other part of the window has the keyboard.
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }; var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, m.dialog, m.menu) { if (!focused && m.dialog == null && m.menu == null) { withFrameNanos {}; focus.requestFocus() } }
    Column(Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.focusRequester(focus).focusable().background(Colors.Sidebar).windowInsetsPadding(WindowInsets.safeDrawing).onPreviewKeyEvent { shortcut(m, tab, it) }) {
        Tabs(m, id)
        Toolbar(m, tab, panels, settings)
        TipLine(m)
        val room = LocalRoom.current
        Row(Modifier.weight(1f).fillMaxWidth().background(Colors.Desk)) {
            if (panels.pages && !c.isBoard && !room.tight) PageOverview(m, tab)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                key(id) { NoteCanvas(c, Modifier.fillMaxSize().testTag("canvas").dropFiles { files, at -> files.forEach { addPicture(m, tab, it, at) } }) { NoteOverlay(m, tab, panels) } }
                if (c.isBoard) BoardBar(c) else if (tab.text == null || LocalRoom.current.let { !it.tight && !it.low }) PageLabel(c)
            }
            if (!m.s.platform.isTablet && !c.isBoard) ScrollBar({ c.scrolled }, { c.shownPart }, c::scrollTo)
            if (!room.tight) SidePanel(m, tab, panels)
        }
        // On an upright phone there is no room beside the page: the panels come up from the bottom (NOTE-4).
        if (room.tight) {
            val open = !c.isBoard && panels.pages || panels.side == "shapes" || panels.side == "slides" && !c.isBoard
            if (open) Box(Modifier.fillMaxWidth().fillMaxHeight(.48f).testTag("bottom-panel")) {
                if (panels.side != null) SidePanel(m, tab, panels) else Panel("Pages", { panels.pages = false }) { PageOverview(m, tab, Modifier.fillMaxWidth().weight(1f)) }
            }
        }
    }
}

@Composable
private fun SidePanel(m: AppModel, tab: NoteTab, panels: NotePanels) { when (panels.side) { "shapes" -> ShapesPanel(m, tab) { panels.side = null }; "slides" -> if (!tab.controller.isBoard) SlidesPanel(m, tab) { panels.side = null } } }

/** Windows shortcuts inside a note (NAV-13). */
private fun shortcut(m: AppModel, tab: NoteTab, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown || m.dialog != null) return false
    val c = tab.controller
    if (tab.text != null) {
        if (e.key == Key.Escape) { finishText(m, tab); return true }
        // Inside a text box these keys belong to the text.
        if (e.key == Key.Delete || e.isCtrlPressed && (e.key == Key.C || e.key == Key.V || e.key == Key.X || e.key == Key.Z || e.key == Key.Y || e.key == Key.A)) return false
        if (e.isCtrlPressed && (e.key == Key.W || e.key == Key.Tab)) finishText(m, tab)
    }
    val run = when {
        e.isCtrlPressed && e.key == Key.Z && e.isShiftPressed || e.isCtrlPressed && e.key == Key.Y -> ({ redo(m, tab) })
        e.isCtrlPressed && e.key == Key.Z -> ({ undo(m, tab) })
        e.isCtrlPressed && e.key == Key.S -> ({ saveNow(m, tab) })
        e.isCtrlPressed && e.key == Key.W -> ({ m.closeTab(tab.note.id) })
        e.isCtrlPressed && e.key == Key.Tab -> ({ m.nextTab(tab.note.id, e.isShiftPressed) })
        e.isCtrlPressed && e.key == Key.C && c.select.selection != null -> ({ copySelection(m, tab) })
        e.isCtrlPressed && e.key == Key.X && c.select.selection != null -> ({ copySelection(m, tab, true) })
        e.isCtrlPressed && e.key == Key.D && c.select.selection != null -> ({ duplicate(m, tab) })
        e.isCtrlPressed && e.key == Key.V -> ({ paste(m, tab) })
        e.isCtrlPressed && e.key == Key.A -> ({ c.layout.pages.getOrNull(c.currentPage)?.let { c.tool = Tool.Lasso; c.select.selectAll(it.page.id) } })
        (e.key == Key.Delete || e.key == Key.Backspace) && c.select.selection != null -> ({ c.select.delete() })
        e.key == Key.Escape && (c.select.selection != null || c.penIsDown) -> ({ c.penCancel(); c.select.clear() })
        e.key == Key.Escape && m.foldersOpen -> ({ m.foldersOpen = false })
        else -> return false
    }
    run(); return true
}

fun undo(m: AppModel, tab: NoteTab) { finishText(m, tab); m.run("Undo did not work.", "undo") { tab.note.undo()?.let { tab.controller.showIfHidden(it) } } }
fun redo(m: AppModel, tab: NoteTab) { m.run("Redo did not work.", "redo") { tab.note.redo()?.let { tab.controller.showIfHidden(it) } } }

/** Saves at once, confirms it, and marks a point in the version history (SAVE-2). */
fun saveNow(m: AppModel, tab: NoteTab) { m.run("The note could not be saved.", "saving") { if (tab.note.flush()) { m.store.addHistory(tab.note.id, HistoryPoint.Reason.SavedByUser); m.toasts.show("Saved on this device") } } }

@Composable
internal fun Tabs(m: AppModel, active: Id) = Row(Modifier.fillMaxWidth().height(MinTouch).background(Colors.Sidebar).padding(horizontal = 12.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
    val library by m.store.library.collectAsState()
    val low = Modifier
    IconButton(Icons.ArrowLeft, m.backLabel, m::back, low, 24.dp, Colors.Text)
    IconButton(Icons.House, "Home", { m.go(Place.Home) }, low, 23.dp, Colors.Text)
    IconButton(Icons.PanelLeft, "Folders", { m.foldersOpen = !m.foldersOpen }, low, 24.dp, Colors.Text)
    Spacer(Modifier.width(4.dp))
    // Tabs need too much room on an upright phone: the name of what is open, and the others behind one button (NOTE-2).
    if (LocalRoom.current.tight) {
        Label(library[active]?.name.orEmpty(), Modifier.weight(1f).align(Alignment.CenterVertically).testTag("open-name"), 16.sp, FontWeight.Bold, maxLines = 1)
        val n = m.nav.tabs.count { library[it] != null }
        Pressable({ tabsDialog(m) }, Modifier.size(MinTouch), "Open tabs: $n") { Box(Modifier.size(24.dp).border(2.dp, Colors.Text, RoundedCornerShape(6.dp)), Alignment.Center) { Label("$n", size = 13.sp, weight = FontWeight.Bold, maxLines = 1) } }
        return@Row
    }
    for (id in m.nav.tabs) {
        val n = library[id] ?: continue; val on = id == active
        key(id) {
            Row(Modifier.weight(1f, fill = false).widthIn(min = 72.dp, max = 214.dp).height(MinTouch).background(if (on) Colors.Toolbar else Color.Transparent, RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp)), verticalAlignment = Alignment.CenterVertically) {
                Pressable({ m.go(Place.tab(id, library)) }, Modifier.weight(1f).fillMaxHeight().testTag("tab-${n.name}").semantics { selected = on }, hover = if (on) Color.Transparent else Colors.SidebarHover, round = 11.dp, align = Alignment.CenterStart) {
                    Column(Modifier.padding(start = 14.dp)) { Label(n.name, size = 15.sp, weight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1, lineHeight = 18.sp); val place = library.path(n).dropLast(1).takeLast(2).joinToString(", ") { it.shortName }; if (place.isNotEmpty()) Label(place, size = 12.sp, color = Colors.Quiet, maxLines = 1, lineHeight = 15.sp) }
                }
                IconButton(Icons.X, "Close tab ${n.name}", { m.closeTab(id) }, Modifier.width(if (m.s.platform.isTablet) MinTouch else 38.dp), 17.dp)
            }
        }
    }
    IconButton(Icons.Plus, "Open another note", { pickNoteDialog(m) }, low)
}

/** All open notes and PDFs, to change and to close them (NOTE-2). */
fun tabsDialog(m: AppModel): Unit = m.show { close ->
    val library by m.store.library.collectAsState(); val now = (m.nav.place as? Place.Tab)?.id
    AppDialog("Open notes and PDFs", close, buttons = { AppButton("Open another", { pickNoteDialog(m) }, icon = Icons.Plus); AppButton("Done", close, kind = ButtonKind.Primary) }) {
        Column { for (id in m.nav.tabs) { val n = library[id] ?: continue; key(id) { Line(); Row(verticalAlignment = Alignment.CenterVertically) {
            Pressable({ close(); m.go(Place.tab(id, library)) }, Modifier.weight(1f).heightIn(min = 54.dp).testTag("tab-${n.name}").semantics { selected = id == now }, round = 6.dp, align = Alignment.CenterStart) { Column(Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
                Label(n.name, weight = if (id == now) FontWeight.Bold else FontWeight.Normal, maxLines = 1); val place = library.path(n).dropLast(1).takeLast(2).joinToString(", ") { it.shortName }; if (place.isNotEmpty()) Quiet(place)
            } }
            IconButton(Icons.X, "Close tab ${n.name}", { m.closeTab(id); if (m.nav.tabs.isEmpty()) close() }, size = 20.dp)
        } } } }
    }
}

/** The saved pens, where they do not fit into the toolbar (NOTE-3). */
fun pensChoice(m: AppModel, tab: NoteTab): Unit = m.show { close ->
    val s by m.s.prefs.settings.collectAsState()
    AppDialog("Pens", close, buttons = { AppButton("Change this pen", { penDialog(m, s.activePen) }); AppButton("Done", close, kind = ButtonKind.Primary) }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { s.pens.forEachIndexed { i, p -> Pressable({ close(); tab.controller.tool = Tool.Pen(p); m.scope.launchUpdate(m) { it.copy(activePen = i) } }, Modifier.fillMaxWidth().height(52.dp).semantics { selected = i == s.activePen }, p.name, background = if (i == s.activePen) Colors.Active else Colors.Screen, align = Alignment.CenterStart) {
            Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { PenLine(p, Modifier.width(44.dp)); Label(p.name, color = if (i == s.activePen) Colors.OnActive else Colors.Text, maxLines = 1) }
        } } }
    }
}

fun pickNoteDialog(m: AppModel): Unit = m.show { close ->
    val library by m.store.library.collectAsState()
    AppDialog("Open a note or PDF", close, buttons = { AppButton("Cancel", close); AppButton("New note", { newNoteDialog(m) }, icon = Icons.Plus) }) {
        Column { for (n in library.recentNotes + library.pdfs) key(n.id) { Line(); Pressable({ close(); m.open(n) }, Modifier.fillMaxWidth().height(46.dp), round = 6.dp, align = Alignment.CenterStart) { Row(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(if (n.type == NodeType.Note) Icons.FileText else if (n.type == NodeType.Pdf) Icons.Presentation else Icons.Sparkles, 20.dp, Colors.Quiet); Label(n.name, Modifier.weight(1f), maxLines = 1); Quiet(if (n.id in m.nav.tabs) "open" else library.parentOf(n)?.shortName.orEmpty()) } } } }
        if (library.recentNotes.isEmpty() && library.pdfs.isEmpty()) Label("There are no notes yet.", color = Colors.Quiet)
    }
}

/** One button of the toolbar. */
class ToolItem(val icon: ImageVector, val label: String, val text: String? = null, val on: Boolean = false, val shortcut: String? = null, val width: Int = if (text == null) 46 else if (text.length > 6) 72 else 50, val run: () -> Unit)

@Composable
private fun Toolbar(m: AppModel, tab: NoteTab, panels: NotePanels, settings: DeviceSettings) {
    val c = tab.controller; val undo by tab.note.undoState.collectAsState()
    val penOn = c.tool is Tool.Pen && !c.isErasing
    LaunchedEffect(settings.pens, settings.activePen, penOn) { if (c.tool is Tool.Pen) c.tool = Tool.Pen(settings.pens.getOrElse(settings.activePen) { settings.pens[0] }) }
    fun panel(name: String) { panels.side = if (panels.side == name) null else name }
    // From the left; what does not fit moves into "More", from the right (UI-5).
    val middle = listOfNotNull(
        ToolItem(Icons.Type, "Text box", on = c.tool == Tool.Text) { c.tool = Tool.Text },
        ToolItem(Icons.Image, "Add an image", shortcut = "Ctrl+V") { addImage(m, tab) },
        ToolItem(Icons.Shapes, "Shapes", on = panels.side == "shapes") { panel("shapes") },
        ToolItem(Icons.Presentation, "Add lecture slides", "Slides", panels.side == "slides") { panel("slides") }.takeIf { !c.isBoard },
        ToolItem(Icons.Magnet, if (settings.snap) "Snapping is on" else "Snapping is off", "Snap", settings.snap) { m.scope.launchUpdate(m) { it.copy(snap = !it.snap) }; m.toasts.show("Snapping is ${if (settings.snap) "off" else "on"}") },
        ToolItem(Icons.Files, "Show all pages", "Pages", panels.pages) { panels.pages = !panels.pages }.takeIf { !c.isBoard },
    )
    val right = listOfNotNull(
        ToolItem(Icons.Save, "Save", shortcut = "Ctrl+S") { saveNow(m, tab) },
        ToolItem(Icons.RefreshCw, "Sync only this note", if (m.syncing) "Syncing…" else "Sync note") { syncNow(m, tab.note.id, "note") },
        ToolItem(Icons.Zap, if (settings.quickSync) "Quick sync is on" else "Quick sync is off", "Quick sync", settings.quickSync, width = 78) { toggleQuickSync(m) }.takeIf { m.s.platform.hasQuickSync },
        ToolItem(Icons.FileDown, "Export as PDF", "PDF") { exportDialog(m, tab) },
    )
    BoxWithConstraints(Modifier.fillMaxWidth().height(50.dp).background(Colors.Toolbar).testTag("toolbar")) {
        val all = 2 * 46 + 21 + settings.pens.size * 46 + 3 * 46 + 21 + 46 + 24
        // Not even the tools that always stay fit: then the pens are behind one button, and nothing is wasted between them (NOTE-3).
        val small = maxWidth.value < all; val fixed = if (small) 7 * 46 + 8 else all
        var room = maxWidth.value.toInt() - fixed
        val status = room > 560; if (status) room -= 150
        val shown = (middle + right).takeWhile { room -= it.width; room >= 0 }.toSet(); val hidden = (middle + right).filter { it !in shown }
        Row(Modifier.fillMaxSize().padding(horizontal = if (small) 4.dp else 12.dp), Arrangement.spacedBy(0.dp), Alignment.CenterVertically) {
            ToolButton(ToolItem(Icons.Undo2, "Undo", shortcut = "Ctrl+Z") { undo(m, tab) }, undo.first); ToolButton(ToolItem(Icons.Redo2, "Redo", shortcut = "Ctrl+Y") { redo(m, tab) }, undo.second)
            if (!small) Divider()
            if (small) settings.pens.getOrNull(settings.activePen)?.let { p ->
                Pressable({ if (penOn) pensChoice(m, tab) else c.tool = Tool.Pen(p) }, Modifier.size(46.dp, MinTouch).semantics { selected = penOn }, if (penOn) "${p.name}, press again for the other pens" else p.name, background = if (penOn) Colors.Active else Color.Transparent) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) { Icon(Icons.Pen, 20.dp, if (penOn) Colors.OnActive else Colors.Text); PenLine(p, Modifier.width(26.dp)) }
                }
            } else settings.pens.forEachIndexed { i, p ->
                val on = penOn && settings.activePen == i
                Pressable({ if (on) penDialog(m, i) else { c.tool = Tool.Pen(p); m.scope.launchUpdate(m) { it.copy(activePen = i) } } }, Modifier.size(46.dp, MinTouch).semantics { selected = on }, if (on) "${p.name}, press again to change it" else p.name, background = if (on) Colors.Active else Color.Transparent, hover = if (on) Colors.Active else Color(0xFF343B4B)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) { Icon(Icons.Pen, 20.dp, if (on) Colors.OnActive else Colors.Text); PenLine(p, Modifier.width(26.dp)) }
                }
            }
            ToolButton(ToolItem(Icons.Eraser, "Eraser: removes only what you touch", on = c.tool == Tool.Eraser || c.isErasing) { if (c.tool == Tool.Eraser) eraserDialog(m) else c.tool = Tool.Eraser })
            ToolButton(ToolItem(Icons.Lasso, "Lasso: select, move, resize or copy", on = c.tool == Tool.Lasso) { c.tool = Tool.Lasso })
            ToolButton(ToolItem(Icons.Wand, "Laser pointer: disappears by itself", on = c.tool == Tool.Laser) { c.tool = Tool.Laser })
            if (!small) Divider()
            for (t in middle) if (t in shown) ToolButton(t)
            Spacer(Modifier.weight(1f))
            if (status) StatusView(m, true)
            for (t in right) if (t in shown) ToolButton(t)
            var at by remember { mutableStateOf(Rect.Zero) }
            Box(Modifier.onGloballyPositioned { at = it.boundsInRoot() }) { ToolButton(ToolItem(Icons.Ellipsis, "More") { m.menu = AppModel.Menu(at, hidden.map { MenuItem(it.icon, it.text ?: it.label) { it.run() } } + noteMenu(m, tab)) }) }
        }
    }
    Line()
}

@Composable private fun Divider() = Box(Modifier.padding(horizontal = 10.dp).size(1.dp, 28.dp).background(Colors.Line))

@Composable
private fun ToolButton(t: ToolItem, enabled: Boolean = true) {
    val color = if (t.on) Colors.OnActive else Colors.Text
    Pressable(t.run, Modifier.size(t.width.dp, MinTouch).alpha(if (enabled) 1f else .35f).semantics { selected = t.on }, t.label, enabled, background = if (t.on) Colors.Active else Color.Transparent, hover = if (t.on) Colors.Active else Color(0xFF343B4B), shortcut = t.shortcut) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { Icon(t.icon, if (t.text != null) 20.dp else 22.dp, color); if (t.text != null) Label(t.text, size = 13.sp, weight = FontWeight.Medium, color = color, maxLines = 1, lineHeight = 16.sp) }
    }
}

fun eraserDialog(m: AppModel): Unit = m.show { close ->
    val s by m.s.prefs.settings.collectAsState()
    AppDialog("Eraser", close, buttons = { AppButton("Done", close, kind = ButtonKind.Primary) }) {
        Label("Size: ${s.eraserSize / 100} mm"); Slider((s.eraserSize - 100) / 1900f, { v -> m.scope.launchUpdate(m) { it.copy(eraserSize = (100 + v * 1900).toInt() / 50 * 50) } }, "Eraser size", Modifier.fillMaxWidth())
        Box(Modifier.fillMaxWidth().height(110.dp).background(Colors.Page, RoundedCornerShape(10.dp)), Alignment.Center) { Box(Modifier.size((s.eraserSize * 880f / 21000).dp).background(Color(0x33A9B2C3), RoundedCornerShape(50)).then(Modifier)) }
    }
}

/** How large everything is, and the way back to it (PAGE-15). */
@Composable
private fun BoxScope.BoardBar(c: NoteController) = Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).background(Colors.Card, RoundedCornerShape(24.dp)).padding(horizontal = 8.dp).testTag("board-bar"), verticalAlignment = Alignment.CenterVertically) {
    fun zoom(by: Float) { c.stopMoving(); c.zoomBy(by, c.width / 2f, c.height / 2f) }
    IconButton(Icons.Minus, "Smaller", { zoom(1 / 1.25f) }, color = Colors.Text, shortcut = "Ctrl+Mouse wheel")
    Label("${(c.zoom * 100).roundToInt()}%", Modifier.widthIn(min = 48.dp), 15.sp, FontWeight.SemiBold, align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
    IconButton(Icons.Plus, "Larger", { zoom(1.25f) }, color = Colors.Text, shortcut = "Ctrl+Mouse wheel")
    Pressable(c::showEverything, Modifier.height(MinTouch), "Show everything", round = 20.dp) { Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Icons.Maximize, 18.dp); Label("Show everything", size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1) } }
}

/** "Page 3 of 6" (PAGE-11) */
@Composable
private fun BoxScope.PageLabel(c: NoteController) {
    val n = c.layout.pages.size
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).background(Colors.Card, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 8.dp).testTag("page-label")) { Label(if (n == 0) "No pages yet" else "Page ${c.currentPage + 1} of $n", size = 15.sp, weight = FontWeight.SemiBold) }
}
