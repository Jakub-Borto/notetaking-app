package app.notetaking.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.notetaking.application.*
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.edit.visibleLines
import app.notetaking.domain.geometry.*
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.*
import app.notetaking.ui.canvas.*
import app.notetaking.ui.design.*
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---- bringing PDFs in (PDF-1)

/** Copies a PDF in and lists it. The original is never changed. */
suspend fun AppModel.importInto(parent: Id?, f: PickedFile): Id {
    val pages = s.pdf.pages(f.path)
    val ref = s.files.add(f.path, "pdf").copy(pages = pages.size)
    return s.organizer.file(NodeType.Pdf, pdfName(f.name), parent, ref)
}
fun pdfName(file: String) = file.removeSuffix(".pdf").removeSuffix(".PDF")

/** In a lecture the PDF becomes one of its slides. In a note it is there to choose slides from. Anywhere else it opens as a note to write on. */
fun importPdf(m: AppModel) {
    val note = (m.nav.place as? Place.Note)?.id; val here = m.here
    val lecture = here?.takeIf { it.type == NodeType.Lecture }
    m.show { close ->
        fun choose() {
            close()
            m.run("The PDF could not be imported.", "importing a PDF") {
                val files = m.s.platform.pick(Pick.Pdf, many = lecture != null)
                if (files.isEmpty()) return@run
                m.toasts.show("Importing…")
                for (f in files) {
                    val parent = lecture?.id ?: note
                    if (parent != null) { m.importInto(parent, f); m.toasts.show(if (note != null) "PDF imported. Choose your slides." else "PDF imported") } else {
                        val id = m.importInto(here?.id, f); writeOnPdf(m, m.library.all.getValue(id), here?.id)
                    }
                }
                if (note != null) m.panels.side = "slides"
            }
        }
        AppDialog("Import a PDF", close, buttons = { AppButton("Cancel", close) }) {
            DashedButton("Choose a PDF", Icons.FileUp, ::choose, Modifier.fillMaxWidth().height(130.dp))
            Quiet(if (lecture == null && note == null) "It opens as a note, so you can write on every page. To choose single slides, import it into a lecture. Your original file is never changed." else "Your original file is never changed.", maxLines = 4)
        }
    }
}

private fun slideRef(n: NodeState, index: Int, size: PdfPageSize, width: Int = Edits.SLIDE_WIDTH) = SlideRef(n.file!!.hash, index, width, (width.toDouble() * size.height / size.width).roundToInt())

/** A whole PDF as a note: every page in its own size (PDF-6). */
fun writeOnPdf(m: AppModel, n: NodeState, parent: Id? = n.parent) = m.run("The PDF could not be opened as a note.", "opening a PDF as a note") {
    val path = m.s.files.path(n.file!!.hash) ?: return@run m.toasts.show("This PDF is still waiting for OneDrive.")
    val sizes = m.s.pdf.pages(path)
    val note = m.s.organizer.note(n.name, parent, PageType.Slide); var order: String? = null
    m.store.commit(sizes.mapIndexed { i, s -> order = Order.between(order, null, m.store.device.take(3)); val id = newId(); Draft(note, id, id, Change.PageCreate(order!!, PageType.Slide, IntRect(0, 0, s.width, s.height), SlideRef(n.file!!.hash, i, s.width, s.height))) })
    m.go(Place.Note(note))
}

/** Every page of a PDF becomes a page of this note, behind the others (PDF-12). */
fun importPages(m: AppModel, tab: NoteTab) = m.run("The PDF could not be imported.", "importing a PDF as pages") {
    val f = m.s.platform.pick(Pick.Pdf, many = false).firstOrNull() ?: return@run
    val sizes = m.s.pdf.pages(f.path); val last = tab.note.pages.value.lastOrNull()
    fun add(width: Int?) = m.run("The PDF could not be imported.", "importing a PDF as pages") {
        m.toasts.show("Importing…")
        val pdf = m.importInto(tab.note.id, f); val n = m.library.all.getValue(pdf); val at = tab.note.pages.value.size; var order = tab.note.pages.value.lastOrNull()?.order
        tab.note.edit(sizes.mapIndexed { i, s -> order = Order.between(order, null, m.store.device.take(3)); val id = newId(); val slide = slideRef(n, i, s, width ?: s.width); Draft(tab.note.id, id, id, Change.PageCreate(order!!, PageType.Slide, slide.rect, slide)) })
        tab.controller.showPage(at); m.toasts.show("${plural(sizes.size, "page")} added", "Undo") { undo(m, tab) }
    }
    // Without other pages there is nothing to fit to.
    if (last == null) { add(null); return@run }
    m.show { close ->
        var fit by remember { mutableStateOf(true) }
        AppDialog("Add ${plural(sizes.size, "page")} from “${pdfName(f.name)}”", close, buttons = { AppButton("Cancel", close); AppButton("Add ${plural(sizes.size, "page")}", { close(); add(if (fit) last.rect.width else null) }, icon = Icons.Plus, kind = ButtonKind.Primary) }) {
            Column {
                CheckRow("Fit to the other pages", fit, { fit = true }, "${last.rect.width / 100} mm wide, like page ${tab.note.pages.value.size}", true)
                CheckRow("Keep the size of the PDF", !fit, { fit = false }, sizes[0].let { "${it.width / 100} × ${it.height / 100} mm" }, true)
            }
            Quiet("They are added at the end of the note. You can write on them.", maxLines = 3)
        }
    }
}

