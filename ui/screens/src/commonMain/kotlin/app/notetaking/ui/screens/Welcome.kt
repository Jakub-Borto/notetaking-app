package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

/** The first start: connect OneDrive, or use the app offline (HELP-2). */
fun welcomeDialog(m: AppModel) {
    val a = m.s.sync.account ?: return
    fun done() { m.scope.launchUpdate(m) { it.copy(firstStartDone = true) } }
    m.show { close ->
        AppDialog("Welcome", { done(); close() }, buttons = { AppButton("Use it offline", { done(); close() }); AppButton("Connect OneDrive", { done(); close(); connectOneDrive(m, a) }, kind = ButtonKind.Primary) }) {
            Label("OneDrive keeps your notes the same on all your devices, and it is the second copy of everything you write.", lineHeight = 24.sp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Paste the client ID of your Microsoft app", "Sign in on the page that opens in your browser", if (m.s.platform.word == "phone") "Wait until your notes are here. Large files come last, and you can use the app meanwhile" else "Do the same on your other devices").forEachIndexed { i, t -> Row { Label("${i + 1}.", Modifier.width(26.dp), color = Colors.Quiet); Label(t) } } }
            Quiet("You can also do this later in Settings. Until then, your notes are only on this device.", maxLines = 3)
        }
    }
}

/** What is said the first time something is used (HELP-1). Short, and the help page has more. */
val TIPS = mapOf(
    "write" to "The pen draws, one finger scrolls, two fingers zoom. Hold the S Pen button to erase.",
    "draw" to "Draw with the left mouse button and erase with the right one. Ctrl and the mouse wheel zoom.",
    "eraser" to "The eraser removes only what the circle touches. Press it again to change its size.",
    "lasso" to "Draw around things to select them. Only selected things can be moved, resized, rotated or copied.",
    "laser" to "Show something without changing the note. It disappears a few seconds after you lift the pen. Keep drawing and it stays.",
    "text" to "Press on the page to type there. Drag the blue dots to change the size of the box, and the round handle below it to move it.",
    "shapes" to "Pick a shape and drag on the page. You can also draw one by hand and hold the pen still at the end.",
    "slides" to "Press “Add” below a slide to give it its own page. You can write on the slide and around it.",
    "pages" to "Press a page to jump to it. Hold and drag it to another place to change the order.",
    "lecture" to "Add as many notes, slides, recordings and AI notes as you like. To choose several files at once, hold the first one, or hold Ctrl on the laptop.",
    "study" to "Start with what is there for today. The quiz and the cards decide by themselves what comes back and when.",
    "queue" to "Lectures open one after the other. The next one is offered when the last one is known well enough. Drag them to change the order.",
    "quiz" to "Every answer is saved at once. You can close the quiz at any time and go on later.",
    "cards" to "Say the answer in your head, then turn the card and say how well you knew it. The question mark explains the four buttons.",
    "resize" to "Drag the blue squares to change the size of this page. Undo brings back what was cut off.",
)

fun AppModel.showTip(key: String) { if (tip != key && key !in s.prefs.settings.value.tipsSeen) { tip = key; scope.launchUpdate(this) { it.copy(tipsSeen = it.tipsSeen + key) } } }

/** It has its own line and never lies over the page. */
@Composable
fun TipLine(m: AppModel) {
    val text = m.tip?.let(TIPS::get) ?: return
    Row(Modifier.fillMaxWidth().background(Colors.Card).padding(start = 18.dp, end = 8.dp).heightIn(min = 48.dp).testTag("tip"), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Icons.Lightbulb, 20.dp, Colors.Highlight); Label(text, Modifier.weight(1f).padding(vertical = 8.dp), size = 15.sp, lineHeight = 21.sp); AppButton("Got it", { m.tip = null }) }
}

// ---- storage (SET-3)

class StorageUse(val notes: Long, val backups: Long, val slides: Long, val recordings: Long, val pictures: Long)

suspend fun AppModel.storage(): StorageUse {
    val here = s.files.all(); val nodes = library.all.values.filter { it.file != null }; fun of(t: NodeType) = nodes.filter { it.type == t }.map { it.file!!.hash }.distinct().sumOf { here[it] ?: 0L }
    val slides = of(NodeType.Pdf); val recordings = of(NodeType.Recording); val backups = s.packer.size("${s.notesFolder}/backups")
    return StorageUse(s.packer.size(s.notesFolder) - backups, backups, slides, recordings, here.values.sum() - slides - recordings)
}

