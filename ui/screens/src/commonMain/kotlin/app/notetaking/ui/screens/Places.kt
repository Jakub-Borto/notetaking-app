package app.notetaking.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*

/** Back, where the user is, the status and the sync button (NAV-1). */
@Composable
fun TopBar(m: AppModel, title: @Composable RowScope.() -> Unit, buttons: @Composable RowScope.() -> Unit = {}) = BoxWithConstraints { val room = LocalRoom.current; val tight = maxWidth < 600.dp; val short = maxWidth < 800.dp
  // The name of the place always has room. First the status gets shorter, then the folders above are left out (LAY-4).
  CompositionLocalProvider(LocalCrumbs provides !short) { Row(Modifier.fillMaxWidth().heightIn(min = if (room.low) 52.dp else if (room.tight) 60.dp else 72.dp).padding(horizontal = if (room.tight) 8.dp else 28.dp), Arrangement.spacedBy(if (tight) 4.dp else 12.dp), Alignment.CenterVertically) {
    if (LocalNarrow.current) IconButton(Icons.PanelLeft, "Folders", { m.foldersOpen = true }, color = Colors.Text, size = 24.dp)
    if (m.nav.place != Place.Home) IconButton(Icons.ArrowLeft, m.backLabel, m::back, Modifier.offset(x = if (room.tight) 0.dp else (-10).dp), 24.dp, Colors.Text)
    Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { title() }
    StatusView(m, short, room.tight)
    buttons()
  } }
}
private val LocalCrumbs = compositionLocalOf { true }

@Composable fun Title(text: String, modifier: Modifier = Modifier) { val room = LocalRoom.current; if (room.tight) Label(text, modifier, 20.sp, FontWeight.Bold, maxLines = 2, lineHeight = 23.sp) else Label(text, modifier, if (room.low) 22.sp else 28.sp, FontWeight.Bold, maxLines = 1) }

@Composable
private fun RowScope.Crumbs(m: AppModel, library: Library, n: NodeState) {
    val path = library.path(n)
    if (!LocalNarrow.current && LocalCrumbs.current) for (p in path.dropLast(1).takeLast(2)) {
        Pressable({ m.open(p) }, Modifier.weight(1f, fill = false).heightIn(min = MinTouch), hover = Color.Transparent) { Label(p.name, Modifier.padding(vertical = 8.dp), 20.sp, FontWeight.SemiBold, Colors.Quiet, 1) }
        Icon(Icons.ChevronRight, 18.dp, Colors.Quiet)
    }
    Title(n.name, Modifier.weight(3f, fill = false))
}

@Composable
fun StatusView(m: AppModel, compact: Boolean = false, /** Pressing it says the rest. */ iconOnly: Boolean = false) {
    val sync by m.s.sync.state.collectAsState()
    // Short states must not flicker while writing: "Saving" only appears when it takes longer (SAVE-3).
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(m.saving) { slow = false; if (m.saving == SaveState.Saving) { kotlinx.coroutines.delay(500); slow = true } }
    val saving = if (m.saving == SaveState.Saving && !slow) SaveState.Saved else m.saving
    val line = StatusLine.of(saving, sync, ::clock)
    Pressable({ if (sync is SyncState.WaitingForWifi) wifiDialog(m) else statusDialog(m) }, Modifier.testTag("status").heightIn(min = MinTouch).widthIn(min = if (iconOnly) MinTouch else 0.dp).semantics { if (iconOnly) contentDescription = line.short }.widthIn(max = if (compact) 150.dp else 330.dp), hover = Colors.Hover) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 8.dp), Arrangement.spacedBy(if (compact) 7.dp else 10.dp), Alignment.CenterVertically) {
            Icon(when (line.kind) { StatusLine.Kind.Done -> Icons.CircleCheck; StatusLine.Kind.Busy -> Icons.RefreshCw; StatusLine.Kind.Problem -> Icons.TriangleAlert; StatusLine.Kind.Waiting -> Icons.Wifi }, if (compact) 19.dp else 20.dp, when (line.kind) { StatusLine.Kind.Done -> Colors.Ok; StatusLine.Kind.Busy -> Colors.Quiet; StatusLine.Kind.Problem -> Colors.Bad; StatusLine.Kind.Waiting -> Colors.Highlight })
            if (!iconOnly) Column(if (line.fraction != null) Modifier.width(IntrinsicSize.Max) else Modifier, Arrangement.spacedBy(4.dp)) {
                Label(if (compact) line.short else line.text, size = if (compact) 14.sp else 16.sp, color = Colors.Quiet, maxLines = if (compact && line.fraction != null) 1 else 2)
                line.fraction?.let { ProgressBar(it, Modifier.fillMaxWidth().height(4.dp)) }
            }
        }
    }
    if (line.canRetry && !compact) AppButton("Try again", { if (m.saving == SaveState.Failed) m.tabs.values.forEach { it.note.saveNow() } else syncNow(m, null, "all") })
}

