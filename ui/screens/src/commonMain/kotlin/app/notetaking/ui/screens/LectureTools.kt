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

private fun timer(ms: Long): String { val s = ms / 1000; fun two(n: Long) = n.toString().padStart(2, '0')
    val hours = if (s >= 3600) "${s / 3600}:" else ""; return "$hours${two(s / 60 % 60)}:${two(s % 60)}" }

// ---- recording (REC-1)

fun recordDialog(m: AppModel, n: NodeState) {
    val r = m.s.audio?.recorder ?: return
    if (r.state.value != null) return recordingDialog(m)
    m.run("The recording could not be started.", "starting a recording") {
        val name = "Recording ${m.library.children(n.id, NodeType.Recording).size + 1}"
        if (r.start(n.id, name)) recordingDialog(m) else throw ExpectedProblem("The app may not use the microphone. Allow it in Android’s settings for this app.")
    }
}

fun recordingDialog(m: AppModel): Unit = m.show { close ->
    val state = m.s.audio?.recorder?.state?.collectAsState()?.value
    // Stopped from somewhere else.
    if (state == null) { LaunchedEffect(Unit) { close() }; return@show }
    AppDialog("Recording…", close, buttons = { AppButton("Keep writing", close); AppButton("Stop and save", { close(); stopRecording(m) }, icon = Icons.Square, kind = ButtonKind.Primary) }) {
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(Icons.Mic, 34.dp, Colors.Bad); Label(elapsed(m, state), size = 34.sp, weight = FontWeight.Bold) }
        Label(if (state.silenced) "Another app is using the microphone. Nothing is being recorded until it stops." else "Saved continuously. You can keep writing while it records.", Modifier.fillMaxWidth(), color = if (state.silenced) Colors.Text else Colors.Quiet, align = androidx.compose.ui.text.style.TextAlign.Center)
        Quiet("“${state.name}” in “${m.library.all[state.lecture]?.name.orEmpty()}”", Modifier.fillMaxWidth(), maxLines = 2)
    }
}

@Composable
private fun elapsed(m: AppModel, r: RecordingState): String { var now by remember { mutableLongStateOf(m.s.nowMs()) }; LaunchedEffect(r.startedMs) { while (true) { now = m.s.nowMs(); delay(500) } }; return timer((now - r.startedMs).coerceAtLeast(0)) }

/** On every screen while something is recorded, next to the status. */
@Composable
fun RecordingSign(m: AppModel) {
    val r = m.s.audio?.recorder?.state?.collectAsState()?.value ?: return
    Pressable({ recordingDialog(m) }, Modifier.heightIn(min = 40.dp).testTag("recording"), "Recording. Press to stop", hover = Colors.Hover) {
        Row(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { Icon(if (r.silenced) Icons.TriangleAlert else Icons.Mic, 19.dp, Colors.Bad); Label(elapsed(m, r), size = 14.sp, weight = FontWeight.Bold) }
    }
}

fun stopRecording(m: AppModel) = m.run("The recording could not be saved.", "saving a recording") {
    val r = m.s.audio!!.recorder!!; m.toasts.show("Saving the recording…"); saveRecording(r.stop(), r, m.s.files, m.s.organizer); m.toasts.show("Recording saved")
}

/** After a crash or an empty battery, what was recorded until then appears in its lecture (REC-2). */
suspend fun rescueRecordings(m: AppModel) { val r = m.s.audio?.recorder ?: return; val left = r.unfinished(); for (x in left) saveRecording(x, r, m.s.files, m.s.organizer); if (left.isNotEmpty()) m.toasts.show("A recording that was interrupted was saved in its lecture.") }

fun importRecording(m: AppModel, n: NodeState) = m.run("The recording could not be imported.", "importing a recording") {
    val audio = m.s.audio ?: return@run; val picked = m.s.platform.pick(Pick.Audio, true); if (picked.isEmpty()) return@run
    m.toasts.show("Importing…")
    for (f in picked) {
        val ext = f.name.substringAfterLast('.', "").lowercase().ifEmpty { "m4a" }; val ms = audio.duration(f.path, ext)
        m.s.organizer.file(NodeType.Recording, f.name.substringBeforeLast('.').ifBlank { "Recording" }, n.id, m.s.files.add(f.path, ext).copy(durationMs = ms))
    }
    m.toasts.show(if (picked.size == 1) "Recording imported" else "${picked.size} recordings imported")
}

fun playDialog(m: AppModel, n: NodeState) = m.run("The recording could not be opened.", "opening a recording") {
    val audio = m.s.audio ?: return@run; val f = n.file ?: return@run
    val path = m.s.files.path(f.hash) ?: throw ExpectedProblem("This recording is still waiting for OneDrive.")
    val p = audio.player(path, f.extension)
    m.show { close ->
        DisposableEffect(p) { onDispose { p.close() } }
        val s by p.state.collectAsState(); var drag by remember { mutableStateOf<Float?>(null) }; val length = s.durationMs.coerceAtLeast(1)
        AppDialog(n.name, close, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(Icons.Undo2, "Back 10 seconds", { p.seek((s.positionMs - 10_000).coerceAtLeast(0)) }, color = Colors.Text)
                IconButton(if (s.playing) Icons.Pause else Icons.Play, if (s.playing) "Pause" else "Play", { if (s.playing) p.pause() else p.play() }, Modifier.size(52.dp), 28.dp, Colors.Highlight)
                IconButton(Icons.Redo2, "Forward 10 seconds", { p.seek((s.positionMs + 10_000).coerceAtMost(length)) }, color = Colors.Text)
                Spacer(Modifier.weight(1f)); Label("${timer(drag?.let { (it * length).toLong() } ?: s.positionMs)} / ${timer(s.durationMs)}", color = Colors.Quiet)
            }
            Slider(drag ?: (s.positionMs.toFloat() / length).coerceIn(0f, 1f), { drag = it }, "Position", Modifier.fillMaxWidth())
            // The jump happens when the finger rests, not at every step of the way.
            LaunchedEffect(drag) { val d = drag ?: return@LaunchedEffect; delay(150); p.seek((d * length).toLong()); delay(250); drag = null }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Label("Speed"); Segments(listOf(.75f, 1f, 1.25f, 1.5f, 2f).map { it to "${if (it % 1 == 0f) it.toInt().toString() else it.toString()}×" }, s.speed, p::speed, Modifier.weight(1f)) }
        }
    }
}

