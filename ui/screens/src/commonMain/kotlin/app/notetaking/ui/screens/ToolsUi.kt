package app.notetaking.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.notetaking.application.PickedFile
import app.notetaking.application.Pick
import app.notetaking.application.Place
import app.notetaking.application.newId
import app.notetaking.domain.edit.*
import app.notetaking.domain.geometry.*
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.InkOutline
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.model.*
import app.notetaking.domain.model.Shape
import app.notetaking.domain.shape.ShapeKind
import app.notetaking.domain.shape.ShapeLibrary
import app.notetaking.ui.canvas.*
import app.notetaking.ui.design.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.*

/** Drop files from Windows onto the page (IMG-1). Does nothing on the tablet. */
expect fun Modifier.dropFiles(onDrop: (List<PickedFile>, Offset) -> Unit): Modifier

// ---- images

/** Puts a picture on the page: at the pointer, or in the middle of the view. */
fun addPicture(m: AppModel, tab: NoteTab, file: PickedFile, at: Offset? = null) = m.run("The image could not be added.", "adding an image") {
    val c = tab.controller; val files = m.s.files
    val size = withContext(m.s.workers) { pictureSize(file.path) } ?: throw app.notetaking.application.errors.ExpectedProblem("“${file.name}” is not an image that can be read. Nothing was changed.")
    val ref = m.toasts.during("Adding “${file.name}”…", 400) { w -> files.add(file.path, file.name.substringAfterLast('.', "png"), w::at) }
    val x = at?.x ?: (c.width / 2f); val y = at?.y ?: (c.height / 2f)
    val p = c.layout.at(c.docX(x), c.docY(y)) ?: c.layout.pages.getOrNull(c.currentPage) ?: return@run m.toasts.show("Add a page first.")
    val r = p.page.rect; var w = size.width * 26.46; var h = size.height * 26.46
    val k = minOf(1.0, r.width * .6 / w, maxOf(6000.0, c.height / c.view.scale * .6) / h); w *= k; h *= k
    val cx = (c.docX(x) - p.x).coerceIn(r.x0 + min(w / 2, r.width / 2.0), r.x1 - min(w / 2, r.width / 2.0)); val cy = (c.docY(y) - p.y).coerceIn(r.y0.toDouble(), r.y1.toDouble())
    val id = newId(); val box = IntRect((cx - w / 2).roundToInt(), (cy - h / 2).roundToInt(), (cx + w / 2).roundToInt(), (cy + h / 2).roundToInt())
    tab.note.loadPage(p.page.id)
    tab.note.edit(c.preparePage(p.page, min(box.y1, r.y1)) + Draft(tab.note.id, p.page.id, id, Change.ObjectAdd(c.nextZ(), Content(image = Image(ref, box)), pageRect = p.page.rectOp)))
    // Ready to be moved.
    c.tool = Tool.Lasso; c.select.selectIds(p.page.id, listOf(id))
}

fun addImage(m: AppModel, tab: NoteTab): Unit = m.show { close ->
    fun choose() { close(); m.run("The image could not be added.", "choosing an image") { m.choose(Pick.Image).forEach { addPicture(m, tab, it) } } }
    AppDialog("Add an image", close, buttons = { AppButton("Cancel", close) }) {
        DashedButton("Choose an image", Icons.Image, ::choose, Modifier.fillMaxWidth().height(110.dp))
        if (m.s.platform.isTablet) AppButton("Take a photo", { close(); m.run("The photo could not be added.", "taking a photo") { m.s.platform.takePhoto()?.let { addPicture(m, tab, it) } } }, Modifier.fillMaxWidth(), Icons.Camera)
        AppButton("Paste from the clipboard", { close(); paste(m, tab) }, Modifier.fillMaxWidth(), Icons.ClipboardPaste)
        Quiet(if (m.s.platform.isTablet) "The original stays as it is." else "You can also paste one with Ctrl+V or drag a file onto the page.", maxLines = 2)
    }
}

// ---- copy, cut and paste (OBJ-2, OBJ-3)

/** What was copied, with everything needed to put it on another page or into another note. */
class Clip(val objects: List<ObjectState>, val box: IntRect)

fun copySelection(m: AppModel, tab: NoteTab, cut: Boolean = false) {
    val c = tab.controller; val s = c.select.selection ?: return
    val objects = Selecting.contents(s.picked).sortedWith(ObjectState.DRAW_ORDER); m.clip = Clip(objects, s.box)
    m.run("The picture for other apps could not be made.", "copying") {
        val area = s.box.grow(100); val width = (area.width * 0.12).roundToInt().coerceIn(200, 3000); val page = c.page(s.page)
        val loaded = Loaded.of(c.pictures(), null, objects, area, width.toDouble() / area.width)
        m.s.platform.copyPicture(withContext(m.s.workers) { ObjectPainter({ loaded }, c.texts).picture(page?.copy(made = null), objects, area, width, grid = false).toPng() })
    }
    if (cut) c.select.delete()
    m.toasts.show(if (cut) "Cut" else "Copied")
}