/** How much room there is. It decides the layout, and never which device it is (LAY-1). */
class Room(val narrow: Boolean, /** As on an upright phone. */ val tight: Boolean, /** As on a phone that is held sideways. */ val low: Boolean)
val LocalRoom = compositionLocalOf { Room(false, false, false) }
/** The space at the left and right of every place. */
@Composable fun edge() = if (LocalRoom.current.tight) 16.dp else 28.dp
/** True when the window is too narrow for the hierarchy next to the content (UI-5). */
val LocalNarrow = compositionLocalOf { false }

/** A grid of 12 columns: notes take 3 and folders 4 where there is room (UI-5). */
@Composable
private fun Cards(content: LazyGridScope.(notes: Int, folders: Int) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val notes = if (maxWidth > 860.dp) 3 else if (maxWidth > 620.dp) 4 else 6; val folders = if (maxWidth > 860.dp) 4 else if (maxWidth > 560.dp) 6 else 12
    val state = rememberLazyGridState()
    // Something new above the first item, such as "Recent", must be visible when the user is at the top.
    SideEffect { if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0) }
    LazyVerticalGrid(GridCells.Fixed(12), Modifier.fillMaxSize().testTag("content"), state, contentPadding = PaddingValues(start = edge(), end = edge(), top = 4.dp, bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { content(notes, folders) }
}
private fun LazyGridScope.whole(key: Any? = null, content: @Composable () -> Unit) = item(key, { GridItemSpan(12) }) { content() }
private fun LazyGridScope.heading(text: String) = whole("h-$text") { Label(text, Modifier.padding(top = 12.dp), 18.sp, FontWeight.Bold) }
/** [section]: the same note can be in "Recent" and in "Notes", so its ID alone is not enough to tell the cards apart. */
private fun LazyGridScope.cards(section: String, nodes: List<NodeState>, span: Int, card: @Composable (NodeState) -> Unit) = items(nodes, { section + it.id }, { GridItemSpan(span) }) { card(it) }
private fun LazyGridScope.add(key: String, span: Int, content: @Composable () -> Unit) = item(key, { GridItemSpan(span) }) { content() }

@Composable
fun HomeScreen(m: AppModel) {
    val library by m.store.library.collectAsState(); val tight = LocalRoom.current.tight
    Column {
        TopBar(m, { Title("Home") }) { SyncButton(m, "Sync all") { syncNow(m, null, "all") } }
        Cards { notes, folders ->
            if (m.book != null) { heading("Study"); whole("study") { StudyCard(m, library) } }
            val recent = library.recentNotes.take(if (notes == 3) 4 else if (notes == 4) 3 else 4)
            if (recent.isNotEmpty()) { heading("Recent")
                // On a phone they are next to each other and can be scrolled sideways.
                if (tight) whole("recent") { androidx.compose.foundation.lazy.LazyRow(Modifier.testTag("recent"), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(library.recentNotes.take(10).size, { "recent" + library.recentNotes[it].id }) { i -> Box(Modifier.width(168.dp)) { NoteCard(m, library, library.recentNotes[i]) } } } }
                else cards("recent", recent, notes) { NoteCard(m, library, it) } }
            heading("Folders"); cards("f", library.children(null, NodeType.Folder), folders) { FolderCard(m, library, it) }
            add("new", folders) { DashedButton("New folder", Icons.FolderPlus, { newFolderDialog(m) }, Modifier.fillMaxWidth().height(82.dp)) }
            // Lectures and notes usually are in folders. Whatever is not must still be visible.
            val lectures = library.children(null, NodeType.Lecture); val loose = library.children(null, NodeType.Note)
            if (lectures.isNotEmpty()) { heading("Lectures"); cards("l", lectures, folders) { FolderCard(m, library, it) } }
            if (loose.isNotEmpty()) { heading("Notes"); cards("n", loose, notes) { NoteCard(m, library, it) } }
        }
    }
}

@Composable
fun FolderScreen(m: AppModel, n: NodeState) {
    val library by m.store.library.collectAsState()
    Column {
        TopBar(m, { Crumbs(m, library, n) }) { SyncButton(m, "Sync folder") { syncNow(m, n.id, "folder") }; MoreButton(m, n) }
        Cards { notes, folders ->
            whole("prompt") { PromptBar(m, library, n) }
            whole("subject") { SubjectBar(m, n) }
            heading("Lectures"); cards("l", library.children(n.id, NodeType.Lecture), folders) { FolderCard(m, library, it) }
            add("new-lecture", folders) { DashedButton("New lecture", Icons.Plus, { newLectureDialog(m) }, Modifier.fillMaxWidth().height(82.dp)) }
            heading("Folders"); cards("f", library.children(n.id, NodeType.Folder), folders) { FolderCard(m, library, it) }
            add("new-folder", folders) { DashedButton("New folder", Icons.FolderPlus, { newFolderDialog(m) }, Modifier.fillMaxWidth().height(82.dp)) }
            heading("Notes"); cards("n", library.children(n.id, NodeType.Note), notes) { NoteCard(m, library, it) }
            add("new-note", notes) { DashedButton("New note", Icons.Plus, { newNoteDialog(m) }, Modifier.fillMaxWidth().height(191.dp)) }
        }
    }
}

/** Turns while the sync runs, and says so (SYNC-9). */
@Composable internal fun SyncButton(m: AppModel, text: String, onClick: () -> Unit) = Pressable(onClick, Modifier.height(MinTouch).then(if (LocalNarrow.current) Modifier.width(MinTouch) else Modifier), text, background = if (LocalNarrow.current) Color.Transparent else Colors.Card, border = if (LocalNarrow.current) null else androidx.compose.foundation.BorderStroke(1.dp, Colors.Line)) {
    Row(Modifier.padding(horizontal = if (LocalNarrow.current) 0.dp else 16.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        if (m.syncing) Turning(Colors.Text, 20.dp) else Icon(Icons.RefreshCw, 20.dp)
        if (!LocalNarrow.current) Label(if (m.syncing) "Syncing…" else text, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun MoreButton(m: AppModel, n: NodeState, bordered: Boolean = true) {
    var at by remember { mutableStateOf(Rect.Zero) }
    val place = Modifier.onGloballyPositioned { at = it.boundsInRoot() }
    if (bordered) Pressable({ m.menu = AppModel.Menu(at, nodeMenu(m, n)) }, place.size(52.dp, MinTouch), "More for ${n.name}", background = Colors.Card, border = androidx.compose.foundation.BorderStroke(1.dp, Colors.Line)) { Icon(Icons.Ellipsis, 20.dp) }
    else IconButton(Icons.Ellipsis, "More for ${n.name}", { m.menu = AppModel.Menu(at, nodeMenu(m, n)) }, place, 20.dp)
}

/** "2 folders, 3 lectures", as on the cards of the prototype. */
fun contents(library: Library, n: NodeState): String {
    fun count(t: NodeType, word: String) = library.children(n.id, t).size.let { if (it == 0) null else plural(it, word) }
    val parts = if (n.type == NodeType.Lecture) listOfNotNull(count(NodeType.Note, "note"), if (library.children(n.id, NodeType.Pdf).isEmpty()) null else "slides", count(NodeType.Recording, "recording"), count(NodeType.AiNote, "AI note"))
        else listOfNotNull(count(NodeType.Folder, "folder"), count(NodeType.Lecture, "lecture"), count(NodeType.Note, "note"))
    return parts.joinToString(", ").ifEmpty { "Empty" }
}

@Composable
fun FolderCard(m: AppModel, library: Library, n: NodeState) {
    val color = if (n.type == NodeType.Folder) FolderColor.of(n.color).color else Colors.Quiet
    CardBox(Modifier.fillMaxWidth().height(82.dp)) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Pressable({ m.open(n) }, Modifier.weight(1f).fillMaxHeight().testTag("card-${n.name}"), round = 13.dp, hover = Color(0xFF272C38), align = Alignment.CenterStart) {
                Row(Modifier.padding(start = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(color.copy(alpha = .18f), RoundedCornerShape(11.dp)), Alignment.Center) { Icon(if (n.type == NodeType.Folder) Icons.Folder else Icons.GraduationCap, 24.dp, color) }
                    Column { Label(n.name, size = 17.sp, weight = FontWeight.Bold, maxLines = 1); Quiet(contents(library, n)) }
                }
            }
            if (n.isSubject) IconButton(Icons.BookOpen, "Subject in Study", { m.go(app.notetaking.application.Place.Subject(n.id)) }, size = 21.dp)
            if (n.hasPrompt) IconButton(Icons.MessageSquareText, "Has its own prompt", { promptDialog(m, n) }, size = 21.dp)
            MoreButton(m, n, false); Spacer(Modifier.width(6.dp))
        }
    }
}

@Composable
fun NoteCard(m: AppModel, library: Library, n: NodeState) {
    var first by remember(n.id) { mutableStateOf<PageState?>(null) }
    LaunchedEffect(n.id, n.changed) { first = m.read { m.store.pages(n.id) }.firstOrNull { it.isShown } }
    CardBox(Modifier.fillMaxWidth()) {
        Pressable({ m.open(n) }, Modifier.fillMaxWidth().testTag("card-${n.name}"), round = 13.dp, hover = Color(0xFF272C38)) {
            Column {
                Preview(m, first, Modifier.fillMaxWidth().height(128.dp))
                Line()
                Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label(n.name, size = 17.sp, weight = FontWeight.Bold, maxLines = 1)
                        Quiet(listOfNotNull(library.parentOf(n)?.shortName, relativeDay(HybridClock.ms(n.changed), m.s.nowMs())).joinToString(", "))
                    }
                    MoreButton(m, n, false)
                }
            }
        }
    }
}

/** The upper part of a page, as wide as there is room. */
@Composable
fun Preview(m: AppModel, page: PageState?, modifier: Modifier) {
    val image = page?.let { m.previews.of(it.id) }
    Canvas(modifier.clipToBounds().background(Colors.Page)) {
        if (image != null) { val w = size.width.toInt(); drawImage(image, IntOffset.Zero, IntSize(image.width, image.height), IntOffset.Zero, IntSize(w, w * image.height / image.width), filterQuality = FilterQuality.Medium) }
        else { val g = 12.dp.toPx(); var x = g; while (x < size.width) { drawLine(Colors.Grid, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height)); x += g }; var y = g; while (y < size.height) { drawLine(Colors.Grid, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y)); y += g } }
    }
}

