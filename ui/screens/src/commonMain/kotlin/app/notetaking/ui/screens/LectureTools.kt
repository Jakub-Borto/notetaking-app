package app.notetaking.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

// ---- recordings (REC-3)

/** What the app recorded before version 0.13 and could not finish appears in its lecture (REC-2). */
suspend fun rescueRecordings(m: AppModel) { val r = m.s.audio?.left ?: return; val left = r.unfinished(); for (x in left) saveRecording(x, r, m.s.files, m.s.organizer); if (left.isNotEmpty()) m.toasts.show("A recording that was interrupted was saved in its lecture.") }

fun importRecording(m: AppModel, n: NodeState) = m.run("The recording could not be imported.", "importing a recording") {
    val audio = m.s.audio ?: return@run; val picked = m.choose(Pick.Audio, true); if (picked.isEmpty()) return@run
    m.importing(picked) { f, at ->
        val ext = f.name.substringAfterLast('.', "").lowercase().ifEmpty { "m4a" }; val ms = audio.duration(f.path, ext)
        m.s.organizer.file(NodeType.Recording, f.name.substringBeforeLast('.').ifBlank { "Recording" }, n.id, m.s.files.add(f.path, ext, at).copy(durationMs = ms))
    }
    m.toasts.show(if (picked.size == 1) "Recording imported" else "${picked.size} recordings imported")
}

// ---- AI notes (AI-6)

/** What the AI made is a PDF. It is stored as it is and opens in a tab. */
fun importAiNotes(m: AppModel, n: NodeState) = m.run("The PDF could not be imported.", "importing AI notes") {
    val picked = m.choose(Pick.Pdf, true); if (picked.isEmpty()) return@run
    m.importing(picked) { f, at -> val pages = m.s.pdf.pages(f.path).size; m.s.organizer.file(NodeType.AiNote, pdfName(f.name), n.id, m.s.files.add(f.path, "pdf", at).copy(pages = pages)) }
    m.toasts.show(if (picked.size == 1) "AI notes added" else "${picked.size} PDFs added")
}

/** AI notes from before they were PDFs. They stay readable and can be changed. */
fun aiNoteDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    val library by m.store.library.collectAsState(); val now = library.all[n.id] ?: n; val versions = now.text.sorted.map { it.value.text }
    var edit by remember { mutableStateOf<String?>(null) }; var title by remember { mutableStateOf(now.name) }
    // The versions that the edited text was made from, and how it looked then. One that arrives meanwhile is not replaced (MERGE-5).
    var from by remember { mutableStateOf(emptyList<OpId>()) }; var start by remember { mutableStateOf("") }
    // Written on both devices at the same time: both texts stay until the user has made one out of them.
    val whole = if (versions.size > 1) versions.mapIndexed { i, t -> "## Version ${i + 1}\n\n$t" }.joinToString("\n\n---\n\n") else versions.firstOrNull().orEmpty()
    val e = edit
    fun leave() { if (e == null || e == start && title == now.name) close() else m.show { back -> AppDialog("Save your changes?", back, buttons = { AppButton("Discard", back); AppButton("Save", { back(); saveAi(m, n.id, title, e, from) }, kind = ButtonKind.Primary) }) { Label("You changed this AI note.") } } }
    AppDialog(if (e == null) now.name else "Edit AI note", ::leave, 900.dp, buttons = {
        if (e == null) { AppButton("Copy text", { m.s.platform.copyText(whole); m.toasts.show("Text copied") }, icon = Icons.Copy); AppButton("Edit", { edit = whole; start = whole; from = now.text.versions.keys.toList(); title = now.name }, icon = Icons.Pencil); AppButton("Close", close, kind = ButtonKind.Primary) }
        else { AppButton("Cancel", { edit = null }); AppButton("Save", { saveAi(m, n.id, title, e, from); edit = null }, kind = ButtonKind.Primary) }
    }) {
        if (e == null) { if (versions.size > 1) Quiet("This note was changed on both devices. Both versions are here. Edit it to make one out of them.", maxLines = 3); SelectionContainer { MarkdownView(whole, Modifier.fillMaxWidth().testTag("ai-note")) } }
        else { TextInput(title, { title = it }, Modifier.fillMaxWidth(), label = "Title"); FirstInput(e, { edit = it }, "Text", singleLine = false, minHeight = 300.dp) }
    }
}

