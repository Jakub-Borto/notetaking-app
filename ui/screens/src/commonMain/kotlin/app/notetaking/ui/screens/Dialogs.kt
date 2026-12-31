package app.notetaking.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.Library
import app.notetaking.application.Place
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*

/** Opens a dialog. [content] gets a function that closes it. */
fun AppModel.show(content: @Composable (close: () -> Unit) -> Unit) { dialog = { content { dialog = null } } }

/** The text field that is ready for typing as soon as a dialog opens. */
@Composable
fun FirstInput(value: String, onChange: (String) -> Unit, label: String? = null, placeholder: String = "", singleLine: Boolean = true, minHeight: androidx.compose.ui.unit.Dp = 46.dp, onEnter: (() -> Unit)? = null) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos {}; focus.requestFocus() }
    TextInput(value, onChange, Modifier.fillMaxWidth().focusRequester(focus), placeholder, label, singleLine, minHeight, onEnter)
}

@Composable
fun ColorChoice(selected: FolderColor?, onPick: (FolderColor) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    for (c in FolderColor.entries) Pressable({ onPick(c) }, Modifier.size(MinTouch), c.label, round = 22.dp, background = c.color, hover = c.color.copy(alpha = .8f), role = Role.RadioButton) { if (c == selected) Icon(Icons.Check, 22.dp, Color(0xFF10141F)) }
}

fun newFolderDialog(m: AppModel): Unit = m.show { close ->
    var name by remember { mutableStateOf("") }; var color by remember { mutableStateOf(FolderColor.Blue) }
    fun make() { close(); val parent = m.here?.let { if (it.type == NodeType.Lecture) m.library.parentOf(it) else it }; m.create(name, { m.s.organizer.folder(name, parent?.id, color.key) }) { m.toasts.show("“${name.trim().ifEmpty { "New folder" }}” created") } }
    AppDialog("New folder", close, buttons = { AppButton("Cancel", close); AppButton("Create folder", ::make, kind = ButtonKind.Primary) }) {
        FirstInput(name, { name = it }, "Name", "e.g. Probability", onEnter = ::make)
        Label("Color"); ColorChoice(color) { color = it }
    }
}

fun newLectureDialog(m: AppModel): Unit = m.show { close ->
    var name by remember { mutableStateOf("") }
    fun make() { close(); val parent = m.here?.let { if (it.type == NodeType.Lecture) m.library.parentOf(it) else it }; m.create(name, { m.s.organizer.lecture(name, parent?.id) }) { m.go(Place.Inside(it)) } }
    AppDialog("New lecture", close, buttons = { AppButton("Cancel", close); AppButton("Create lecture", ::make, kind = ButtonKind.Primary) }) {
        FirstInput(name, { name = it }, "Name", "e.g. Lecture 4: Bases", onEnter = ::make)
        Quiet("You can add slides, notes and recordings after this.", maxLines = 3)
    }
}

