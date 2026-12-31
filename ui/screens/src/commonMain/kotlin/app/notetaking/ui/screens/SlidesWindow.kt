package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*

/** Linked pages that are open over a quiz. Each PDF keeps its place while the window is open. */
class SlidesOver(val lecture: Id, val sources: List<Source>, start: Int) { var at by mutableStateOf(start); val tabs = HashMap<Int, PdfTab>() }

/** The whole PDF, only for reading, on the page that helps (SRC-1). Nothing in the quiz changes. */
@Composable
fun SlidesWindow(m: AppModel, w: SlidesOver, close: () -> Unit) {
    val p = w.sources[w.at]; val library by m.store.library.collectAsState(); val n = library.all[p.file]; val hash = n?.file?.hash; val ai = n?.type == NodeType.AiNote; val tab = w.tabs.getOrPut(w.at) { PdfTab(p.file) }
    var waiting by remember(p.file) { mutableStateOf(false) }; var moved by remember(w.at) { mutableStateOf(false) }
    LaunchedEffect(w.at, m.arrivals) { if (tab.pages != null || hash == null || library[p.file] == null) return@LaunchedEffect; val path = m.s.files.path(hash); waiting = path == null; if (path != null) m.launchReporting("The PDF could not be opened.", "opening a linked page") { tab.pages = m.read { m.s.pdf.pages(path) } } }
    // The page can only be shown when it is known how large everything is.
    LaunchedEffect(w.at, tab.pages, tab.view) { if (!moved && tab.pages != null && tab.view.width > 0) { tab.show(p.page); moved = true } }
    val narrow = LocalNarrow.current; val room = LocalRoom.current; /* On a phone every bit of room counts. */ val full = room.tight || room.low; val round = RoundedCornerShape(if (full) 0.dp else 16.dp)
    Box(Modifier.fillMaxSize().background(Colors.Scrim).pointerInput(w) { detectTapGestures { close() } }.windowInsetsPadding(WindowInsets.safeDrawing).padding(if (full) 0.dp else if (narrow) 6.dp else 24.dp), Alignment.Center) {
        Column(Modifier.widthIn(max = 1200.dp).fillMaxSize().clip(round).background(Colors.Card).border(1.dp, Colors.LineStrong, round).pointerInput(w) { detectTapGestures { } }.testTag("slides-window")) {
            FlowRow(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).widthIn(min = 150.dp)) {
                    val pages = tab.pages?.size; val word = if (ai) "Page" else "Slide"; Label(if (pages == null) sourceName(m, p) else "$word ${tab.current + 1} of $pages", Modifier.testTag("slide-place"), 19.sp, FontWeight.Bold, maxLines = 1)
                    // Which of several PDFs it is (SRC-3).
                    if (n != null && library.children(w.lecture, n.type).size > 1) Quiet(n.name) else if (ai) Quiet("AI note")
                }
                if (tab.pages != null && moved && tab.current != p.page) AppButton("Back to ${if (ai) "page" else "slide"} ${p.page + 1}", { tab.show(p.page) }, icon = Icons.Undo2)
                if (w.sources.size > 1) w.sources.forEachIndexed { i, x -> val on = i == w.at; Pressable({ w.at = i }, Modifier.height(MinTouch), sourceName(m, x), background = if (on) Colors.Active else Colors.Card, hover = if (on) Colors.Active else Colors.Hover, border = androidx.compose.foundation.BorderStroke(1.dp, if (on) Colors.Active else Colors.Line)) { Label(sourceName(m, x), Modifier.padding(horizontal = 14.dp), weight = FontWeight.SemiBold, color = if (on) Colors.OnActive else Colors.Text, maxLines = 1) } }
                IconButton(Icons.Minus, "Smaller", { tab.zoomBy(.8f, Offset(tab.view.width / 2, tab.view.height / 2)) }, color = Colors.Text); IconButton(Icons.Plus, "Larger", { tab.zoomBy(1.25f, Offset(tab.view.width / 2, tab.view.height / 2)) }, color = Colors.Text)
                IconButton(Icons.X, "Close the ${if (ai) "AI note" else "slides"}", close, color = Colors.Text, shortcut = "Escape")
            }
            Line()
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight().background(Colors.Desk), Alignment.Center) {
                    // The quiz goes on without it (SRC-4).
                    if (n == null || hash == null) Label("This PDF was deleted.", color = Colors.Quiet) else if (library[p.file] == null) Label("This PDF is in the bin.", color = Colors.Quiet)
                    else if (tab.pages != null) key(w.at) { PdfPages(m, tab, hash) } else if (waiting) Label("This PDF is still waiting for OneDrive.", color = Colors.Quiet) else Later { Label("Opening…", color = Colors.Quiet) }
                }
                if (!m.s.platform.isTablet && tab.pages != null) ScrollBar({ tab.scrolled }, { tab.progress.second }, tab::scrollTo)
            }
        }
    }
}