private fun saveAi(m: AppModel, id: Id, title: String, text: String, from: List<OpId>) = m.run("The AI note could not be saved.", "saving an AI note") { m.s.organizer.rename(id, title); m.s.organizer.aiText(id, text, from) }

// ---- files for AI (AI-1 to AI-5)

fun aiFilesDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    val library by m.store.library.collectAsState(); val from = library.all[n.id]?.let(library::promptFor)
    val all = listOf(NodeType.Note to "My notes", NodeType.Pdf to "Slides", NodeType.Recording to "Recordings", NodeType.AiNote to "AI notes").map { (t, name) -> Triple(t, name, library.children(n.id, t)) }
    var off by remember { mutableStateOf(emptySet<NodeType>()) }; var job by remember { mutableStateOf<Job?>(null) }; var step by remember { mutableStateOf("" to 0f) }
    val chosen = all.filter { it.first !in off }.flatMap { it.third }
    fun stop() { job?.cancel(); close() }
    fun start() { job = m.run("The files could not be prepared.", "preparing files for AI") {
        try {
            from?.prompt?.let(m.s.platform::copyText)
            val made = m.prepareForAi(n, chosen) { text, part -> step = text to part }; close()
            aiReadyDialog(m, from?.prompt, made); if (made.files.isNotEmpty()) m.s.platform.handOver(made.folder, made.files)
        } finally { job = null; step = "" to 0f }
    } }
    AppDialog("Get files for AI", ::stop, buttons = { AppButton("Cancel", ::stop); AppButton(if (from != null) "Copy prompt and get files" else "Get files", ::start, icon = Icons.Sparkles, kind = ButtonKind.Primary, enabled = job == null && (chosen.isNotEmpty() || from != null)) }) {
        CardBox(Modifier.fillMaxWidth(), Colors.Screen) { Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.MessageSquareText, 22.dp, Colors.Highlight)
            Column(Modifier.weight(1f)) { Label(if (from != null) "Prompt from: ${from.name}" else "No prompt found", weight = FontWeight.Bold, maxLines = 1); Quiet(from?.prompt ?: "You can still get the files.") }
            AppButton(if (from != null) "Edit" else "Write one", { if (from != null) promptDialog(m, from) { aiFilesDialog(m, n) } else whereForPrompt(m, n) })
        } }
        Column { for ((t, name, list) in all) CheckRow(name, t !in off && list.isNotEmpty(), { on -> off = if (on) off - t else off + t }, if (list.isEmpty()) "none" else if (t == NodeType.Note || t == NodeType.Pdf || list.all { it.file?.extension == "pdf" }) "${list.size} PDF" else plural(list.size, "file"), enabled = list.isNotEmpty()) }
        if (job != null) Doing(step.first.ifEmpty { "Preparing…" }, step.second)
    }
}