/** A copy right next to the selection, ready to be moved. The clipboard stays as it is (OBJ-10). */
fun duplicate(m: AppModel, tab: NoteTab) = m.run("The selection could not be duplicated.", "duplicating") {
    val c = tab.controller; val s = c.select.selection ?: return@run; val p = c.page(s.page) ?: return@run
    val objects = Selecting.contents(s.picked); val first = objects.first().bounds; val there = tab.note.objects(s.page)?.shown.orEmpty().mapTo(HashSet()) { it.bounds }
    val (dx, dy) = Edits.beside(s.box, p.rect, p.type == PageType.Endless || p.isBoard) { x, y -> IntRect(first.x0 + x, first.y0 + y, first.x1 + x, first.y1 + y) in there }
    val drafts = Edits.copies(objects, p, Affine.move(dx.toDouble(), dy.toDouble()), ::newId, c.nextZ())
    tab.note.edit(c.preparePage(p, s.box.y1 + dy) + drafts); c.select.selectIds(s.page, drafts.map { it.target })
}

fun paste(m: AppModel, tab: NoteTab, at: Offset? = null) = m.run("Pasting did not work.", "pasting") {
    val c = tab.controller; val clip = m.clip
    if (clip == null || !m.s.platform.ownsClipboard) { val f = m.s.platform.pastePicture(); if (f != null) { addPicture(m, tab, f, at ?: c.pointer?.let { Offset(it.first, it.second) }); return@run }
        val t = m.s.platform.pasteText(); if (!t.isNullOrBlank()) { addText(m, tab, t, at ?: c.pointer?.let { Offset(it.first, it.second) }); return@run } }
    if (clip == null) { m.toasts.show("There is nothing to paste."); return@run }
    val where = at ?: c.pointer?.let { Offset(it.first, it.second) } ?: Offset(c.width / 2f, c.height / 2f)
    val p = c.layout.at(c.docX(where.x), c.docY(where.y)) ?: c.layout.pages.getOrNull(c.currentPage) ?: return@run m.toasts.show("Add a page first.")
    val r = p.page.rect; val x = (c.docX(where.x) - p.x - clip.box.width / 2.0).coerceIn(r.x0.toDouble(), maxOf(r.x0, r.x1 - clip.box.width).toDouble()); val y = (c.docY(where.y) - p.y - clip.box.height / 2.0).coerceIn(r.y0.toDouble(), maxOf(r.y0, r.y1 - clip.box.height).toDouble())
    tab.note.loadPage(p.page.id)
    val drafts = Edits.copies(clip.objects, p.page, Affine.move(x - clip.box.x0, y - clip.box.y0), ::newId, c.nextZ())
    tab.note.edit(c.preparePage(p.page, (y + clip.box.height).toInt()) + drafts)
    c.tool = Tool.Lasso; c.select.selectIds(p.page.id, drafts.map { it.target })
}

/** Text from another app becomes a text box of its own (OBJ-9). */
private suspend fun addText(m: AppModel, tab: NoteTab, pasted: String, at: Offset?) {
    val c = tab.controller; val text = pasted.replace("\r\n", "\n").replace('\r', '\n').trim('\n')
    if (text.length > LONGEST_PASTE) throw app.notetaking.application.errors.ExpectedProblem("This text is too long for one text box. Copy a shorter part. Nothing was changed.")
    val x = at?.x ?: (c.width / 2f); val y = at?.y ?: (c.height / 2f)
    val p = c.layout.at(c.docX(x), c.docY(y)) ?: c.layout.pages.getOrNull(c.currentPage) ?: return m.toasts.show("Add a page first.")
    val r = p.page.rect; val rich = RichText(text, size = m.textSize, color = 0xFF1B2233.toInt()); val w = min(if (text.length > 200) min(r.width, app.notetaking.domain.geometry.A4_WIDTH) * 3 / 4 else TextBox.DEFAULT_WIDTH, r.width - 400)
    val texts = m.texts; val h = withContext(m.s.workers) { texts?.height(rich, w) } ?: 1000
    val x0 = (c.docX(x) - p.x - w / 2.0).roundToInt().coerceIn(r.x0, max(r.x0, r.x1 - w)); val y0 = (c.docY(y) - p.y - h / 2.0).roundToInt().coerceIn(r.y0, max(r.y0, r.y1 - h))
    tab.note.loadPage(p.page.id); val id = newId()
    tab.note.edit(c.preparePage(p.page, y0 + h) + Draft(tab.note.id, p.page.id, id, Change.ObjectAdd(c.nextZ(), Content(text = TextBox(x0, y0, w, rich, h)), pageRect = p.page.rectOp)))
    c.tool = Tool.Lasso; c.select.selectIds(p.page.id, listOf(id))
}
private const val LONGEST_PASTE = 20_000

