package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import app.notetaking.application.newId
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.ui.canvas.NoteController
import app.notetaking.ui.canvas.NoteLayout
import app.notetaking.ui.canvas.PlacedPage
import app.notetaking.ui.design.*
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

// ---- adding, removing and changing pages

/** Puts a page into the note, after [after] or at the end. */
fun addPage(m: AppModel, tab: NoteTab, type: PageType, slide: SlideRef? = null, after: Int? = null, rect: app.notetaking.domain.geometry.IntRect? = null): Id {
    val pages = tab.note.pages.value; val at = (after?.plus(1) ?: pages.size).coerceIn(0, pages.size); val id = newId()
    val order = Order.between(pages.getOrNull(at - 1)?.order, pages.getOrNull(at)?.order, m.store.device.take(3))
    tab.note.edit(listOf(Draft(tab.note.id, id, id, Change.PageCreate(order, type, rect ?: Edits.firstRect(type, slide), slide))))
    tab.controller.showPage(at)
    return id
}

/** The same type as the last page, or the next slide after a slide page (PAGE-8). A custom page begins as A4 again. */
fun addNextPage(m: AppModel, tab: NoteTab) {
    val last = tab.note.pages.value.lastOrNull() ?: return pageTypeDialog(m, tab)
    if (last.type == PageType.Slide) { addNextSlide(m, tab, last); return }
    addPage(m, tab, last.type)
    m.toasts.show("${pageTypeName(last.type)} added")
}

fun pageTypeDialog(m: AppModel, tab: NoteTab): Unit = m.show { close ->
    AppDialog("Add a page", close, buttons = { AppButton("Cancel", close) }) {
        PageTypes(null) { t -> close(); if (t == PageType.Slide) openSlides(m, tab) else { addPage(m, tab, t); m.toasts.show("${pageTypeName(t)} added") } }
        DashedButton("Import a PDF as pages", Icons.FileUp, { close(); importPages(m, tab) }, Modifier.fillMaxWidth().height(64.dp))
    }
}

fun changeTypeDialog(m: AppModel, tab: NoteTab) {
    val p = tab.controller.layout.pages.getOrNull(tab.controller.currentPage)?.page ?: return m.toasts.show("There are no pages yet.")
    if (p.type == PageType.Slide) return m.toasts.show(if (p.isFixed) "Pages of a PDF keep their size." else "Slide pages keep their type. You can change the space around the slide.")
    m.show { close ->
        AppDialog("Change page type", close, buttons = { AppButton("Cancel", close) }) {
            PageTypes(p.type, PageType.entries - PageType.Slide) { t -> close(); m.run("The page type could not be changed.", "changing a page type") {
                val objects = tab.note.loadPage(p.id); val lost = tab.controller.resizeTo(p, Edits.changeType(p, objects.all, t, tab.note.seen))
                if (lost) m.toasts.show("Page type changed to ${pageTypeName(t)}. Things outside the page were deleted.", "Undo") { undo(m, tab) } else m.toasts.show("Page type changed to ${pageTypeName(t)}")
            } }
            Quiet("Anything outside the new page is deleted. Undo brings it back.", maxLines = 3)
        }
    }
}

/** Pages go to the bin (PAGE-9). */
fun deletePage(m: AppModel, tab: NoteTab, p: PageState) {
    tab.note.edit(listOf(pageDraft(p, Change.Bin(true, m.s.nowMs(), seen = tab.note.seen))))
    m.toasts.show("Page moved to the bin", "Undo") { undo(m, tab) }
}

fun movePage(m: AppModel, tab: NoteTab, p: PageState, to: Int) {
    val rest = tab.note.pages.value.filter { it.id != p.id }; val at = to.coerceIn(0, rest.size)
    val order = Order.between(rest.getOrNull(at - 1)?.order, rest.getOrNull(at)?.order, m.store.device.take(3))
    if (tab.note.pages.value.indexOfFirst { it.id == p.id } != at) tab.note.edit(listOf(pageDraft(p, Change.PageOrder(order))))
}