/** Says whose prompt applies here (ORG-6). */
@Composable
fun PromptBar(m: AppModel, library: Library, n: NodeState, button: @Composable () -> Unit = {}) {
    val used = library.promptOf(n, PromptUse.Notes); val from = used?.from; val own = from?.id == n.id; val word = if (n.type == NodeType.Lecture) "lecture" else "folder"
    CardBox(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth().padding(16.dp, 12.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).widthIn(min = 220.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Icon(Icons.MessageSquareText, 24.dp, Colors.Highlight)
                Column { Label(if (from == null) "No prompt yet" else if (own) "This $word’s own prompt" else "Prompt from: ${from.name}", weight = FontWeight.Bold, maxLines = 1); Quiet(used?.short ?: "Add one here, or in a folder above."); others(library, n)?.let { Quiet(it) } }
            }
            AppButton(if (n.hasPrompt) "Edit prompt" else "Add own prompt", { promptDialog(m, n) })
            button()
        }
    }
}

/** Where the prompts for questions come from. Null while there are none, so that nothing new is in the way. */
private fun others(library: Library, n: NodeState): String? {
    fun from(use: PromptUse) = library.promptOf(n, use)
    val quiz = from(PromptUse.Quiz); val more = from(PromptUse.More)?.takeIf { !it.quiz }; if (quiz == null && more == null) return null
    fun name(x: UsedPrompt?) = if (x == null) "the simple one" else if (x.from.id == n.id) "own" else "from ${x.from.name}"
    return "Quiz and flashcards: ${name(quiz)}" + if (more != null) ". More questions: ${name(more)}" else ""
}