/** Holding a finger on the page offers to paste right there (OBJ-9). */
@Composable
fun PasteButton(m: AppModel, tab: NoteTab) {
    val c = tab.controller; val (x, y) = c.holdAt ?: return; var width by remember { mutableIntStateOf(0) }; val up = with(LocalDensity.current) { 76.dp.toPx() }; val down = with(LocalDensity.current) { 32.dp.toPx() }
    Box(Modifier.offset { IntOffset((x - width / 2).roundToInt().coerceIn(8, maxOf(8, c.width - width - 8)), (if (y - up > 8) y - up else y + down).roundToInt()) }.onSizeChanged { width = it.width }
        .background(Colors.Card, RoundedCornerShape(12.dp)).border(1.dp, Colors.Line, RoundedCornerShape(12.dp)).padding(3.dp).testTag("paste-here")) {
        Pressable({ c.holdAt = null; paste(m, tab, Offset(x, y)) }, Modifier.height(MinTouch), "Paste here", round = 9.dp) { Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Icons.ClipboardPaste, 20.dp, Colors.Text); Label("Paste", weight = FontWeight.SemiBold) } }
    }
}

// ---- the small toolbar at a selection

@Composable
fun SelectionBar(m: AppModel, tab: NoteTab) {
    val c = tab.controller; val s = c.select.selection ?: return; val p = c.layout.find(s.page) ?: return
    if (c.penIsDown || c.select.lift != null) return
    val x = c.originX(p) + (s.box.centerX * c.view.scale).toFloat(); val density = LocalDensity.current
    val above = c.originY(p) + (s.box.y0 * c.view.scale).toFloat() - with(density) { 112.dp.toPx() }; val below = c.originY(p) + (s.box.y1 * c.view.scale).toFloat() + with(density) { 28.dp.toPx() }
    var width by remember { mutableIntStateOf(0) }; val one = s.single
    Row(
        Modifier.offset { IntOffset((x - width / 2).roundToInt().coerceIn(8, maxOf(8, c.width - width - 8)), (if (above > 8) above else min(below, c.height - 60.dp.toPx())).roundToInt()) }.onSizeChanged { width = it.width }
            .background(Colors.Card, RoundedCornerShape(12.dp)).border(1.dp, Colors.Line, RoundedCornerShape(12.dp)).padding(3.dp).testTag("selection-bar"),
    ) {
        if (one?.content?.text != null) IconButton(Icons.Pencil, "Edit the text", { val o = one; c.select.clear(); c.tool = Tool.Text; startText(m, tab, p.page, o) }, color = Colors.Text)
        IconButton(Icons.Copy, "Copy", { copySelection(m, tab) }, color = Colors.Text, shortcut = "Ctrl+C")
        IconButton(Icons.CopyPlus, "Duplicate", { duplicate(m, tab) }, color = Colors.Text, shortcut = "Ctrl+D")
        IconButton(Icons.Scissors, "Cut", { copySelection(m, tab, true) }, color = Colors.Text, shortcut = "Ctrl+X")
        IconButton(Icons.Shapes, "Save to My shapes", { saveShape(m, s) }, color = Colors.Text)
        IconButton(Icons.Trash2, "Delete", { c.select.delete() }, color = Colors.Bad, shortcut = "Delete")
    }
}

/** A selection becomes a shape that can be used again, on both devices (OBJ-5). */
fun saveShape(m: AppModel, s: Selection) = m.run("The shape could not be saved.", "saving a shape") {
    val contents = Selecting.contents(s.picked).sortedWith(ObjectState.DRAW_ORDER).flatMap { o ->
        val content = o.currentContent()
        // Saved shapes have no transform and no erased parts of their own: both are worked into the points.
        when {
            content.ink != null -> o.visibleLines().map { l -> Content(ink = content.ink!!.copy(points = Bytes(app.notetaking.domain.ink.InkCodec.encode(l.transformed(o.transform))))) }
            content.shape != null && o.erased.isEmpty -> listOf(Content(shape = content.shape!!.let { x -> x.copy(corners = x.corners.chunked(2).flatMap { (a, b) -> listOf(o.transform.x(a.toDouble(), b.toDouble()).roundToInt(), o.transform.y(a.toDouble(), b.toDouble()).roundToInt()) }, width = maxOf(1, (x.width * o.transform.scale).roundToInt())) }))
            content.shape != null -> o.visibleLines().map { l -> Content(ink = Ink(content.shape!!.color, Bytes(app.notetaking.domain.ink.InkCodec.encode(l.transformed(o.transform))), 0)) }
            content.image != null -> listOf(Content(image = content.image!!.copy(rect = o.transform.bounds(content.image!!.rect))))
            else -> listOf(Content(text = content.text!!.let { t -> val b = o.transform.bounds(IntRect(t.x, t.y, t.x + t.width, t.y + 1)); t.copy(x = b.x0, y = b.y0) }))
        }
    }
    m.s.organizer.savedShape("My shape", contents); m.toasts.show("Saved to “My shapes”")
}

// ---- the panel with the shapes (OBJ-4)