fun sizeText(bytes: Long): String = when { bytes < 1_000_000 -> "${(bytes + 999) / 1000} KB"; bytes < 1_000_000_000 -> "${bytes / 1_000_000}.${bytes % 1_000_000 / 100_000} MB"; else -> "${bytes / 1_000_000_000}.${bytes % 1_000_000_000 / 100_000_000} GB" }

fun storageDialog(m: AppModel): Unit = m.show { close ->
    val use by produceState<StorageUse?>(null) { m.launchReporting("The storage could not be measured.", "measuring the storage") { value = m.storage() } }
    AppDialog("Storage on this device", close, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
        val u = use; if (u == null) Label("Counting…", color = Colors.Quiet) else Column { for ((name, size) in listOf("Notes with their history" to u.notes, "Slides and PDFs" to u.slides, "Recordings" to u.recordings, "Images" to u.pictures, "Backups on this device" to u.backups, "Together" to u.run { notes + slides + recordings + pictures + backups })) { Line(); Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) { Label(name, Modifier.weight(1f), weight = if (name == "Together") FontWeight.Bold else FontWeight.Normal); Label(sizeText(size), color = Colors.Quiet) } } }
    }
}

// ---- export everything (SAVE-6)

fun exportEverythingDialog(m: AppModel): Unit = m.show { close ->
    var job by remember { mutableStateOf<Job?>(null) }; var step by remember { mutableStateOf("" to 0f) }
    fun stop() { job?.cancel(); close() }
    fun start() { job = m.run("The export did not work.", "exporting everything") { try {
        if (!m.saveEverything()) return@run
        val f = m.exportEverything { text, part -> step = text to part }; close(); m.s.platform.deliver(listOf(f), "Export everything")?.let { m.toasts.show(it) }
    } finally { job = null } } }
    AppDialog("Export everything", ::stop, buttons = { AppButton("Cancel", ::stop); AppButton("Export", ::start, icon = Icons.FileDown, kind = ButtonKind.Primary, enabled = job == null) }) {
        Label("Makes one zip with all your folders. Every note is in it as a PDF and as data, with its images, slides, recordings and AI notes. Questions and your answers are in it too.", lineHeight = 24.sp)
        Quiet("Anything can open these files, even without this app. With many recordings it can take some minutes.", maxLines = 3)
        if (job != null) Doing(step.first.ifEmpty { "Preparing…" }, step.second)
    }
}

/** The questions and the flashcards of a lecture, each in the format of an import, and the answers for the table (DATA-7). */
private suspend fun AppModel.exportQuestions(x: NodeState, answered: MutableList<app.notetaking.application.study.StudyExport.Answered>): Map<Deck, app.notetaking.application.study.StudyExport.Questions> {
    val removed = store.imports().filter { it.isBinned }.map { it.id }.toSet(); val items = store.items(x.id).filter { !it.isBinned && it.made!!.value.import !in removed }
    for (i in items) for (a in store.answers(i.id)) answered += app.notetaking.application.study.StudyExport.Answered(x.name, i, a)
    val files = library.inside(x).associate { it.id to (it.name to (it.type == NodeType.AiNote)) }; return items.groupBy { it.deck }.mapValues { (_, l) -> app.notetaking.application.study.StudyExport.questions(x.name, l, files) }
}