@Composable
fun LectureScreen(m: AppModel, n: NodeState) {
    val library by m.store.library.collectAsState()
    Column {
        TopBar(m, { Crumbs(m, library, n) }) { SyncButton(m, "Sync lecture") { syncNow(m, n.id, "lecture") }; MoreButton(m, n) }
        LaunchedEffect(Unit) { m.showTip("lecture") }; DisposableEffect(Unit) { onDispose { if (m.tip == "lecture") m.tip = null } }
        TipLine(m)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val two = maxWidth > 720.dp; /* Their buttons need more room. */ val twoDecks = two && maxWidth / 2 > 470.dp; val wide = twoDecks || maxWidth > 470.dp
            Column(Modifier.fillMaxSize().dropFiles { files, _ -> files.firstOrNull { it.name.substringAfterLast('.').lowercase() in listOf("zip", "json") }?.let { readQuestions(m, n, it, null) } ?: m.toasts.show("Only a zip with questions can be dropped here") }.verticalScroll(rememberScrollState()).padding(start = edge(), end = edge(), top = 4.dp, bottom = 32.dp).testTag("content"), Arrangement.spacedBy(16.dp)) {
                PromptBar(m, library, n) { AppButton("Get files for AI", { aiFilesDialog(m, n) }, icon = Icons.Sparkles, kind = ButtonKind.Primary) }
                StudyBar(m, n)
                val sections = listOf<@Composable (Modifier) -> Unit>(
                    { mod -> Section("My notes", mod, { AppButton("Note", { newNoteDialog(m) }, icon = Icons.Plus) }, "No notes yet", library.children(n.id, NodeType.Note)) { x -> NoteRow(m, x) } },
                    { mod -> Section("Slides", mod, { AppButton("PDF", { importPdf(m) }, icon = Icons.Plus) }, "No slides yet", library.children(n.id, NodeType.Pdf)) { x -> ItemRow(m, x, Icons.Presentation, plural(x.file?.pages ?: 0, "slide")) { m.open(x) } } },
                    { mod -> Section("Recordings", mod, { AppButton("Import", { importRecording(m, n) }, icon = Icons.Upload) }, "No recordings yet", library.children(n.id, NodeType.Recording)) { x -> ItemRow(m, x, Icons.Play, duration(x.file?.durationMs ?: 0)) { playDialog(m, x) } } },
                    { mod -> Section("AI notes", mod, { AppButton("PDF", { importAiNotes(m, n) }, icon = Icons.Plus) }, "No AI notes yet", library.children(n.id, NodeType.AiNote)) { x -> ItemRow(m, x, Icons.Sparkles, x.file?.let { plural(it.pages, "page") + ", " }.orEmpty() + relativeDay(HybridClock.ms(x.changed), m.s.nowMs())) { m.open(x) } } },
                )
                for (row in sections.chunked(if (two) 2 else 1)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(16.dp)) { for (s in row) s(Modifier.weight(1f).fillMaxHeight()) }
                val decks = listOf<@Composable (Modifier) -> Unit>({ mod -> DeckBox(m, n, Deck.Quiz, wide, mod) }, { mod -> DeckBox(m, n, Deck.Cards, wide, mod) })
                for (row in decks.chunked(if (twoDecks) 2 else 1)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(16.dp)) { for (s in row) s(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable private fun Later(text: String, modifier: Modifier) = Box(modifier.dashedBorder(Colors.Line).padding(16.dp)) { Label(text, color = Colors.Quiet) }

@Composable
private fun Section(title: String, modifier: Modifier, buttons: @Composable RowScope.() -> Unit, empty: String, items: List<NodeState>, row: @Composable (NodeState) -> Unit) = CardBox(modifier) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp)) {
        Row(Modifier.heightIn(min = 52.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Label(title, Modifier.weight(1f), 17.sp, FontWeight.Bold, maxLines = 1); buttons() }
        for (i in items) key(i.id) { Line(); row(i) }
        if (items.isEmpty()) { Line(); Label(empty, Modifier.padding(vertical = 12.dp), color = Colors.Quiet) }
    }
}

@Composable
private fun NoteRow(m: AppModel, n: NodeState) {
    var pages by remember(n.id) { mutableStateOf(emptyList<PageState>()) }; val board = pages.any { it.isBoard }
    LaunchedEffect(n.id, n.changed) { pages = m.read { m.store.pages(n.id) }.filter { it.isShown } }
    ItemRow(m, n, if (board) Icons.Infinity else Icons.FileText, (if (pages.isEmpty()) "Empty" else if (board) "Whiteboard" else plural(pages.size, "page")) + ", " + relativeDay(HybridClock.ms(n.changed), m.s.nowMs())) { m.open(n) }
}

@Composable
private fun ItemRow(m: AppModel, n: NodeState, icon: ImageVector, note: String, onClick: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Pressable(onClick, Modifier.weight(1f).heightIn(min = 46.dp).testTag("row-${n.name}"), round = 6.dp, align = Alignment.CenterStart) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(icon, 20.dp, Colors.Quiet); Label(n.name, Modifier.weight(1f), maxLines = 1); Quiet(note) }
    }
    MoreButton(m, n, false)
}

@Composable
fun BinScreen(m: AppModel) = Column {
    val library by m.store.library.collectAsState()
    TopBar(m, { Title("Bin") }) { SyncButton(m, "Sync all") { syncNow(m, null, "all") } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = edge(), end = edge(), bottom = 32.dp).testTag("content"), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Deleted items stay here for 30 days on all devices, then they’re gone for good.", Modifier.weight(1f), color = Colors.Quiet)
            if (m.binItems.isNotEmpty()) AppButton("Empty bin", { deleteForGoodDialog(m, m.binItems) }, icon = Icons.Trash2, kind = ButtonKind.Destructive)
        }
        for (i in m.binItems) key(i.id) {
            CardBox(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp, 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    if (i.page != null) Preview(m, i.page, Modifier.size(44.dp, 56.dp).clip(RoundedCornerShape(4.dp)).border(1.dp, Colors.Line, RoundedCornerShape(4.dp))) else Icon(Icons.Trash2, 22.dp, Colors.Quiet)
                    Column(Modifier.weight(1f)) { Label(nameOf(i), weight = FontWeight.Bold, maxLines = 1); Quiet(binText(library, i)) }
                    Label(plural(i.daysLeft, "day") + " left", color = Colors.Quiet, maxLines = 1)
                    AppButton("Restore", { m.restore(i) }, icon = Icons.Undo2)
                    if (LocalNarrow.current) IconButton(Icons.Trash2, "Delete permanently", { deleteForGoodDialog(m, listOf(i)) }, color = Colors.Bad)
                    else AppButton("Delete permanently", { deleteForGoodDialog(m, listOf(i)) }, icon = Icons.Trash2, kind = ButtonKind.Destructive)
                }
            }
        }
        if (m.binItems.isEmpty()) Later("The bin is empty.", Modifier.fillMaxWidth())
    }
}