@Composable
fun Panel(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Column((if (LocalRoom.current.tight) Modifier.fillMaxWidth() else Modifier.width(if (LocalNarrow.current) 280.dp else 340.dp)).fillMaxHeight().background(Colors.Screen).padding(14.dp).testTag("side-panel"), Arrangement.spacedBy(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Label(title, Modifier.weight(1f), 18.sp, FontWeight.Bold, maxLines = 1); IconButton(Icons.X, "Close", close, size = 20.dp) }
    content()
}

@Composable
fun ShapesPanel(m: AppModel, tab: NoteTab, close: () -> Unit) = Panel("Shapes", close) {
    val c = tab.controller; val library by m.store.library.collectAsState()
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        for (set in ShapeLibrary.SETS) { Quiet(set.title, Modifier.padding(top = 4.dp)); ShapeGrid(set.shapes) { k -> ShapeButton(k.label, c.tool == Tool.Place(k.key), { c.tool = Tool.Place(k.key) }) { ShapePicture(k) } } }
        Quiet("My shapes", Modifier.padding(top = 4.dp))
        val mine = library.children(null, NodeType.Shape)
        ShapeGrid(mine + null) { n ->
            if (n == null) Pressable({ c.select.selection?.let { saveShape(m, it) } ?: run { c.tool = Tool.Lasso; m.toasts.show("Select a drawing with the lasso first, then save it here.") } }, Modifier.fillMaxWidth().height(62.dp).dashedBorder(Colors.Quiet, 10.dp), "Save a shape") { Icon(Icons.Plus, 20.dp) }
            else {
                val objects = n.made!!.value.objects; val on = (c.tool as? Tool.PlaceSaved)?.id == n.id
                ShapeButton("My shape", on, { if (on) savedShapeDialog(m, n) else c.tool = Tool.PlaceSaved(n.id, objects) }) { SavedPicture(m, n) }
            }
        }
        Quiet("Pick one and drag on the page to place it. Press one of your own shapes twice to rename or delete it.", Modifier.padding(top = 4.dp), 4)
    }
}

fun savedShapeDialog(m: AppModel, n: NodeState): Unit = m.show { close -> AppDialog(n.name, close, buttons = { AppButton("Cancel", close); AppButton("Rename", { renameDialog(m, n) }, icon = Icons.Pencil); AppButton("Move to bin", { close(); m.delete(n) }, icon = Icons.Trash2, kind = ButtonKind.Destructive) }) { Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) { SavedPicture(m, n, 100.dp) } } }

@Composable
private fun <T> ShapeGrid(items: List<T>, cell: @Composable (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (row in items.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (i in row) Box(Modifier.weight(1f)) { cell(i) }; repeat(4 - row.size) { Spacer(Modifier.weight(1f)) } } }

@Composable
private fun ShapeButton(label: String, on: Boolean, onClick: () -> Unit, picture: @Composable () -> Unit) = Pressable(onClick, Modifier.fillMaxWidth().height(62.dp), label, background = if (on) Colors.Active else Colors.Card, hover = if (on) Colors.Active else Colors.Card, border = BorderStroke(1.dp, if (on) Colors.Active else Colors.Line), hoverBorder = Colors.Highlight) { picture() }

@Composable
private fun ShapePicture(k: ShapeKind) {
    val path = remember(k) { val s = ComposePathSink(); val o = InkOutline(); for (l in ShapeLibrary.lines(Shape(k.key, if (k.key in ShapeLibrary.STRAIGHT) k.corners.flatMap { listOf((it.first * 1000).toInt(), (it.second * 1000).toInt()) } else ShapeLibrary.place(k, 0, 0, 1000, 1000), 0, 46))) o.buildStraight(l, s, 2f); s.path }
    Canvas(Modifier.size(36.dp)) { val z = size.width / 1000; withTransform({ scale(z, z, Offset.Zero) }) { drawPath(path, Colors.Text) } }
}

@Composable
private fun SavedPicture(m: AppModel, n: NodeState, size: Dp = 40.dp) {
    val image by produceState<ImageBitmap?>(null, n.id) {
        value = withContext(m.s.workers) { val o = n.made!!.value.objects.mapIndexed { i, c -> ObjectState("s$i", content = c, added = Stamp(0, OpId("s", 0)), z = i.toLong()) }; val b = o.map { it.bounds }.unionAll()?.grow(60) ?: return@withContext null; val side = maxOf(b.width, b.height)
            ObjectPainter({ m.pictures }, { m.texts }).picture(null, o, IntRect(b.centerX - side / 2, b.centerY - side / 2, b.centerX + side / 2, b.centerY + side / 2), 160, grid = false).forScreen() }
    }
    Canvas(Modifier.size(size)) { image?.let { drawImage(it, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt())) } }
}

// ---- typed text