/** A copy of a page right behind it, or at the end of another open note. */
fun copyPage(m: AppModel, tab: NoteTab, p: PageState, to: NoteTab = tab) = m.run("The page could not be copied.", "copying a page") {
    if (m.store.pages(to.note.id).any { it.isBoard }) { m.toasts.show("A whiteboard has no pages. Copy with the lasso instead."); return@run }
    val objects = tab.note.loadPage(p.id).shown; val pages = to.note.pages.value; val at = if (to === tab) pages.indexOfFirst { it.id == p.id } else pages.size - 1
    val id = newId(); val order = Order.between(pages.getOrNull(at)?.order, pages.getOrNull(at + 1)?.order, m.store.device.take(3))
    val page = PageState(id, to.note.id)
    to.note.edit(listOf(Draft(to.note.id, id, id, Change.PageCreate(order, p.type, p.rect, p.slide))) + Edits.copies(objects, page, app.notetaking.domain.geometry.Affine.IDENTITY, ::newId, to.controller.nextZ()))
    m.toasts.show(if (to === tab) "Page copied" else "Page copied to “${m.library[to.note.id]?.name}”")
}

fun noteMenu(m: AppModel, tab: NoteTab): List<MenuItem> {
    val n = m.library[tab.note.id] ?: return emptyList()
    val board = tab.controller.board != null; val page = if (board) null else tab.controller.layout.pages.getOrNull(tab.controller.currentPage)?.page
    return listOfNotNull(
        MenuItem(Icons.History, "Version history") { historyDialog(m, tab) },
        if (board) null else MenuItem(Icons.Files, "Change page type") { changeTypeDialog(m, tab) },
        page?.let { MenuItem(Icons.Copy, "Copy this page") { copyPageDialog(m, tab, it) } },
        MenuItem(Icons.Pencil, "Rename") { renameDialog(m, n) },
        MenuItem(Icons.FolderInput, "Move to…") { moveDialog(m, n) },
        page?.let { MenuItem(Icons.Trash2, "Delete this page", true) { deletePage(m, tab, it) } },
        MenuItem(Icons.Trash2, if (board) "Move whiteboard to bin" else "Move note to bin", true) { deleteDialog(m, n) },
    )
}

fun copyPageDialog(m: AppModel, tab: NoteTab, p: PageState) {
    val others = m.nav.tabs.mapNotNull { id -> m.library[id]?.takeIf { it.type == NodeType.Note && id != tab.note.id } }
    if (others.isEmpty()) { copyPage(m, tab, p); return }
    m.show { close ->
        AppDialog("Copy this page to", close, buttons = { AppButton("Cancel", close) }) {
            Column {
                for ((name, run) in listOf("This note" to { copyPage(m, tab, p); Unit }) + others.map { n -> n.name to { copyPage(m, tab, p, m.openTab(n.id)); Unit } }) { Line(); Pressable({ close(); run() }, Modifier.fillMaxWidth().height(46.dp), round = 6.dp, align = Alignment.CenterStart) { Label(name, Modifier.padding(horizontal = 8.dp), maxLines = 1) } }
            }
            Quiet("Notes with an open tab are listed here.")
        }
    }
}

// ---- the overview on the left