private fun nameOf(i: BinItem) = i.node?.name ?: i.item?.made?.value?.content?.question?.lineSequence()?.firstOrNull { it.isNotBlank() && !it.startsWith("![") }?.trim() ?: i.import?.made?.value?.name ?: if (i.item != null) "Question" else "Page ${i.pageNumber}"

/** Asks once, because nothing brings it back (BIN-7). [items]: exactly what goes, also when more comes into the bin meanwhile. */
fun deleteForGoodDialog(m: AppModel, items: List<BinItem>): Unit = m.show { close ->
    val one = items.singleOrNull(); val ids = items.mapTo(HashSet()) { it.id }
    AppDialog(if (one != null) "Delete “${nameOf(one)}” permanently?" else "Delete all ${items.size} items permanently?", close, buttons = {
        AppButton("Cancel", close); AppButton("Delete permanently", { close(); m.deleteForGood(ids, one?.let(::nameOf)) }, icon = Icons.Trash2, kind = ButtonKind.Destructive)
    }) { Label("${if (one != null) "It is" else "They are"} then gone on all devices, with everything inside. This can’t be undone.", lineHeight = 24.sp) }
}

/** "Lecture from Algorithms, 2 notes" */
private fun binText(library: Library, i: BinItem): String {
    if (i.page != null) return "Page from ${library.all[i.page!!.note]?.name}"
    i.item?.let { return (if (it.deck == Deck.Cards) "Flashcard from " else "Question from ") + library.all[it.lecture]?.name }
    i.import?.let { return "Import from ${library.all[it.lecture]?.name}, ${plural(it.made!!.value.items, "item")}" }
    val n = i.node!!; val kind = when (n.type) { NodeType.AiNote -> "AI note"; NodeType.Pdf -> "PDF"; else -> n.type.name }
    val notes = library.inside(n).count { it.type == NodeType.Note }
    return kind + (library.parentOf(n)?.let { " from ${it.name}" } ?: "") + if (notes > 0) ", ${plural(notes, "note")}" else ""
}