// ---- AI notes (AI-6)

fun pasteAnswerDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    var title by remember { mutableStateOf("") }; var text by remember { mutableStateOf("") }
    val guess = titleOf(text)
    AppDialog("Paste Claude’s answer", close, 860.dp, buttons = {
        AppButton("Cancel", close)
        AppButton("Save as AI note", { close(); m.run("The AI note could not be saved.", "saving an AI note") { m.s.organizer.aiNote(title.ifBlank { guess }, n.id, text); m.toasts.show("AI note saved") } }, kind = ButtonKind.Primary, enabled = text.isNotBlank())
    }) {
        TextInput(title, { title = it }, Modifier.fillMaxWidth(), guess, "Title")
        FirstInput(text, { text = it }, "Answer", "Paste the answer here", singleLine = false, minHeight = 220.dp)
    }
}

/** The first heading or line is usually a good title. */
fun titleOf(text: String): String = text.lineSequence().map { it.trim().trimStart('#', '*', '-', '>', ' ').replace(Regex("[*`_$]"), "").replace(Regex("\\s+"), " ").trim().trimEnd(':') }.firstOrNull { it.length > 2 }?.let { if (it.length > 60) it.take(57).substringBeforeLast(' ') + "…" else it } ?: "New summary"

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
    var off by remember { mutableStateOf(emptySet<NodeType>()) }; var job by remember { mutableStateOf<Job?>(null) }; var step by remember { mutableStateOf("") }
    val chosen = all.filter { it.first !in off }.flatMap { it.third }
    fun stop() { job?.cancel(); close() }
    fun start() { job = m.run("The files could not be prepared.", "preparing files for AI") {
        try {
            from?.prompt?.let(m.s.platform::copyText)
            val made = m.prepareForAi(n, chosen) { step = it }; close()
            aiReadyDialog(m, from?.prompt, made); if (made.files.isNotEmpty()) m.s.platform.handOver(made.folder, made.files)
        } finally { job = null; step = "" }
    } }
    AppDialog("Get files for AI", ::stop, buttons = { AppButton("Cancel", ::stop); AppButton(if (from != null) "Copy prompt and get files" else "Get files", ::start, icon = Icons.Sparkles, kind = ButtonKind.Primary, enabled = job == null && (chosen.isNotEmpty() || from != null)) }) {
        CardBox(Modifier.fillMaxWidth(), Colors.Screen) { Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.MessageSquareText, 22.dp, Colors.Highlight)
            Column(Modifier.weight(1f)) { Label(if (from != null) "Prompt from: ${from.name}" else "No prompt found", weight = FontWeight.Bold, maxLines = 1); Quiet(from?.prompt ?: "You can still get the files.") }
            AppButton(if (from != null) "Edit" else "Write one", { if (from != null) promptDialog(m, from) { aiFilesDialog(m, n) } else whereForPrompt(m, n) })
        } }
        Column { for ((t, name, list) in all) CheckRow(name, t !in off && list.isNotEmpty(), { on -> off = if (on) off - t else off + t }, if (list.isEmpty()) "none" else if (t == NodeType.Note || t == NodeType.Pdf) "${list.size} PDF" else plural(list.size, "file"), enabled = list.isNotEmpty()) }
        if (job != null) { Label(step.ifEmpty { "Preparing…" }, color = Colors.Quiet) }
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