fun pdfDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    AppDialog(n.name, close, buttons = {
        AppButton("Close", close)
        AppButton("Read it", { close(); m.open(n) }, icon = Icons.FileText)
        AppButton("New note with slides", { close(); m.create(n.name, { m.s.organizer.note(n.name, n.parent, PageType.Slide) }) { m.panels.pdf = n.id; m.panels.side = "slides"; m.go(Place.Note(it)) } })
        AppButton("Write on it", { close(); writeOnPdf(m, n) }, kind = ButtonKind.Primary)
    }) {
        SlidePicture(m, n.file!!.hash, 0, Modifier.fillMaxWidth().height(220.dp))
        Label("${plural(n.file!!.pages, "slide")}, ${size(n.file!!.size)}", color = Colors.Quiet)
        Label("Just read it in a tab, write on every page, or choose single slides for a note.", color = Colors.Quiet, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified)
    }
}

/** A slide as it looks, or its number while it is being drawn. */
@Composable
fun SlidePicture(m: AppModel, file: String, index: Int, modifier: Modifier) = BoxWithConstraints(modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFEAF0FB)), Alignment.Center) {
    m.pictures.version
    val image = m.pictures.slide(SlideRef(file, index, 1000, 1000), constraints.maxWidth / 1000.0)
    if (image == null) Label("Slide ${index + 1}", weight = FontWeight.Bold, color = Color(0xFF2F4470))
    else Canvas(Modifier.fillMaxSize()) {
        val k = minOf(size.width / image.width, size.height / image.height); val w = (image.width * k).toInt(); val h = (image.height * k).toInt()
        drawImage(image, IntOffset.Zero, IntSize(image.width, image.height), IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), IntSize(w, h), filterQuality = FilterQuality.Medium)
    }
}

// ---- the slide panel (PDF-2, PDF-3, PDF-4)

/** The PDFs a note can take slides from: those of its lecture and its own. */
private fun pdfs(library: Library, note: Id): List<NodeState> { val n = library[note] ?: return emptyList(); val up = library.parentOf(n); return (if (up?.type == NodeType.Lecture) library.children(up.id, NodeType.Pdf) else emptyList()) + library.children(note, NodeType.Pdf) }

fun openSlides(m: AppModel, tab: NoteTab) { m.panels.side = "slides"; if (pdfs(m.library, tab.note.id).isEmpty() && m.here?.type != NodeType.Lecture) importPdf(m) }

private fun chosen(m: AppModel, tab: NoteTab): NodeState? {
    val all = pdfs(m.library, tab.note.id); val last = tab.note.pages.value.lastOrNull { it.slide != null }?.slide?.file
    return all.firstOrNull { it.id == m.panels.pdf } ?: all.firstOrNull { it.file?.hash == last } ?: all.firstOrNull()
}

/** The slide after the last one in the note, from the same PDF. */
private fun next(m: AppModel, tab: NoteTab): Pair<NodeState, Int>? {
    val s = tab.note.pages.value.lastOrNull { it.slide != null }?.slide ?: return null
    val n = pdfs(m.library, tab.note.id).firstOrNull { it.file?.hash == s.file } ?: m.library.all.values.firstOrNull { it.file?.hash == s.file } ?: return null
    val used = tab.note.pages.value.mapNotNull { it.slide }.filter { it.file == s.file }.map { it.index }.toSet()
    return (s.index + 1 until n.file!!.pages).firstOrNull { it !in used }?.let { n to it }
}
fun nextSlideName(m: AppModel, tab: NoteTab) = next(m, tab)?.let { "slide ${it.second + 1}" } ?: "a page"
fun addNextSlide(m: AppModel, tab: NoteTab, last: PageState) { val (n, i) = next(m, tab) ?: return pageTypeDialog(m, tab); addSlides(m, tab, n, listOf(i), tab.note.pages.value.size - 1) }