/** A new prompt can be for this lecture only, or for everything in one of the folders above it (AI-5). */
private fun whereForPrompt(m: AppModel, n: NodeState): Unit = m.show { close ->
    AppDialog("Where should the prompt apply?", close, buttons = { AppButton("Cancel", { close(); aiFilesDialog(m, n) }) }) {
        Column { for (x in m.library.path(n).reversed()) { Line(); Pressable({ close(); promptDialog(m, x) { aiFilesDialog(m, n) } }, Modifier.fillMaxWidth().heightIn(min = 56.dp), round = 6.dp, align = Alignment.CenterStart) { Row(Modifier.padding(8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(if (x.type == NodeType.Folder) Icons.Folder else Icons.GraduationCap, 22.dp, Colors.Quiet); Column { Label(x.name, weight = FontWeight.Bold, maxLines = 1); Quiet(if (x.id == n.id) "Only this lecture" else "Everything in this folder that has no own prompt") } } } } }
    }
}

class ForAi(val folder: String, val files: List<OutFile>, val zip: OutFile?, /** Names of what is still on its way from OneDrive. */ val missing: List<String>)

suspend fun AppModel.prepareForAi(lecture: NodeState, chosen: List<NodeState>, step: (String, Float) -> Unit): ForAi {
    val folder = s.packer.folder(fileName(lecture.name)); val missing = ArrayList<String>(); val parts = ArrayList<AiPart>()
    // Making the PDFs of the notes is most of the work, the rest is copying.
    for ((i, x) in chosen.withIndex()) when (x.type) {
        NodeType.Note -> { fun say(page: String, part: Float) = step("Making a PDF of “${x.name}”…$page", (i + part) / chosen.size * .7f)
            say("", 0f); val f = "${s.outFolder}/${newId()}.pdf"; val pages = writePdf(x.id, f, true, true) { a, b -> say(" Page $a of $b", a.toFloat() / b) }; if (pages > 0) parts += AiPart(AiPart.Kind.Note, fileName(x.name), f, pages = pages) }
        NodeType.Pdf, NodeType.Recording -> { val f = x.file!!; val path = s.files.path(f.hash); if (path == null) missing += x.name else parts += AiPart(if (x.type == NodeType.Pdf) AiPart.Kind.Slides else AiPart.Kind.Recording, fileName(x.name.removeSuffix(".pdf")), path, f.extension, if (x.type == NodeType.Pdf) f.pages.takeIf { it > 0 } ?: s.pdf.pages(path).size else 0) }
        NodeType.AiNote -> if (x.file != null) { val f = x.file!!; val path = s.files.path(f.hash); if (path == null) missing += x.name else parts += AiPart(AiPart.Kind.AiPdf, fileName(x.name), path, pages = f.pages) } else parts += AiPart(AiPart.Kind.AiNote, fileName(x.name), text = x.text.sorted.joinToString("\n\n---\n\n") { it.value.text })
        else -> Unit
    }
    val whole = parts.associate { it.path to it.pages }; val files = ArrayList<OutFile>()
    val plan = AiPlan.plan(parts)
    for ((i, f) in plan.withIndex()) {
        step("Preparing “${f.name}”…", .7f + .15f * i / plan.size); val to = "$folder/${f.name}"; val only = f.pdf.singleOrNull()
        when { f.text != null -> s.packer.text(to, f.text!!); f.copyOf != null -> s.packer.copy(f.copyOf!!, to); only != null && only.second == 0 && only.third == whole[only.first]!! - 1 -> s.packer.copy(only.first, to); else -> s.pdf.join(f.pdf, to) }
        files += OutFile(f.name, to)
    }
    // Everything once more in one file, for services that take it (AI-2).
    val zip = if (files.isEmpty()) null else OutFile("${fileName(lecture.name)}.zip", "$folder/${fileName(lecture.name)}.zip").also { step("Packing everything into one file…", .85f); s.packer.zip(files, it.path) { p -> step("Packing everything into one file…", .85f + .15f * p) } }
    return ForAi(folder, files, zip, missing)
}

private fun aiReadyDialog(m: AppModel, prompt: String?, made: ForAi): Unit = m.show { close ->
    AppDialog(if (prompt != null && made.files.isNotEmpty()) "Prompt copied, files ready" else if (prompt != null) "Prompt copied" else "Files ready", close, buttons = {
        if (m.s.platform.isTablet && made.zip != null) AppButton("Share as one zip", { m.run("The files could not be shared.", "sharing a zip") { m.s.platform.handOver(made.folder, listOf(made.zip)) } })
        if (prompt != null) AppButton("Copy prompt again", { m.s.platform.copyText(prompt); m.toasts.show("Prompt copied") })
        AppButton("Done", close, kind = ButtonKind.Primary)
    }) {
        if (made.files.isNotEmpty()) Label(if (m.s.platform.isTablet) "The share menu opens with ${plural(made.files.size, "file")}." else "The folder with your files opens: ${plural(made.files.size, "file")}, and all of them again as one zip.", lineHeight = 24.sp)
        val steps = listOfNotNull(if (prompt != null) "Paste the prompt into Claude" else null, if (made.files.isNotEmpty()) "Add the files" else null, "Save Claude’s answer as a PDF, come back and press “PDF” under “AI notes”")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { steps.forEachIndexed { i, t -> Row { Label("${i + 1}.", Modifier.width(26.dp), color = Colors.Quiet); Label(t) } } }
        if (made.files.size > AiPlan.MAX_FILES) Quiet("Claude takes at most 20 files in one chat, and these are ${made.files.size}. Send the rest in a second chat.", maxLines = 3)
        if (made.missing.isNotEmpty()) Quiet("Not included, because they are still waiting for OneDrive: ${made.missing.joinToString()}", maxLines = 4)
    }
}