/** The four page types with a small picture, as in the prototype. */
@Composable
fun PageTypes(selected: PageType?, types: List<PageType> = PageType.entries, onPick: (PageType) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    for (row in types.chunked(2)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
        for (t in row) TypeCard(pageTypeName(t), pageTypeText(t), t == selected, { onPick(t) }, Modifier.weight(1f).fillMaxHeight()) { PageTypePicture(t) }
        if (row.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun TypeCard(name: String, text: String, on: Boolean, onPick: () -> Unit, modifier: Modifier, picture: @Composable () -> Unit) =
    Pressable(onPick, modifier, name, round = 12.dp, background = Colors.Screen, border = BorderStroke(if (on) 2.dp else 1.dp, if (on) Colors.Highlight else Colors.Line), hoverBorder = Colors.LineStrong, align = Alignment.CenterStart) {
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { picture(); Column { Label(name, weight = FontWeight.Bold); Quiet(text, maxLines = 3) } }
    }

fun pageTypeName(t: PageType) = when (t) { PageType.A4 -> "A4"; PageType.Endless -> "Endless A4"; PageType.Custom -> "Custom size"; PageType.Slide -> "Slides" }
private fun pageTypeText(t: PageType) = when (t) { PageType.A4 -> "A normal page"; PageType.Endless -> "A4 wide, grows down as you write"; PageType.Custom -> "Starts as A4, drag the edges"; PageType.Slide -> "You choose the slides, each gets its own page" }

@Composable
private fun PageTypePicture(t: PageType) = Canvas(Modifier.size(44.dp, 50.dp)) {
    val u = size.width / 44; val blue = Colors.Highlight
    fun page(x: Float, y: Float, w: Float, h: Float) { drawRect(Color.White, Offset(x * u, y * u), Size(w * u, h * u)); drawRect(blue, Offset(x * u, y * u), Size(w * u, h * u), style = Stroke(2 * u)) }
    fun line(a: Float, b: Float, c: Float, d: Float) = drawLine(blue, Offset(a * u, b * u), Offset(c * u, d * u), 2 * u)
    when (t) {
        PageType.A4 -> page(8f, 4f, 28f, 40f)
        PageType.Endless -> { page(8f, 2f, 28f, 34f); line(8f, 40f, 8f, 46f); line(36f, 40f, 36f, 46f); line(22f, 38f, 22f, 47f); line(18f, 43f, 22f, 47f); line(26f, 43f, 22f, 47f) }
        PageType.Custom -> { page(8f, 4f, 28f, 40f); drawRect(blue, Offset(32 * u, 40 * u), Size(8 * u, 8 * u)); drawRect(blue, Offset(33 * u, 20 * u), Size(6 * u, 6 * u)) }
        PageType.Slide -> { page(4f, 4f, 36f, 42f); drawRect(blue, Offset(10 * u, 9 * u), Size(24 * u, 14 * u)) }
    }
}

fun newNoteDialog(m: AppModel): Unit = m.show { close ->
    // Null: a whiteboard, which has no pages.
    var name by remember { mutableStateOf("") }; var type by remember { mutableStateOf<PageType?>(PageType.A4) }
    fun make() { close(); val parent = m.here; val t = type; m.create(name, { if (t == null) m.s.organizer.board(name, parent?.id) else m.s.organizer.note(name, parent?.id, t) }) { m.go(Place.Note(it)); if (t == PageType.Slide) m.panels.side = "slides" } }
    AppDialog("New note", close, buttons = { AppButton("Cancel", close); AppButton(if (type == null) "Create whiteboard" else "Create note", ::make, kind = ButtonKind.Primary) }) {
        FirstInput(name, { name = it }, "Name", "e.g. Diagonalization", onEnter = ::make)
        Label("First page"); PageTypes(type) { type = it }
        TypeCard("Whiteboard", "One surface without edges, in every direction", type == null, { type = null }, Modifier.fillMaxWidth()) { Box(Modifier.size(44.dp, 50.dp), Alignment.Center) { Icon(Icons.Infinity, 34.dp, Colors.Highlight) } }
        Quiet(if (type == null) "A whiteboard has no pages." else "You can mix page types in one note.")
    }
}

/** One surface without edges instead of pages (PAGE-15). */
fun newBoardDialog(m: AppModel): Unit = m.show { close ->
    var name by remember { mutableStateOf("") }
    fun make() { close(); val parent = m.here; m.create(name, { m.s.organizer.board(name, parent?.id) }) { m.go(Place.Note(it)) } }
    AppDialog("New whiteboard", close, buttons = { AppButton("Cancel", close); AppButton("Create whiteboard", ::make, kind = ButtonKind.Primary) }) {
        FirstInput(name, { name = it }, "Name", "e.g. Brainstorming", onEnter = ::make)
        Quiet("It has no edges: move and write in every direction, and zoom out to see everything.", maxLines = 3)
    }
}

fun renameDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    var name by remember { mutableStateOf(n.name) }
    fun make() { close(); m.run("The name could not be changed.", "renaming") { m.s.organizer.rename(n.id, name) } }
    AppDialog("Rename", close, buttons = { AppButton("Cancel", close); AppButton("Rename", ::make, kind = ButtonKind.Primary, enabled = name.isNotBlank()) }) { FirstInput(name, { name = it }, placeholder = "Name", onEnter = ::make) }
}

fun colorDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    AppDialog("Color for “${n.name}”", close, buttons = { AppButton("Cancel", close) }) {
        ColorChoice(FolderColor.of(n.color)) { c -> close(); m.run("The color could not be changed.", "changing a color") { m.s.organizer.color(n.id, c.key); m.toasts.show("Folder color changed to ${c.label.lowercase()}") } }
    }
}

fun deleteDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    AppDialog("Move “${n.name}” to the bin?", close, buttons = { AppButton("Cancel", close); AppButton("Move to bin", { close(); m.delete(n) }, icon = Icons.Trash2, kind = ButtonKind.Destructive) }) {
        Label("It goes to the bin on both devices${if (n.type == NodeType.Folder || n.type == NodeType.Lecture) ", with everything inside it" else ""}. You can restore it for 30 days.", lineHeight = 24.sp)
    }
}

