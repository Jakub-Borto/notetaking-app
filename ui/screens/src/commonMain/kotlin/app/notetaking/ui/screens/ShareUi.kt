package app.notetaking.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*
import kotlinx.coroutines.delay

// ---- files that another app shares with this one (SHARE-2)

private enum class Kind { Recording, Pdf, Questions, Unknown }
private fun kind(f: PickedFile) = when (f.name.substringAfterLast('.', "").lowercase()) { "pdf" -> Kind.Pdf; "zip", "json" -> Kind.Questions; "m4a", "mp3", "aac", "wav", "ogg", "opus", "flac", "3gp", "amr", "mp4" -> Kind.Recording; else -> Kind.Unknown }

/** Lectures that something happened in lately come first. */
private fun Library.lately() = all.values.filter { it.type == NodeType.Lecture && this[it.id] != null }.sortedByDescending { l -> maxOf(l.changed, inside(l).maxOfOrNull { it.changed } ?: 0) }

/** Asks only for the lecture, and then does what the button in the lecture would do. */
fun AppModel.shared(files: List<PickedFile>) = run("The shared files could not be opened.", "taking in shared files") {
    while (!ready) delay(50)
    val good = files.filter { kind(it) != Kind.Unknown }
    if (good.isEmpty()) return@run toasts.show(if (files.isEmpty()) "Nothing was shared" else "Only recordings, PDFs and question files can be added to a lecture")
    session?.close(); whichLecture(this@shared, good)
}

private fun whichLecture(m: AppModel, files: List<PickedFile>): Unit = m.show { close ->
    val library by m.store.library.collectAsState(); val here = library.lately()
    AppDialog("Which lecture?", close, 640.dp, buttons = { AppButton("Cancel", close); AppButton("New lecture", { newFor(m, files) }, icon = Icons.Plus) }) {
        Quiet(if (files.size == 1) files[0].name else "${files.size} files: ${files.joinToString { it.name }}", maxLines = 3)
        if (here.isEmpty()) Label("There are no lectures yet. Press “New lecture”.", lineHeight = 24.sp)
        Column { for (l in here.take(60)) key(l.id) { Line(); Pressable({ close(); m.take(files, l.id) }, Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("share-${l.name}"), round = 6.dp, align = Alignment.CenterStart) { Row(Modifier.padding(4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.GraduationCap, 22.dp, Colors.Quiet); Column { Label(l.name, maxLines = 1); library.path(l).dropLast(1).lastOrNull()?.let { Quiet(it.name) } }
        } } } }
    }
}

/** With a name and a folder, so that it is where it belongs from the start. */
private fun newFor(m: AppModel, files: List<PickedFile>): Unit = m.show { close ->
    val library by m.store.library.collectAsState(); var name by remember { mutableStateOf("") }; var folder by remember { mutableStateOf(library.lately().firstOrNull()?.let(library::parentOf)?.id) }
    fun make() { close(); m.run("The lecture could not be created.", "creating a lecture") { val id = m.s.organizer.lecture(name, folder); m.take(files, id) } }
    AppDialog("New lecture", { whichLecture(m, files) }, 640.dp, buttons = { AppButton("Back", { whichLecture(m, files) }); AppButton("Create lecture", ::make, kind = ButtonKind.Primary, enabled = name.isNotBlank()) }) {
        FirstInput(name, { name = it }, "Name", "e.g. Lecture 4: Bases"); Label("Folder")
        @Composable fun choice(id: Id?, text: String, depth: Int) { val on = folder == id; Pressable({ folder = id }, Modifier.fillMaxWidth().height(MinTouch).semantics { selected = on }, text, round = 8.dp, background = if (on) Colors.Active else Colors.Card, align = Alignment.CenterStart) { Row(Modifier.padding(start = (8 + depth * 18).dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(if (id == null) Icons.House else Icons.Folder, 20.dp, library.all[id]?.let { FolderColor.of(it.color).color } ?: Colors.Quiet); Label(text, color = if (on) Colors.OnActive else Colors.Text, maxLines = 1) } } }
        @Composable fun inside(parent: Id?, depth: Int) { for (f in library.children(parent, NodeType.Folder)) key(f.id) { choice(f.id, f.name, depth); inside(f.id, depth + 1) } }
        Column { choice(null, "No folder", 0); inside(null, 0) }
    }
}

private fun AppModel.take(files: List<PickedFile>, lecture: Id) {
    val pdfs = files.filter { kind(it) == Kind.Pdf }
    if (pdfs.isEmpty()) { addTo(lecture, files, null); return }
    show { close -> AppDialog(if (pdfs.size == 1) "What is this PDF?" else "What are these ${pdfs.size} PDFs?", close, buttons = { AppButton("Cancel", close); AppButton("Slides", { close(); addTo(lecture, files, NodeType.Pdf) }); AppButton("AI notes", { close(); addTo(lecture, files, NodeType.AiNote) }) }) { for (f in pdfs.take(8)) Label(f.name, maxLines = 1) } }
}

private fun AppModel.addTo(lecture: Id, files: List<PickedFile>, pdfs: NodeType?) = run("The files could not be added.", "adding shared files") {
    go(Place.Inside(lecture)); val by = files.groupBy(::kind)
    by[Kind.Recording]?.let { addRecordings(lecture, it) }
    by[Kind.Pdf]?.let { l -> if (pdfs == NodeType.AiNote) addAiNotes(lecture, l) else importing(l) { f, at -> importInto(lecture, f, at) } }
    val n = files.size - by[Kind.Questions].orEmpty().size; if (n > 0) toasts.show("${plural(n, "file")} added to ${library.all[lecture]?.shortName}")
    // One question file after the other, each with the normal check.
    for (f in by[Kind.Questions].orEmpty()) { while (dialog != null) delay(150); library[lecture]?.let { readQuestions(this@addTo, it, f, null).join() } }
}