/** The text box that is open for typing. */
class TextEditing(val page: Id, val id: Id, x: Int, y: Int, width: Int, text: RichText, var exists: Boolean) {
    var box by mutableStateOf(IntRect(x, y, x + width, y + 1000)); var text by mutableStateOf(text)
    /** What the keyboard writes into. [text] always has the same letters, and also their looks. */
    val field = TextFieldState(text.text, TextRange(text.text.length))
    /** The look for the next letters, when the user changed it without selecting anything. */
    var next by mutableStateOf<Look?>(null)
    /** The second row of buttons is open. */
    var lists by mutableStateOf(false)
    /** The versions of the text that this one was made from. One that arrives meanwhile is not replaced (MERGE-5). */
    var known: Set<OpId> = emptySet()
    var saved: RichText? = if (exists) text else null; var firstSave = true; var transform by mutableStateOf(Affine.IDENTITY)
    /** The height that the user wants, or 0 when the box is as tall as its text (TXT-5). */
    var tall by mutableStateOf(0)
    /** How tall the box is on the screen right now. While typing, it is ahead of what is saved. */
    var shown by mutableStateOf(1000)
    /** Where the letters are, for finding the cursor. */
    var letters: () -> androidx.compose.ui.text.TextLayoutResult? = { null }
}

/** Pressing a text box edits it, pressing anywhere else makes a new one (TXT-2). While it is open, its frame moves it and changes its size (TXT-5). */
fun pressText(m: AppModel, tab: NoteTab, page: PageState, x: Double, y: Double) {
    if (tab.text != null) { finishText(m, tab); return }
    val hit = tab.note.objects(page.id)?.near(IntRect(x.toInt() - 1, y.toInt() - 1, x.toInt() + 1, y.toInt() + 1))?.lastOrNull { it.content?.text != null }
    if (hit != null && hit.text.sorted.size > 1) { chooseVersionDialog(m, tab.note.id, listOf(hit.id)); return }
    startText(m, tab, page, hit, x, y)
}

fun startText(m: AppModel, tab: NoteTab, page: PageState, o: ObjectState?, x: Double = 0.0, y: Double = 0.0) {
    val e = if (o != null) { val b = o.box!!; TextEditing(page.id, o.id, b.x0, b.y0, b.width, o.text.sorted.first().value, true).also { it.transform = o.transform; it.box = b; it.shown = b.height; it.tall = m.texts?.let { t -> TextFrame.chosen(b.height, t.height(it.text, b.width)) } ?: 0; it.known = o.text.versions.keys } }
        else { val w = min(TextBox.DEFAULT_WIDTH, page.rect.width - 400); val left = (x.toInt() - TextBox.PAD_X).coerceIn(page.rect.x0, max(page.rect.x0, page.rect.x1 - w)); TextEditing(page.id, newId(), left, y.toInt() - 580, w, RichText(size = m.textSize, color = 0xFF1B2233.toInt()), false) }
    tab.text = e
    if (o != null) tab.controller.hide(page.id, setOf(o.id))
}

/** Saves what was typed so far. Everything typed in one go is one step for undo. */
fun saveText(m: AppModel, tab: NoteTab, e: TextEditing) {
    val p = tab.controller.page(e.page) ?: return; val o = tab.note.objects(e.page)?.get(e.id); if (e.text == e.saved) return
    val height = max(m.texts?.height(e.text, e.box.width) ?: e.box.height, e.tall); e.box = e.box.copy(y1 = e.box.y0 + height)
    if (!e.exists) {
        if (e.text.text.isBlank()) return
        val made = tab.note.edit(tab.controller.preparePage(p, e.box.y1) + Draft(p.note, p.id, e.id, Change.ObjectAdd(tab.controller.nextZ(), Content(text = TextBox(e.box.x0, e.box.y0, e.box.width, e.text, height)), pageRect = p.rectOp)))
        e.known = setOf(made.last().id); e.exists = true; e.firstSave = false; tab.controller.hide(e.page, setOf(e.id))
    } else if (o != null) {
        e.known = e.known + tab.note.edit(listOfNotNull(objectDraft(o, Change.TextSet(e.text, o.text.versions.keys.filter { it in e.known })), if (o.box?.height != height) objectDraft(o, Change.ObjectShape(box = e.box, pageRect = p.rectOp)) else null), join = !e.firstSave).first().id; e.firstSave = false
    }
    e.saved = e.text
}

fun finishText(m: AppModel, tab: NoteTab) {
    val e = tab.text ?: return
    val o = tab.note.objects(e.page)?.get(e.id)
    if (e.text.text.isBlank()) { if (e.exists && o != null) tab.note.edit(listOf(objectDraft(o, Change.ObjectDelete(o.text.versions.keys.filter { it in e.known }))), join = !e.firstSave) } else saveText(m, tab, e)
    tab.text = null; tab.controller.show(e.page)
}