@Composable
fun PageOverview(m: AppModel, tab: NoteTab, size: Modifier = Modifier.width(150.dp).fillMaxHeight()) {
    val pages by tab.note.pages.collectAsState(); val c = tab.controller
    var dragged by remember { mutableStateOf<Id?>(null) }; var dy by remember { mutableFloatStateOf(0f) }
    val places = remember { HashMap<Id, Rect>() }
    LazyColumn(size.background(Colors.Screen).testTag("pages"), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        itemsIndexed(pages, { _, p -> p.id }) { i, p ->
            val z = minOf(110f / p.rect.width, 130f / p.rect.height); val now by rememberUpdatedState(i)
            Box(
                Modifier.size((p.rect.width * z).coerceAtLeast(40f).dp, (p.rect.height * z).coerceAtLeast(40f).dp).onGloballyPositioned { places[p.id] = it.boundsInRoot() }
                    .offset { IntOffset(0, if (dragged == p.id) dy.roundToInt() else 0) }
                    .pointerInput(p.id) {
                        fun drop() { val me = places[p.id]; dragged = null; if (me != null) { val y = me.center.y + dy; val others = tab.note.pages.value.filter { it.id != p.id }; movePage(m, tab, tab.note.pages.value.first { it.id == p.id }, others.count { o -> (places[o.id]?.center?.y ?: Float.MAX_VALUE) < y }) } }
                        if (m.s.platform.isTablet) detectDragGesturesAfterLongPress({ dragged = p.id; dy = 0f }, ::drop, { dragged = null }) { ch, d -> ch.consume(); dy += d.y }
                        else detectDragGestures({ dragged = p.id; dy = 0f }, ::drop, { dragged = null }) { ch, d -> ch.consume(); dy += d.y }
                    },
            ) {
                Pressable({ c.showPage(now) }, Modifier.fillMaxSize().testTag("overview-$i"), "Page ${i + 1}, ${pageTypeName(p.type)}${p.slide?.let { ", slide ${it.index + 1}" } ?: ""}", round = 4.dp, hover = Color.Transparent, border = androidx.compose.foundation.BorderStroke(if (i == c.currentPage) 3.dp else 1.dp, if (i == c.currentPage) Colors.Highlight else Colors.Line), hoverBorder = Colors.Highlight) {
                    Preview(m, p, Modifier.fillMaxSize())
                    Box(Modifier.align(Alignment.BottomStart).padding(5.dp).background(Color(0xE6222630), RoundedCornerShape(6.dp)).padding(6.dp, 2.dp)) { Label(if (p.slide != null) "${i + 1}, slide ${p.slide!!.index + 1}" else "${i + 1}", size = 13.sp, weight = FontWeight.SemiBold, maxLines = 1) }
                }
            }
        }
        item("add") { AppButton("Page", { pageTypeDialog(m, tab) }, icon = Icons.Plus) }
    }
}

// ---- on top of the pages: handles, page breaks, adding pages

private val SIDES = listOf("n", "s", "e", "w", "nw", "ne", "sw", "se")
private fun sideNames(s: String) = s.map { when (it) { 'n' -> "top"; 's' -> "bottom"; 'e' -> "right"; else -> "left" } }.joinToString(" and ")

@Composable
fun BoxScope.NoteOverlay(m: AppModel, tab: NoteTab, panels: NotePanels) {
    val c = tab.controller; val v = c.view
    if (c.board != null) { if (v.scale > 0) { SelectionBar(m, tab); VersionMarks(m, tab); TextEditor(m, tab); PasteButton(m, tab) }; return }
    val loaded by tab.note.isLoaded.collectAsState()
    // A note that never had a page has no scale yet.
    if (v.scale == 0.0) { if (loaded && c.layout.pages.isEmpty()) EmptyNote(m, tab, panels); return }
    for (p in c.visiblePages()) if ((p.page.type == PageType.Custom || p.page.type == PageType.Slide) && !p.page.isFixed) key(p.page.id) {
        // From far away the squares in the middle of the edges would lie on top of the others.
        val far = min(p.page.rect.width, p.page.rect.height) * v.scale < 150 * c.density
        for (s in SIDES) if (s.length == 2 || !far) Handle(m, tab, p, s)
    }
    for (p in c.visiblePages()) if (p.page.type == PageType.Endless) key(p.page.id) { LongerButton(tab, p) }
    c.resizing?.let { r -> val p = c.layout.find(r.page) ?: return@let; val x = c.originX(p) + (p.page.rect.x1 * v.scale).toFloat(); val y = c.originY(p) + (p.page.rect.y0 * v.scale).toFloat()
        Box(Modifier.offset { IntOffset(x.roundToInt() - (if (r.match == null) 150 else 330).dp.roundToPx(), y.roundToInt() + 12.dp.roundToPx()) }.background(if (r.match == null) Colors.Sidebar else Colors.Highlight, RoundedCornerShape(8.dp)).padding(11.dp, 6.dp).testTag("size-label")) { Label("${p.page.rect.width / 100} × ${p.page.rect.height / 100} mm${r.match?.let { ", $it" }.orEmpty()}", size = 15.sp, weight = FontWeight.SemiBold, color = if (r.match == null) Colors.Text else Colors.OnHighlight, maxLines = 1) } }
    SelectionBar(m, tab); VersionMarks(m, tab); TextEditor(m, tab); PasteButton(m, tab)
    // The buttons after the last page (PAGE-8).
    val density = LocalDensity.current; val w = with(density) { (21000 * v.scale).toFloat().toDp() }.coerceIn(240.dp, 880.dp)
    val left = c.width / 2f - with(density) { w.toPx() } / 2; val top = (c.layout.height * v.scale + v.y + c.afterLast).toFloat()
    if (c.pull > .15f) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 70.dp).background(if (c.pull >= 1f) Colors.Highlight else Colors.Card, RoundedCornerShape(20.dp)).padding(16.dp, 9.dp)) { Label(if (c.pull >= 1f) "Let go to add ${nextPageName(m, tab)}" else "Pull up to add ${nextPageName(m, tab)}", size = 15.sp, weight = FontWeight.SemiBold, color = if (c.pull >= 1f) Colors.OnHighlight else Colors.Text) }
    if (c.layout.pages.isEmpty()) EmptyNote(m, tab, panels)
    else if (top < c.height) Row(Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) }.width(w), Arrangement.spacedBy(10.dp)) {
        DashedButton("Add ${nextPageName(m, tab)}", Icons.Plus, { addNextPage(m, tab) }, Modifier.weight(1f).height(82.dp).testTag("add-page"))
        DashedButton("Other page type", Icons.Files, { pageTypeDialog(m, tab) }, Modifier.width(if (w > 500.dp) 210.dp else 120.dp).height(82.dp))
    }
}