/** Each slide becomes a page of its own, in order, after page [after]. */
fun addSlides(m: AppModel, tab: NoteTab, n: NodeState, indices: List<Int>, after: Int) = m.run("The slide could not be added.", "adding slides") {
    val path = m.s.files.path(n.file!!.hash) ?: return@run m.toasts.show("This PDF is still waiting for OneDrive.")
    val sizes = m.s.pdf.pages(path); val pages = tab.note.pages.value; val at = (after + 1).coerceIn(0, pages.size)
    var order = pages.getOrNull(at - 1)?.order; val end = pages.getOrNull(at)?.order
    tab.note.edit(indices.map { i -> order = Order.between(order, end, m.store.device.take(3)); val id = newId(); val s = slideRef(n, i, sizes[i]); Draft(tab.note.id, id, id, Change.PageCreate(order!!, PageType.Slide, Edits.firstRect(PageType.Slide, s), s)) })
    tab.controller.showPage(at)
    m.toasts.show(if (indices.size > 1) "${indices.size} slides added, each on its own page" else if (at > 0) "Slide ${indices[0] + 1} added after page $at" else "Slide ${indices[0] + 1} added")
}

@Composable
fun SlidesPanel(m: AppModel, tab: NoteTab, close: () -> Unit) {
    val library by m.store.library.collectAsState(); val pages by tab.note.pages.collectAsState()
    val all = pdfs(library, tab.note.id); val up = library[tab.note.id]?.let(library::parentOf); val n = chosen(m, tab)
    Panel(if (up?.type == NodeType.Lecture) "${up.shortName} slides" else "Slides", close) {
        if (n == null) { Label(if (up?.type == NodeType.Lecture) "This lecture has no slides yet. Import its PDF to choose slides from it." else "This note isn’t in a lecture. Import a PDF to choose slides from it.", color = Colors.Quiet); AppButton("Import a PDF", { importPdf(m) }, icon = Icons.Plus); return@Panel }
        if (all.size > 1) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (p in all) Pressable({ m.panels.pdf = p.id }, Modifier.fillMaxWidth().height(MinTouch), p.name, background = if (p.id == n.id) Colors.Active else Colors.Card, align = Alignment.CenterStart) { Row(Modifier.padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Icons.Presentation, 18.dp); Label(p.name, maxLines = 1) } } }
        Quiet("Each slide gets its own page. Drag the blue squares on the page to change the space around it.", maxLines = 4)
        val used = pages.mapNotNull { it.slide }.filter { it.file == n.file!!.hash }.map { it.index }.toSet(); val count = n.file!!.pages
        AppButton("Add all slides", { val rest = (0 until count).filter { it !in used }; if (rest.isEmpty()) m.toasts.show("All slides are already in this note") else addSlides(m, tab, n, rest, pages.size - 1) }, Modifier.fillMaxWidth(), Icons.Files)
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f).testTag("slides"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(List(count) { it }, { it }) { i ->
                CardBox(Modifier.fillMaxWidth()) { Column(Modifier.padding(8.dp), Arrangement.spacedBy(8.dp)) {
                    SlidePicture(m, n.file!!.hash, i, Modifier.fillMaxWidth().height(84.dp))
                    val done = i in used
                    Pressable({ addSlides(m, tab, n, listOf(i), if (pages.isEmpty()) -1 else tab.controller.currentPage) }, Modifier.fillMaxWidth().height(MinTouch), if (done) "Slide ${i + 1} is added, add it again" else "Add slide ${i + 1}", background = Colors.Card, border = androidx.compose.foundation.BorderStroke(1.dp, Colors.Line)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { if (done) Icon(Icons.CircleCheck, 18.dp, Colors.Ok); Label(if (done) "Added" else "Add", weight = FontWeight.SemiBold) }
                    }
                } }
            }
        }
    }
}

// ---- export (PDF-7, PDF-8, PDF-9)

/** Everything on a page as the PDF writer wants it. */
suspend fun AppModel.pdfPage(p: PageState, objects: List<ObjectState>, grid: Boolean, rect: IntRect = p.rect): PdfPage = withContext(s.workers) {
    val items = objects.filter { it.isShown && it.bounds.touches(rect) }.sortedWith(ObjectState.DRAW_ORDER).flatMap { o ->
        val c = o.content!!
        when {
            c.ink != null -> listOf(PdfItem.Lines(c.ink!!.color, o.visibleLines(), true, o.transform))
            c.shape != null -> listOf(PdfItem.Lines(o.shape!!.color, o.visibleLines(), false, o.transform))
            c.image != null -> s.files.path(c.image!!.file.hash)?.let { listOf(PdfItem.Picture(it, o.box!!, o.transform)) }.orEmpty()
            else -> texts?.let { t -> val all = o.textBoxes(t); all.map { (b, text) -> PdfItem.Text(b, if (all.size > 1) 0xB9C4D6 else 0, t.runs(text, b), o.transform) } }.orEmpty()
        }
    }
    PdfPage(rect, grid, p.slide, p.slide?.let { s.files.path(it.file) }, items)
}