/** The box itself, exactly where and how it is on the page, but with a cursor. */
@Composable
fun TextEditor(m: AppModel, tab: NoteTab) {
    val e = tab.text ?: return; val c = tab.controller; val p = c.layout.find(e.page) ?: return; val texts = m.texts ?: return
    val focus = remember(e.id) { FocusRequester() }
    LaunchedEffect(e.id) { focus.requestFocus() }
    LaunchedEffect(e.id) {
        // Moving the cursor ends a look that was only chosen for the next letters. Undo in the field itself comes in here too.
        var seen = e.field.selection to e.field.text.toString()
        snapshotFlow { e.field.selection to e.field.text.toString() }.collect { now -> if (now.second == seen.second && now.first != seen.first) e.next = null; seen = now; e.follow() }
    }
    // At the latest half a second after the last key (TXT-3).
    LaunchedEffect(e.text) { delay(400); if (tab.text === e) saveText(m, tab, e) }
    // Someone who types without a pause does not have to wait for one.
    LaunchedEffect(e.id) { while (true) { delay(1500); if (tab.text === e) saveText(m, tab, e) } }
    DisposableEffect(e.id) { onDispose { if (tab.text === e) finishText(m, tab) } }
    val scale = c.view.scale.toFloat(); val real = LocalDensity.current.density; val look = e.next ?: TextEdits.lookAt(e.text, e.field.selection.min)
    val x = c.originX(p) + (e.transform.x(e.box.x0.toDouble(), e.box.y0.toDouble()) * scale).toFloat(); val y = c.originY(p) + (e.transform.y(e.box.x0.toDouble(), e.box.y0.toDouble()) * scale).toFloat()
    val k = scale * e.transform.scale.toFloat(); val angle = atan2(e.transform.b, e.transform.a) * 180 / PI
    // Inside, one pixel is one unit of the page, so that lines break as they do on the page.
    // The line with the cursor stays above the keyboard, also when the box is far down on the page (NOTE-5).
    LaunchedEffect(c.height, e.field.selection, e.shown) {
        withFrameNanos {}; val l = e.letters() ?: return@LaunchedEffect; val at = e.field.selection.max.coerceIn(0, l.layoutInput.text.length); val r = l.getCursorRect(at); val top = e.box.y0 + TextBox.PAD_Y
        c.reveal(e.page, e.transform.y(e.box.x0.toDouble(), top + r.top.toDouble()), e.transform.y(e.box.x0.toDouble(), top + r.bottom.toDouble() + TextBox.PAD_Y))
    }
    CompositionLocalProvider(LocalDensity provides Density(real / k, k / real)) {
        Box(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.graphicsLayer { transformOrigin = TransformOrigin(0f, 0f); scaleX = k; scaleY = k; rotationZ = angle.toFloat() }.wrapContentSize(Alignment.TopStart, unbounded = true)) {
            TextFrameBox(m, tab, e) { BasicTextField(
                e.field, Modifier.onSizeChanged { e.shown = it.height }.layoutWidth(e.box.width, e.tall).focusRequester(focus).onPreviewKeyEvent { textKey(e, look, it) }.testTag("text-editor"),
                // Within the same step as the key, so that nothing is lost however fast the keys come.
                inputTransformation = { typed(e) },
                onTextLayout = { e.letters = it }, textStyle = texts.style(e.text), cursorBrush = SolidColor(Colors.Handle),
                outputTransformation = { show(texts.shown(e.text, e.box.width), e.text.text) },
                decorator = { field -> Box(Modifier.drawBox().paddingUnits(TextBox.PAD_X, TextBox.PAD_Y)) { field() } },
            ) }
        }
    }
    TextBar(e, look, (x).roundToInt(), y.roundToInt(), c)
}

/** Sizes in page units: the density around the editor is not made for them. */
private fun Modifier.layoutWidth(w: Int, tall: Int) = layout { m, _ -> val q = m.measure(Constraints(minWidth = w, maxWidth = w, minHeight = tall)); layout(q.width, q.height) { q.place(0, 0) } }
private fun Modifier.paddingUnits(x: Int, y: Int) = layout { m, c -> val q = m.measure(c.offset(-2 * x, -2 * y)); layout(q.width + 2 * x, q.height + 2 * y) { q.place(x, y) } }
private fun Modifier.drawBox() = drawBehind { drawIntoCanvas { ComposeTexts.frame(it, 0f, 0f, size.width, size.height, Paint().apply { isAntiAlias = true }) } }

/** How it is laid out. Every letter stays at its place, and only the additional space at the end does not exist in the text. */
private fun TextFieldBuffer.show(shown: androidx.compose.ui.text.AnnotatedString, text: String) {
    // Between a key and the next frame both can differ for a moment.
    if (toString() != text) return
    for (i in text.indices) if (shown.text[i] != text[i]) replace(i, i + 1, shown.text[i].toString())
    if (shown.length > text.length) append(shown.text.substring(text.length))
    for (x in shown.spanStyles) addStyle(x.item, x.start, x.end)
    for (x in shown.paragraphStyles) addStyle(x.item, x.start, x.end)
}

/** Changes that do not come from the keyboard. */
private fun TextEditing.put(r: Edited) { text = r.text; field.edit { if (toString() != r.text.text) replace(0, length, r.text.text); selection = TextRange(r.from, r.to) } }
/** Takes over what the field changed by itself, for example with its own undo. */
private fun TextEditing.follow() { val now = field.text.toString(); if (now != text.text) text = TextEdits.typed(text, now, Look()) }
private fun TextEditing.restyle(look: Look, f: (Look) -> Look) { val s = field.selection; if (s.collapsed) next = f(look) else text = TextEdits.style(text, s.min, s.max, f) }