private fun nextPageName(m: AppModel, tab: NoteTab): String = when (tab.note.pages.value.lastOrNull()?.type) { null -> "a page"; PageType.A4 -> "A4 page"; PageType.Endless -> "endless page"; PageType.Custom -> "custom page"; PageType.Slide -> nextSlideName(m, tab) }

@Composable
private fun BoxScope.EmptyNote(m: AppModel, tab: NoteTab, panels: NotePanels) = Column(Modifier.align(Alignment.Center).widthIn(max = 520.dp).padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
    Label("No pages yet", size = 22.sp, weight = FontWeight.Bold)
    Label(if (panels.side == "slides") "Choose the slides you want ${if (LocalRoom.current.tight) "below" else "on the right"}. Each one gets its own page." else "Add a page to start writing.", color = Colors.Quiet, align = TextAlign.Center, lineHeight = 24.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { AppButton("Add a page", { pageTypeDialog(m, tab) }, icon = Icons.Plus, kind = ButtonKind.Primary); AppButton("Choose slides", { openSlides(m, tab) }, icon = Icons.Presentation) }
}

/** Sits on the lower edge of an endless page, half on the paper and half below it, and is zoomed with it: makes the page longer (PAGE-14). */
@Composable
private fun LongerButton(tab: NoteTab, p: PlacedPage) {
    val c = tab.controller; val r = p.page.rect; val scale = c.view.scale; val density = LocalDensity.current
    fun units(n: Int): Dp = with(density) { (n * scale).toFloat().toDp() }
    val w = units(NoteController.PLUS_WIDTH); val h = units(NoteController.PLUS_HEIGHT); if (w < 8.dp) return
    val x = c.originX(p) + (r.centerX * scale).toFloat(); val edge = c.originY(p) + (r.y1 * scale).toFloat()
    // On the paper only the button itself can be hit, so one can write next to it. Below the paper a little more, but nothing of the next page.
    val under = max(h / 2, min(24.dp, units(NoteLayout.GAP) - 1.dp)); val top = (edge - with(density) { h.toPx() } / 2).roundToInt()
    Pressable({ growPage(tab, p.page) }, Modifier.offset { IntOffset(x.roundToInt() - w.roundToPx() / 2, top) }.size(w, h / 2 + under).testTag("longer-${p.page.id}"), "Make this page longer", hover = Color.Transparent, align = Alignment.TopCenter) {
        Box(Modifier.size(w, h).background(Color(0xFFD8E3FF), RoundedCornerShape(h / 2)).testTag("longer-seen"), Alignment.Center) { Icon(Icons.Plus, h * .75f, Colors.Handle) }
    }
}

fun growPage(tab: NoteTab, p: PageState) { Edits.longer(p)?.let { tab.note.edit(listOf(pageDraft(p, Change.PageRect(it, tab.note.seen)))) } }

/** A blue square on an edge or corner. Drag it, or move it with the arrow keys (PAGE-3). */
@Composable
private fun Handle(m: AppModel, tab: NoteTab, p: PlacedPage, sides: String) {
    val c = tab.controller; val scale = c.view.scale; val r = p.page.rect
    val x = c.originX(p) + ((if ('w' in sides) r.x0 else if ('e' in sides) r.x1 else r.centerX) * scale).toFloat(); val y = c.originY(p) + ((if ('n' in sides) r.y0 else if ('s' in sides) r.y1 else r.centerY) * scale).toFloat()
    val source = remember { MutableInteractionSource() }; val hasFocus by source.collectIsFocusedAsState(); val focused = hasFocus && LocalKeyboardUse.current.active; val hovered by source.collectIsHoveredAsState()
    val page by rememberUpdatedState(p.page); val place = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    // Measured in the window: the handle itself moves with the edge, in whole pixels, and would answer its own movement forever.
    fun inWindow(o: Offset) = place[0]?.takeIf { it.isAttached }?.localToRoot(o) ?: o
    fun finish() { if (c.endResize()) m.toasts.show("Everything outside the page was deleted.", "Undo") { undo(m, tab) } }
    // The square belongs to the page and is zoomed with it (2 mm). The invisible area around it is large enough for a finger, but smaller from far away.
    val size = with(LocalDensity.current) { ((if (focused) 310 else 215) * scale).toFloat().toDp() }; val reach = max((44 * c.zoom).toFloat().dp.coerceIn(28.dp, 44.dp), size + 8.dp); val line = size / 6
    Box(
        Modifier.offset { IntOffset(x.roundToInt() - reach.roundToPx() / 2, y.roundToInt() - reach.roundToPx() / 2) }.size(reach).onGloballyPositioned { place[0] = it }.testTag("handle-$sides-${page.id}")
            .semantics { contentDescription = "Move the ${sideNames(sides)} edge of the page. Drag, or use the arrow keys" }
            .hoverable(source).onKeyEvent { e ->
                val (dx, dy) = when (e.key) { Key.DirectionLeft -> -500 to 0; Key.DirectionRight -> 500 to 0; Key.DirectionUp -> 0 to -500; Key.DirectionDown -> 0 to 500; else -> return@onKeyEvent false }
                if (e.type == KeyEventType.KeyDown) { c.startResize(page, sides); c.resizeBy(dx, dy, false); finish() }; true
            }.focusable(interactionSource = source)
            .pointerInput(p.page.id, sides) {
                awaitEachGesture {
                    val down = awaitFirstDown(); val finger = down.type == PointerType.Touch
                    // A finger that starts here usually wants to scroll. Only after holding still for a moment it moves the edge.
                    val scrolls = finger && withTimeoutOrNull(260) { while (true) { val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (!e.pressed || (e.position - down.position).getDistance() > viewConfiguration.touchSlop) break } } != null
                    if (scrolls) {
                        val speed = androidx.compose.ui.input.pointer.util.VelocityTracker(); val start = c.view
                        while (true) { val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if (!e.pressed) break; c.panBy(e.position.x - down.position.x, e.position.y - down.position.y); speed.addPosition(e.uptimeMillis, Offset((c.view.x - start.x).toFloat(), (c.view.y - start.y).toFloat())); e.consume() }
                        speed.calculateVelocity().let { v -> if (abs(v.y) > 200) c.fling(v.x, v.y) }
                        return@awaitEachGesture
                    }
                    var started = false; val from = inWindow(down.position); var ended = false
                    if (finger) { started = true; c.startResize(page, sides) }
                    while (true) {
                        val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!e.pressed) { ended = true; break }
                        val way = inWindow(e.position) - from
                        if (!started && way.getDistance() > 2.dp.toPx()) { started = true; c.startResize(page, sides) }
                        if (started) { c.resizeBy((way.x / c.view.scale).roundToInt(), (way.y / c.view.scale).roundToInt()); e.consume() }
                    }
                    if (started) { if (ended) finish() else c.cancelResize() }
                }
            },
        Alignment.Center,
    ) { Box(Modifier.size(size).background(if (hovered || focused) Colors.Handle else Color.White, RoundedCornerShape(size / 5)).border(line, if (focused) Colors.Text else Colors.Handle, RoundedCornerShape(size / 5))) }
}