/** The three prompts (PROMPT-1). Null: the one that exists since the beginning, for making AI notes. */
enum class PromptUse(val label: String, val code: Int?) { Notes("Notes", null), Quiz("Quiz and flashcards", PromptOf.QUIZ), More("More questions", PromptOf.MORE) }
fun NodeState.ownPrompt(use: PromptUse) = when (use) { PromptUse.Notes -> prompt; PromptUse.Quiz -> quizPrompt; PromptUse.More -> morePrompt }
val NodeState.hasPrompt get() = PromptUse.entries.any { ownPrompt(it) != null }
/** The prompt that counts here and whose it is. */
fun Library.promptOf(n: NodeState, use: PromptUse): Pair<NodeState, String>? = if (use.code == null) promptFor(n)?.let { it to it.prompt!! } else quizPromptFor(n, use.code)?.let { it to ((if (use == PromptUse.More) it.morePrompt else null) ?: it.quizPrompt!!) }

/** All prompts of a folder or lecture in one window. [after]: where the user came from. [first]: ready for typing. */
fun promptDialog(m: AppModel, n: NodeState, first: PromptUse = PromptUse.Notes, after: () -> Unit = {}): Unit = m.show { close ->
    val library by m.store.library.collectAsState(); val texts = remember { mutableStateMapOf<PromptUse, String>().apply { for (u in PromptUse.entries) put(u, n.ownPrompt(u).orEmpty()) } }
    AppDialog("Prompts for “${n.name}”", { close(); after() }, 640.dp, buttons = {
        AppButton("Cancel", { close(); after() })
        AppButton("Save prompts", { close(); m.run("The prompts could not be saved.", "saving a prompt") {
            for (u in PromptUse.entries) if (texts.getValue(u).trim() != n.ownPrompt(u).orEmpty()) if (u.code == null) m.s.organizer.prompt(n.id, texts.getValue(u)) else m.s.study.prompt(n.id, u.code, texts.getValue(u))
            after(); m.toasts.show("Prompts saved")
        } }, kind = ButtonKind.Primary)
    }) {
        for (u in PromptUse.entries) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val hint = when (u) { PromptUse.Notes -> "What should Claude do with these files?"; PromptUse.Quiz -> "What kind of questions, and how many?"; PromptUse.More -> "What should be different the next time?" }
            if (u == first) FirstInput(texts.getValue(u), { texts[u] = it }, u.label, hint, singleLine = false, minHeight = 92.dp) else TextInput(texts.getValue(u), { texts[u] = it }, Modifier.fillMaxWidth(), hint, u.label, false, 92.dp)
            if (texts.getValue(u).isBlank()) Quiet("Empty: " + without(library, n, u, texts), maxLines = 3)
        }
        Quiet("The app adds the file format for questions by itself. Everything inside uses these prompts, unless it has its own.", maxLines = 4)
    }
}