suspend fun AppModel.prepareForAi(lecture: NodeState, chosen: List<NodeState>, step: (String) -> Unit): ForAi {
    val folder = s.packer.folder(fileName(lecture.name)); val missing = ArrayList<String>(); val parts = ArrayList<AiPart>()
    for (x in chosen) when (x.type) {
        NodeType.Note -> { step("Making a PDF of “${x.name}”…"); val f = "${s.outFolder}/${newId()}.pdf"; val pages = writePdf(x.id, f, true, true); if (pages > 0) parts += AiPart(AiPart.Kind.Note, fileName(x.name), f, pages = pages) }
        NodeType.Pdf, NodeType.Recording -> { val f = x.file!!; val path = s.files.path(f.hash); if (path == null) missing += x.name else parts += AiPart(if (x.type == NodeType.Pdf) AiPart.Kind.Slides else AiPart.Kind.Recording, fileName(x.name.removeSuffix(".pdf")), path, f.extension, if (x.type == NodeType.Pdf) f.pages.takeIf { it > 0 } ?: s.pdf.pages(path).size else 0) }
        NodeType.AiNote -> parts += AiPart(AiPart.Kind.AiNote, fileName(x.name), text = x.text.sorted.joinToString("\n\n---\n\n") { it.value.text })
        else -> Unit
    }
    val whole = parts.associate { it.path to it.pages }; val files = ArrayList<OutFile>()
    for (f in AiPlan.plan(parts)) {
        step("Preparing “${f.name}”…"); val to = "$folder/${f.name}"; val only = f.pdf.singleOrNull()
        when { f.text != null -> s.packer.text(to, f.text!!); f.copyOf != null -> s.packer.copy(f.copyOf!!, to); only != null && only.second == 0 && only.third == whole[only.first]!! - 1 -> s.packer.copy(only.first, to); else -> s.pdf.join(f.pdf, to) }
        files += OutFile(f.name, to)
    }
    // Everything once more in one file, for services that take it (AI-2).
    val zip = if (files.isEmpty()) null else OutFile("${fileName(lecture.name)}.zip", "$folder/${fileName(lecture.name)}.zip").also { step("Packing…"); s.packer.zip(files, it.path) }
    return ForAi(folder, files, zip, missing)
}

private fun aiReadyDialog(m: AppModel, prompt: String?, made: ForAi): Unit = m.show { close ->
    AppDialog(if (prompt != null && made.files.isNotEmpty()) "Prompt copied, files ready" else if (prompt != null) "Prompt copied" else "Files ready", close, buttons = {
        if (m.s.platform.isTablet && made.zip != null) AppButton("Share as one zip", { m.run("The files could not be shared.", "sharing a zip") { m.s.platform.handOver(made.folder, listOf(made.zip)) } })
        if (prompt != null) AppButton("Copy prompt again", { m.s.platform.copyText(prompt); m.toasts.show("Prompt copied") })
        AppButton("Done", close, kind = ButtonKind.Primary)
    }) {
        if (made.files.isNotEmpty()) Label(if (m.s.platform.isTablet) "The share menu opens with ${plural(made.files.size, "file")}." else "The folder with your files opens: ${plural(made.files.size, "file")}, and all of them again as one zip.", lineHeight = 24.sp)
        val steps = listOfNotNull(if (prompt != null) "Paste the prompt into Claude" else null, if (made.files.isNotEmpty()) "Add the files" else null, "Come back and press “Paste answer”")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { steps.forEachIndexed { i, t -> Row { Label("${i + 1}.", Modifier.width(26.dp), color = Colors.Quiet); Label(t) } } }
        if (made.files.size > AiPlan.MAX_FILES) Quiet("Claude takes at most 20 files in one chat, and these are ${made.files.size}. Send the rest in a second chat.", maxLines = 3)
        if (made.missing.isNotEmpty()) Quiet("Not included, because they are still waiting for OneDrive: ${made.missing.joinToString()}", maxLines = 4)
    }
}