suspend fun AppModel.exportEverything(step: (String, Float) -> Unit): OutFile {
    val folder = s.packer.folder("export"); val out = ArrayList<OutFile>(); val used = HashSet<String>(); val missing = ArrayList<String>(); val problems = ArrayList<String>(); val l = library; var n = 0
    val all = l.all.values.count { !l.isBinned(it) && it.type != NodeType.Shape }.coerceAtLeast(1); var done = 0
    /** Names can repeat in the app, but not in a zip. */
    fun place(path: String, end: String = ""): String { var p = "$path$end"; var i = 2; while (!used.add(p.lowercase())) p = "$path ${i++}$end"; return p }
    suspend fun text(name: String, text: String) { val f = "$folder/${n++}"; s.packer.text(f, text); out += OutFile(name, f) }
    val names = HashMap<String, String>(); val answered = ArrayList<app.notetaking.application.study.StudyExport.Answered>()
    suspend fun go(x: NodeState, at: String) {
        val base = "$at${fileName(x.name)}"; done++; val part = done.toFloat() / all; fun say(page: String) = step("${done.coerceAtMost(all)} of $all: “${x.name}”$page", (part * .8f).coerceAtMost(.8f))
        say("")
        when (x.type) {
            NodeType.Folder, NodeType.Lecture -> {
                val here = place(base); x.prompt?.let { text("$here/Prompt.txt", it) }
                for (u in PromptUse.entries - PromptUse.Notes) x.promptText(u.code)?.let { text("$here/Prompt, ${u.label}.txt", it) }
                for (u in PromptUse.entries) x.promptFile(u.code)?.let { f -> text(place("$here/Prompt, ${u.label}, ${f.name!!.substringBeforeLast('.')}", ".${f.name!!.substringAfterLast('.')}"), f.text) }
                for (c in l.inside(x).filter { l.parentOf(it)?.id == x.id && !it.isBinned }.sortedBy { it.type != NodeType.Pdf }) go(c, "$here/")
                if (x.type == NodeType.Lecture) for ((deck, q) in exportQuestions(x, answered)) {
                    val at = "$here/${if (deck == Deck.Quiz) "Quiz" else "Flashcards"}"; text("$at/questions.json", q.json)
                    for ((name, f) in q.pictures) { val path = s.files.path(f.hash); if (path == null) missing += "a picture of a question in ${x.name}" else out += OutFile("$at/$name", path) }
                }
            }
            NodeType.Pdf, NodeType.Recording, NodeType.AiNote -> if (x.file == null) text(place(base, ".md"), x.text.sorted.joinToString("\n\n---\n\n") { it.value.text }) else { val f = x.file!!; val path = s.files.path(f.hash); if (path == null) missing += x.name else { val name = place(base.removeSuffix(".${f.extension}"), ".${f.extension}"); names[f.hash] = name.substringAfterLast('/'); out += OutFile(name, path) } }
            NodeType.Note -> {
                val pages = store.pages(x.id).filter { it.isShown }.map { it to store.objects(it.id) }; val here = place(base, ".pdf").removeSuffix(".pdf")
                val pdf = "$folder/${n++}"
                // One damaged image must not keep all other notes from being exported.
                try { if (writePdf(x.id, pdf, true, false) { a, b -> if (b > 1) say(", page $a of $b") } > 0) out += OutFile("$here.pdf", pdf) } catch (e: CancellationException) { throw e } catch (e: Exception) { problems += "$here.pdf could not be made: ${e.message}. Its content is in $here.json." }
                val pictures = pages.flatMap { it.second }.filter { it.isShown }.mapNotNull { it.content?.image?.file }.distinctBy { it.hash }
                for (f in pictures) { val path = s.files.path(f.hash); if (path == null) missing += "an image in ${x.name}" else { names[f.hash] = "${f.hash.take(12)}.${f.extension}"; out += OutFile("$here images/${names[f.hash]}", path) } }
                val typed = pages.flatMap { (_, o) -> o.filter { it.isShown && it.content?.text != null }.sortedBy { it.bounds.y0 }.flatMap { b -> b.text.sorted.map { it.value.text } } }.filter { it.isNotBlank() }
                if (typed.isNotEmpty()) text("$here.txt", typed.joinToString("\n\n"))
                text("$here.json", noteJson(x.name, pages) { names[it] })
            }
            NodeType.Shape -> Unit
        }
    }
    for (x in l.children(null, NodeType.Folder, NodeType.Lecture, NodeType.Note)) go(x, "")
    for (x in l.bin.filter { it.type != NodeType.Shape }) go(x, "Bin/")
    if (answered.isNotEmpty()) text("Study answers.html", app.notetaking.application.study.StudyExport.answers(answered) { ms, _ -> "${dayDate(ms)}, ${clock(ms)}" })
    if (missing.isNotEmpty()) text("Missing.txt", "These files are not on this device yet. Sync first and export again to get them.\n\n" + missing.joinToString("\n"))
    if (problems.isNotEmpty()) text("Problems.txt", problems.joinToString("\n"))
    step("Packing everything into one file…", .8f); val zip = "${s.outFolder}/${newId()}.zip"; s.packer.zip(out, zip) { step("Packing everything into one file…", .8f + .2f * it) }; s.packer.folder("export"); return OutFile("Notetaking App export.zip", zip)
}