/** What counts when this prompt is empty. */
private fun without(library: Library, n: NodeState, u: PromptUse, texts: Map<PromptUse, String>): String {
    val above = library.parentOf(n)?.let { library.promptOf(it, u) }
    return when {
        u == PromptUse.More && above?.first?.morePrompt == null && !texts[PromptUse.Quiz].isNullOrBlank() -> "the one for quiz and flashcards is used."
        above != null -> "the one from “${above.first.name}” is used."
        u == PromptUse.Notes -> "there is no prompt for notes."
        u == PromptUse.More -> "the one for quiz and flashcards is used."
        else -> "the app has a simple one: about 10 choice questions, 5 open questions and 10 flashcards."
    }
}

/** Moving with a folder picker (NAV-11). */
fun moveDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    val library by m.store.library.collectAsState()
    AppDialog("Move “${n.name}” to", close, buttons = { AppButton("Cancel", close) }) {
        Column {
            if (m.s.organizer.canMove(n, null)) Target(Icons.House, Colors.Quiet, "Top level", 0, true) { close(); m.move(n.id, null) }
            Targets(m, library, n, null, 0, close)
        }
    }
}

@Composable
private fun Targets(m: AppModel, library: Library, n: NodeState, parent: Id?, depth: Int, close: () -> Unit) {
    for (f in library.sorted(parent, NodeType.Folder, NodeType.Lecture)) {
        if (f.id == n.id) continue
        val ok = m.s.organizer.canMove(n, f); val folder = f.type == NodeType.Folder
        if (ok || folder) Target(if (folder) Icons.Folder else Icons.GraduationCap, if (folder) FolderColor.of(f.color).color else Colors.Quiet, f.name, depth, ok) { close(); m.move(n.id, f.id) }
        Targets(m, library, n, f.id, depth + 1, close)
    }
}

@Composable
private fun Target(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, text: String, depth: Int, enabled: Boolean, onClick: () -> Unit) =
    Pressable(onClick, Modifier.fillMaxWidth().height(46.dp), text, enabled, 8.dp, align = Alignment.CenterStart) {
        Row(Modifier.padding(start = (10 + depth * 18).dp, end = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(icon, 20.dp, color); Label(text, color = if (enabled) Colors.Text else Colors.Quiet, maxLines = 1) }
    }

/** The menu of a folder, lecture or note. */
fun nodeMenu(m: AppModel, n: NodeState): List<MenuItem> = buildList {
    if (n.type == NodeType.Folder) add(MenuItem(Icons.Palette, "Change color") { colorDialog(m, n) })
    if (n.type == NodeType.Folder) add(MenuItem(Icons.BookOpen, if (n.isSubject) "Remove subject mark" else "Mark as subject") { markSubject(m, n, !n.isSubject) })
    add(MenuItem(Icons.Pencil, "Rename") { renameDialog(m, n) })
    add(MenuItem(Icons.FolderInput, "Move to…") { moveDialog(m, n) })
    if (n.type == NodeType.Folder || n.type == NodeType.Lecture) {
        add(MenuItem(Icons.MessageSquareText, if (n.hasPrompt) "Edit prompt" else "Add a prompt") { promptDialog(m, n) })
        add(MenuItem(Icons.RefreshCw, "Sync ${n.type.name.lowercase()}") { syncNow(m, n.id, n.type.name.lowercase()) })
    }
    add(MenuItem(Icons.Trash2, "Move to bin", true) { deleteDialog(m, n) })
}

@Composable
fun Swatch(color: Color, modifier: Modifier = Modifier) = Box(modifier.background(color, CircleShape))