/** Tab and Shift+Tab as in Word (TXT-4), Ctrl+B and Ctrl+I. */
private fun textKey(e: TextEditing, look: Look, k: KeyEvent): Boolean {
    val s = e.field.selection; val plain = !k.isAltPressed && !k.isMetaPressed
    when {
        k.key == Key.Tab && plain && !k.isCtrlPressed -> if (k.type == KeyEventType.KeyDown) e.put(Lists.tab(e.text, s.min, s.max, k.isShiftPressed, look))
        k.key == Key.B && plain && k.isCtrlPressed -> if (k.type == KeyEventType.KeyDown) e.restyle(look) { it.copy(bold = !look.bold) }
        k.key == Key.I && plain && k.isCtrlPressed -> if (k.type == KeyEventType.KeyDown) e.restyle(look) { it.copy(italic = !look.italic) }
        else -> return false
    }
    return true
}

/** One step of the keyboard: what was typed, with what a list does by itself. */
private fun TextFieldBuffer.typed(e: TextEditing) {
    val before = originalText.toString(); if (e.text.text != before) e.text = TextEdits.typed(e.text, before, Look())
    val now = toString(); if (now == before) return
    val look = e.next ?: TextEdits.lookAt(e.text, originalSelection.min)
    if (!selection.collapsed) { e.text = TextEdits.typed(e.text, now, look); return }
    val r = Lists.typed(e.text, now, selection.start, look); e.text = r.text; val want = r.text.text
    if (want != now) {
        // Only the part that differs, so that the keyboard keeps its suggestions elsewhere.
        val same = now.commonPrefixWith(want).length; val end = now.substring(same).commonSuffixWith(want.substring(same)).length
        replace(same, now.length - end, want.substring(same, want.length - end)); selection = TextRange(r.from, r.to)
    }
}

@Composable
private fun TextBar(e: TextEditing, look: Look, x: Int, y: Int, c: NoteController) {
    fun change(f: (Look) -> Look) = e.restyle(look, f)
    fun list(change: (Int, Int) -> Edited) { val s = e.field.selection; e.put(change(s.min, s.max)) }
    val high = if (e.lists) 106 else 56
    var width by remember { mutableIntStateOf(0) }
    Column(Modifier.offset { IntOffset(x.coerceIn(8, maxOf(8, c.width - width - 8)), (FRAME_ABOVE * c.view.scale).toInt().let { above -> if (y - above > (high + 8).dp.toPx()) y - above - high.dp.roundToPx() else (y + (e.shown * e.transform.scale + FRAME_BELOW) * c.view.scale).toInt() + 8.dp.roundToPx() }) }.onSizeChanged { width = it.width }.background(Colors.Card, RoundedCornerShape(12.dp)).border(1.dp, Colors.Line, RoundedCornerShape(12.dp)).padding(3.dp).testTag("text-bar")
        // The keyboard stays with the text, whatever is pressed here.
        .focusProperties { canFocus = false }) {
        @Composable fun toggle(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, run: () -> Unit) = Pressable(run, Modifier.size(MinTouch), label, background = if (on) Colors.Active else Color.Transparent) { Icon(icon, 20.dp, if (on) Colors.OnActive else Colors.Text) }
        Row(verticalAlignment = Alignment.CenterVertically) {
        toggle(Icons.Bold, "Bold", look.bold) { change { it.copy(bold = !look.bold) } }; toggle(Icons.Italic, "Italic", look.italic) { change { it.copy(italic = !look.italic) } }
        toggle(Icons.Minus, "Smaller", false) { size(e, look, -1, ::change) }; toggle(Icons.Plus, "Larger", false) { size(e, look, 1, ::change) }
        toggle(Icons.List, "Lists and levels", e.lists) { e.lists = !e.lists }
        for (color in PEN_COLORS.take(4)) Pressable({ change { it.copy(color = if (color == PEN_COLORS[0]) 0 else color) } }, Modifier.size(36.dp, MinTouch), "Color ${penName(color).removeSuffix(" pen").lowercase()}") { Box(Modifier.size(20.dp).background(Color(color), RoundedCornerShape(10.dp)).border(if ((look.color.takeIf { it != 0 } ?: PEN_COLORS[0]) == color) 2.dp else 1.dp, Colors.Text, RoundedCornerShape(10.dp))) }
        }
        if (e.lists) Row(verticalAlignment = Alignment.CenterVertically) {
            val now = Lists.kindAt(e.text.text, e.field.selection.min)
            for ((kind, sign, label) in listOf(Triple(ListKind.Bullets, "•", "Bullet points"), Triple(ListKind.Numbers, "1.", "Numbers"), Triple(ListKind.Letters, "a)", "Letters"), Triple(ListKind.Arrows, "→", "Arrows"))) {
                val on = now == kind; Pressable({ list { a, b -> Lists.toggle(e.text, a, b, kind) } }, Modifier.size(MinTouch), label, background = if (on) Colors.Active else Color.Transparent, hover = if (on) Colors.Active else Colors.Hover) { Label(sign, size = 18.sp, weight = FontWeight.SemiBold, color = if (on) Colors.OnActive else Colors.Text, maxLines = 1) }
            }
            toggle(Icons.ListIndentDecrease, "One level back", false) { list { a, b -> Lists.indent(e.text, a, b, -1) } }; toggle(Icons.ListIndentIncrease, "One level deeper", false) { list { a, b -> Lists.indent(e.text, a, b, 1) } }
        }
    }
}