/** Writes a note as a PDF. [only]: page numbers from 0, or all. Returns the number of pages written. */
suspend fun AppModel.writePdf(note: Id, target: String, grid: Boolean, split: Boolean, only: Set<Int>? = null, progress: (Int, Int) -> Unit = { _, _ -> }): Int {
    tabs[note]?.let { t -> t.text?.let { saveText(this, t, it) }; t.note.flush() }
    val pages = store.pages(note).filter { it.isShown }.filterIndexed { i, _ -> only == null || i in only }
    val out = ArrayList<PdfPage>()
    for (p in pages) {
        val objects = store.objects(p.id)
        if (split && p.type == PageType.Endless) { var y = p.rect.y0; while (y < p.rect.y1) { out += pdfPage(p, objects, grid, IntRect(p.rect.x0, y, p.rect.x1, y + A4_HEIGHT)); y += A4_HEIGHT } } else out += pdfPage(p, objects, grid, if (p.isBoard) Edits.used(objects) else p.rect)
    }
    s.pdf.write(out, library.all[note]?.name.orEmpty(), target) { progress(it, out.size) }
    return out.size
}

/** A name that every system accepts for a file. */
fun fileName(name: String) = name.map { if (it in "\\/:*?\"<>|" || it < ' ') '-' else it }.joinToString("").trim().trimEnd('.').take(80).ifEmpty { "Note" }

fun exportDialog(m: AppModel, tab: NoteTab) {
    val pages = tab.note.pages.value; if (pages.isEmpty()) return m.toasts.show("There are no pages to export yet.")
    m.show { close ->
        var name by remember { mutableStateOf(m.library[tab.note.id]?.name.orEmpty()) }; var which by remember { mutableIntStateOf(0) }; var list by remember { mutableStateOf("") }
        var grid by remember { mutableStateOf(true) }; var split by remember { mutableStateOf(true) }; var done by remember { mutableStateOf<Pair<Int, Int>?>(null) }; var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        val chosen = when (which) { 0 -> null; 1 -> setOf(tab.controller.currentPage); else -> pageNumbers(list, pages.size) }
        fun start() {
            job = m.run("The PDF could not be made.", "exporting a PDF") {
                try {
                    val file = "${m.s.outFolder}/${newId()}.pdf"
                    m.writePdf(tab.note.id, file, grid, split, chosen) { a, b -> m.scope.launch { done = a to b } }
                    close(); m.s.platform.deliver(listOf(OutFile(fileName(name) + ".pdf", file)), "Export PDF")?.let { m.toasts.show(it) }
                } finally { done = null; job = null }
            }
        }
        fun stop() { job?.cancel(); close() }
        AppDialog("Export note as PDF", ::stop, buttons = { AppButton("Cancel", ::stop); AppButton("Export PDF", ::start, icon = Icons.FileDown, kind = ButtonKind.Primary, enabled = job == null && (chosen == null || chosen.isNotEmpty())) }) {
            // No keyboard over the choices on the tablet: the name is usually right.
            if (m.s.platform.isTablet) TextInput(name, { name = it }, Modifier.fillMaxWidth(), "Name", "File name") else FirstInput(name, { name = it }, "File name", "Name")
            val board = pages[0].isBoard
            Column {
                if (!board) { CheckRow("Whole note", which == 0, { which = 0 }, plural(pages.size, "page"), true); CheckRow("This page", which == 1, { which = 1 }, "Page ${tab.controller.currentPage + 1}", true); CheckRow("Choose pages", which == 2, { which = 2 }, radio = true) }
                if (which == 2) TextInput(list, { list = it }, Modifier.fillMaxWidth().padding(bottom = 10.dp), "For example 1-3, 5")
                CheckRow("Show the grid", grid, { grid = it }); if (pages.any { it.type == PageType.Endless }) CheckRow("Split endless pages into A4 pages", split, { split = it })
            }
            val d = done; if (job != null) { Label(if (d == null) "Preparing…" else "Page ${d.first} of ${d.second}", color = Colors.Quiet); ProgressBar(if (d == null) 0f else d.first.toFloat() / d.second, Modifier.fillMaxWidth()) }
            if (board) Quiet("One page, as large as everything on the whiteboard.", maxLines = 2) else Quiet("Every ${if (pages.any { it.type == PageType.Endless }) "other " else ""}page keeps its own size.")
        }
    }
}

/** "1-3, 5" as numbers from 0. */
fun pageNumbers(text: String, count: Int): Set<Int> = text.split(',', ';', ' ').filter { it.isNotBlank() }.flatMap { p -> val a = p.trim().split('-'); val from = a[0].toIntOrNull() ?: return@flatMap emptyList(); val to = if (a.size > 1) a[1].toIntOrNull() ?: count else from; (from..minOf(to, count)).map { it - 1 } }.filter { it in 0 until count }.toSet()
