package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.Place
import app.notetaking.application.shortName
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*

/** Where a dragged item would go: into [parent], or for a folder also to a place between others there (ORG-7). [line]: where that is on the screen. */
class Drop(val parent: Id?, val before: Id? = null, val line: Rect? = null)

/** Follows an item that is dragged onto another folder in the hierarchy (NAV-11), or between two folders. */
class TreeDrag {
    val rows = HashMap<Id?, Rect>()
    var item by mutableStateOf<NodeState?>(null)
    var at by mutableStateOf(Offset.Zero)
    fun target(): Id? = rows.entries.firstOrNull { it.value.contains(at) }?.key
    val isOver get() = rows.values.any { it.contains(at) }

    /** Null: nowhere. The upper and lower part of a folder mean "in front of it" and "behind it", its middle means "into it". */
    fun drop(m: AppModel): Drop? {
        val n = item ?: return null; if (!isOver) return null
        val id = target(); val l = m.library; val t = l[id]
        if (t != null && t.type == NodeType.Folder && n.type == NodeType.Folder && t.id != n.id) {
            val r = rows.getValue(id); val part = (at.y - r.top) / r.height; val up = l.parentOf(t)
            if (part < EDGE && m.s.organizer.canPlace(n, up)) return Drop(up?.id, t.id, Rect(r.left, r.top, r.right, r.top))
            if (part > 1 - EDGE) {
                // Below an open folder come the ones inside it.
                val inside = l.children(t.id, NodeType.Folder).firstOrNull { it.id != n.id }?.takeIf { it.id in rows }
                if (inside != null && m.s.organizer.canPlace(n, t)) return Drop(t.id, inside.id, Rect(rows.getValue(inside.id).left, r.bottom, r.right, r.bottom))
                if (inside == null && m.s.organizer.canPlace(n, up)) { val beside = l.children(up?.id, NodeType.Folder); return Drop(up?.id, beside.drop(beside.indexOfFirst { it.id == t.id } + 1).firstOrNull { it.id != n.id }?.id, Rect(r.left, r.bottom, r.right, r.bottom)) }
            }
        }
        return if (m.s.organizer.canMove(n, t)) Drop(id) else null
    }

    private companion object { const val EDGE = .3f }
}

@Composable
fun Sidebar(m: AppModel, modifier: Modifier = Modifier) {
    val drag = remember { TreeDrag() }
    var newAt by remember { mutableStateOf(Rect.Zero) }
    val library by m.store.library.collectAsState()
    Box(modifier.width(268.dp).fillMaxHeight().background(Colors.Sidebar).testTag("sidebar")) {
        Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 12.dp)) {
            Pressable({ m.menu = AppModel.Menu(newAt, newItems(m)) }, Modifier.fillMaxWidth().height(48.dp).onGloballyPositioned { newAt = it.boundsInRoot() }, "New", background = Colors.Highlight, hover = Colors.HighlightHover, round = 11.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Plus, 22.dp, Colors.OnHighlight); Label("New", size = 17.sp, weight = FontWeight.Bold, color = Colors.OnHighlight) }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                HomeRow(m, drag)
                Tree(m, library, null, 0, false, drag)
            }
            Spacer(Modifier.height(8.dp)); Line(); Spacer(Modifier.height(8.dp))
            if (m.s.updates.state.collectAsState().value is app.notetaking.application.UpdateState.Ready) Pressable({ updateDialog(m) }, Modifier.fillMaxWidth().heightIn(min = MinTouch), "Update ready", align = Alignment.CenterStart) {
                Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Icons.Download, 20.dp, Colors.Ok); Label("Update ready", weight = FontWeight.Bold) }
            }
            PlaceRow(m, Place.Bin, Icons.Trash2, "Bin", if (m.binItems.isEmpty()) "" else m.binItems.size.toString())
            PlaceRow(m, Place.Settings, Icons.Settings, "Settings")
            PlaceRow(m, Place.Help, Icons.CircleQuestionMark, "Help")
        }
        DragLabel(m, drag)
    }
}