private val SIZES = listOf(260, 320, 380, 430, 520, 640, 800, 1000, 1300)
private fun size(e: TextEditing, look: Look, step: Int, change: ((Look) -> Look) -> Unit) {
    val now = if (look.size != 0) look.size else e.text.size; val i = SIZES.indices.minBy { abs(SIZES[it] - now) }; val next = SIZES[(i + step).coerceIn(0, SIZES.size - 1)]
    // Without a selection the whole box changes.
    if (e.field.selection.collapsed) e.text = e.text.copy(size = next, spans = e.text.spans.map { it.copy(size = 0) }) else change { it.copy(size = if (next == e.text.size) 0 else next) }
}

// ---- two versions of a text (MERGE-5)

private fun AppModel.versionName(v: Latest<RichText>) = "From ${deviceName(v.stamp.op.device)}"

/** Says which version is which, directly at the boxes. */
@Composable
fun VersionMarks(m: AppModel, tab: NoteTab) {
    val c = tab.controller; c.tiles.frame
    for (p in c.visiblePages()) for (o in tab.note.objects(p.page.id)?.near(c.visiblePart(p) ?: continue).orEmpty()) if (o.content?.text != null && o.text.sorted.size > 1) for ((i, box) in o.textBoxes(m.texts).withIndex()) {
        val (r, _) = box; val x = c.originX(p) + (o.transform.x(r.x0.toDouble(), r.y0.toDouble()) * c.view.scale).toFloat(); val y = c.originY(p) + (o.transform.y(r.x0.toDouble(), r.y0.toDouble()) * c.view.scale).toFloat()
        Pressable({ chooseVersionDialog(m, tab.note.id, listOf(o.id)) }, Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt() - 46.dp.roundToPx()) }.height(MinTouch), "Choose version", background = Color(0xFFE07B00), hover = Color(0xFFE88F26), round = 8.dp) { Label(m.versionName(o.text.sorted[i]), Modifier.padding(horizontal = 10.dp), 14.sp, FontWeight.SemiBold, Color.White, 1) }
    }
}

fun chooseVersionDialog(m: AppModel, note: Id, boxes: List<Id>): Unit = m.show { close ->
    val tab = m.tabs[note]; val o = tab?.let { t -> boxes.firstNotNullOfOrNull { id -> t.controller.layout.pages.firstNotNullOfOrNull { p -> t.note.objects(p.page.id)?.get(id) }?.takeIf { it.text.sorted.size > 1 } } }
    if (tab == null || o == null) { LaunchedEffect(Unit) { close() }; return@show }
    fun next() { val rest = boxes - o.id; if (rest.isEmpty()) close() else chooseVersionDialog(m, note, rest) }
    fun keep(v: Latest<RichText>) { tab.note.edit(listOf(objectDraft(o, Change.TextSet(v.value, o.text.versions.keys.toList())))); m.toasts.show(if (o.text.sorted.size > 2) "Version kept. The others are in version history." else "Version kept. The other one is in version history."); next() }
    AppDialog("Which version do you want to keep?", close, 640.dp, buttons = {
        AppButton(if (o.text.sorted.size > 2) "Keep all" else "Keep both", {
            val p = tab.controller.page(o.page)!!; val all = o.text.sorted; val b = o.box!!
            tab.note.edit(listOf(objectDraft(o, Change.TextSet(all[0].value, o.text.versions.keys.toList()))) + all.drop(1).mapIndexed { i, v -> Draft(p.note, p.id, newId(), Change.ObjectAdd(tab.controller.nextZ(), Content(text = TextBox(b.x0 + (b.width + ObjectState.VERSION_GAP) * (i + 1), b.y0, b.width, v.value, m.texts?.height(v.value, b.width) ?: 0)), o.transform, pageRect = p.rectOp)) }); next()
        })
    }) { Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(16.dp)) { for (v in o.text.sorted) Pressable({ keep(v) }, Modifier.weight(1f).fillMaxHeight(), m.versionName(v), background = Colors.Screen, border = BorderStroke(1.dp, Colors.Line), hoverBorder = Colors.Highlight, align = Alignment.TopStart) { Column(Modifier.padding(14.dp), Arrangement.spacedBy(6.dp)) { Label(m.versionName(v), weight = FontWeight.Bold); Label(v.value.text, color = Colors.Quiet, maxLines = 12, lineHeight = 23.sp) } } } }
}