/** The same hierarchy with the notes, over the page of a note (NAV-7). */
@Composable
fun SlideInFolders(m: AppModel, modifier: Modifier = Modifier) {
    val library by m.store.library.collectAsState(); val drag = remember { TreeDrag() }
    Box(modifier.width(320.dp).fillMaxHeight().background(Colors.Sidebar).border(1.dp, Colors.Line).testTag("folders-panel")) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Folders and notes", Modifier.weight(1f).padding(start = 8.dp), 18.sp, FontWeight.Bold)
                IconButton(Icons.X, "Close", { m.foldersOpen = false }, size = 20.dp)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { HomeRow(m, drag); Tree(m, library, null, 0, true, drag) }
        }
        DragLabel(m, drag)
    }
}

@Composable
private fun DragLabel(m: AppModel, drag: TreeDrag) {
    val n = drag.item ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        drag.drop(m)?.line?.let { l -> val wide = with(androidx.compose.ui.platform.LocalDensity.current) { l.width.toDp() }; Box(Modifier.offset { IntOffset((l.left - origin.x).toInt(), (l.top - origin.y).toInt() - 1.dp.roundToPx()) }.size(wide, 3.dp).background(Colors.Highlight, RoundedCornerShape(2.dp)).testTag("drop-line")) }
        Row(Modifier.offset { IntOffset((drag.at.x - origin.x).toInt() + 12, (drag.at.y - origin.y).toInt() + 8) }.background(Colors.SidebarSelected, RoundedCornerShape(9.dp)).padding(10.dp, 7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { NodeIcon(n, 18.dp); Label(n.shortName, maxLines = 1) }
    }
}

@Composable
private fun HomeRow(m: AppModel, drag: TreeDrag) = Box(Modifier.onGloballyPositioned { drag.rows[null] = it.boundsInRoot() }) { PlaceRow(m, Place.Home, Icons.House, "Home", highlighted = drag.drop(m)?.let { it.parent == null && it.line == null } == true) }

@Composable
private fun PlaceRow(m: AppModel, p: Place, icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, note: String = "", highlighted: Boolean = false) {
    val on = m.nav.place == p
    Pressable({ m.go(p) }, Modifier.fillMaxWidth().height(MinTouch), background = if (on || highlighted) Colors.SidebarSelected else Color.Transparent, hover = if (on) Colors.SidebarSelected else Colors.SidebarHover, round = 9.dp, align = Alignment.CenterStart) {
        Row(Modifier.padding(start = 28.dp, end = 10.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            Icon(icon, 20.dp, Colors.Quiet); Label(text, Modifier.weight(1f), weight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1); if (note.isNotEmpty()) Quiet(note)
        }
    }
}

@Composable
fun NodeIcon(n: NodeState, size: androidx.compose.ui.unit.Dp = 20.dp) = when (n.type) {
    NodeType.Folder -> Icon(Icons.Folder, size, FolderColor.of(n.color).color); NodeType.Lecture -> Icon(Icons.GraduationCap, size, Colors.Quiet)
    NodeType.Pdf -> Icon(Icons.Presentation, size, Colors.Quiet); NodeType.Recording -> Icon(Icons.Play, size, Colors.Quiet); NodeType.AiNote -> Icon(Icons.Sparkles, size, Colors.Quiet)
    else -> Icon(Icons.FileText, size, Colors.Quiet)
}

private fun kinds(withNotes: Boolean) = if (withNotes) arrayOf(NodeType.Folder, NodeType.Lecture, NodeType.Note) else arrayOf(NodeType.Folder, NodeType.Lecture)
fun app.notetaking.application.Library.sorted(parent: Id?, vararg types: NodeType) = children(parent, *types).sortedBy { it.type.ordinal }

@Composable
private fun Tree(m: AppModel, library: app.notetaking.application.Library, parent: Id?, depth: Int, withNotes: Boolean, drag: TreeDrag) {
    val settings by m.s.prefs.settings.collectAsState()
    for (n in library.sorted(parent, *kinds(withNotes))) key(n.id) {
        val inside = library.children(n.id, *kinds(withNotes)); val open = n.id in settings.expanded
        val on = when (val p = m.nav.place) { is Place.Inside -> p.id == n.id; is Place.Note -> p.id == n.id; else -> false }
        val over = drag.drop(m)?.let { it.parent == n.id && it.line == null } == true
        DisposableEffect(n.id) { onDispose { drag.rows.remove(n.id) } }
        // A finger needs more room than a mouse (UI-4).
        val arrow = if (m.s.platform.isTablet) MinTouch else 28.dp
        Row(
            Modifier.fillMaxWidth().height(MinTouch).padding(start = (depth * 18).dp).background(if (on || over) Colors.SidebarSelected else Color.Transparent, RoundedCornerShape(9.dp))
                .onGloballyPositioned { drag.rows[n.id] = it.boundsInRoot() }.dragging(m, n, drag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (inside.isNotEmpty()) Pressable({ m.toggle(n.id) }, Modifier.width(arrow).fillMaxHeight(), "${if (open) "Collapse" else "Expand"} ${n.name}", hover = Colors.Hover) { Icon(if (open) Icons.ChevronDown else Icons.ChevronRight, 16.dp, Colors.Quiet) }
            else Spacer(Modifier.width(arrow))
            Pressable({ m.open(n) }, Modifier.weight(1f).fillMaxHeight().testTag("tree-${n.name}").semantics { if (on) stateDescription = "Open" }, hover = if (on) Color.Transparent else Colors.SidebarHover, round = 9.dp, align = Alignment.CenterStart) {
                Row(Modifier.padding(end = 10.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    NodeIcon(n); Label(n.shortName, Modifier.weight(1f), weight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                    if (n.isSubject) Box(Modifier.hoverLabel("Subject in Study")) { Icon(Icons.BookOpen, 18.dp, Colors.Quiet) }
                    if (n.hasPrompt) Box(Modifier.hoverLabel("Has its own prompt")) { Icon(Icons.MessageSquareText, 18.dp, Colors.Quiet) }
                }
            }
        }
        if (open) Tree(m, library, n.id, depth + 1, withNotes, drag)
    }
}

/** With the mouse at once, with pen or finger after holding, so that scrolling still works. */
private fun Modifier.dragging(m: AppModel, n: NodeState, drag: TreeDrag): Modifier {
    // Always the place itself. Adding up the way would count its first pixels twice.
    fun follow(o: Offset) { drag.rows[n.id]?.let { drag.at = it.topLeft + o } }
    fun start(o: Offset) { follow(o); drag.item = n }
    fun end() { val to = drag.drop(m); drag.item = null; if (to != null) { if (to.line != null) m.placeFolder(n.id, to.parent, to.before) else m.move(n.id, to.parent) } }
    return if (m.s.platform.isTablet) pointerInput(n) { detectDragGesturesAfterLongPress(::start, ::end, { drag.item = null }) { c, _ -> c.consume(); follow(c.position) } }
    else pointerInput(n) { detectDragGestures(::start, ::end, { drag.item = null }) { c, _ -> c.consume(); follow(c.position) } }
}

fun newItems(m: AppModel) = listOf(
    MenuItem(Icons.FilePlus, "Note") { newNoteDialog(m) }, MenuItem(Icons.Infinity, "Whiteboard") { newBoardDialog(m) },
    MenuItem(Icons.GraduationCap, "Lecture") { newLectureDialog(m) },
    MenuItem(Icons.FolderPlus, "Folder") { newFolderDialog(m) }, MenuItem(Icons.FileUp, "Import a PDF") { importPdf(m) },
)
