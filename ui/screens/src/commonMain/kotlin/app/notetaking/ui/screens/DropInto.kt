package app.notetaking.ui.screens

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.notetaking.application.PickedFile
import app.notetaking.domain.model.*
import app.notetaking.ui.design.Colors
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first

// ---- files that are dragged from the computer onto the box of a lecture where they belong (DROP-1)

enum class FileKind { Recording, Pdf, Questions, Unknown }
fun fileKind(name: String) = when (name.substringAfterLast('.', "").lowercase()) { "pdf" -> FileKind.Pdf; "zip", "json" -> FileKind.Questions; "m4a", "mp3", "aac", "wav", "aif", "aiff", "ogg", "opus", "flac", "3gp", "amr", "mp4" -> FileKind.Recording; else -> FileKind.Unknown }

enum class DropPlace(val title: String, val kind: FileKind, val takes: String) {
    Slides("Slides", FileKind.Pdf, "PDFs"), Recordings("Recordings", FileKind.Recording, "recordings"), AiNotes("AI notes", FileKind.Pdf, "PDFs"),
    Quiz("Quiz", FileKind.Questions, "zips with questions"), Cards("Flashcards", FileKind.Questions, "zips with flashcards"),
}

/** What is being dragged over the window right now. */
class Dragged { var kinds by mutableStateOf(emptySet<FileKind>()); var over by mutableStateOf<DropPlace?>(null); fun end() { kinds = emptySet(); over = null } }

/** [wants] gets the names when files come into the window. [over]: they are above this, or no longer. */
expect fun Modifier.fileTarget(wants: (List<String>) -> Boolean, over: (Boolean) -> Unit, end: () -> Unit, drop: (List<PickedFile>) -> Unit): Modifier

/** A box that lights up while files that belong in it are dragged, and more so when they are above it. */
fun Modifier.dropPlace(m: AppModel, n: NodeState, place: DropPlace): Modifier = composed {
    val fits = place.kind in m.dragged.kinds; val over = fits && m.dragged.over == place; val view = remember { BringIntoViewRequester() }
    // The boxes at the bottom may be out of sight, and nobody can scroll while dragging.
    LaunchedEffect(fits) { if (fits) view.bringIntoView() }
    fileTarget({ names -> (m.dialog == null && m.session == null && names.any { fileKind(it) == place.kind }).also { if (it) m.dragged.kinds = names.mapTo(HashSet(), ::fileKind) } },
        { on -> if (on) m.dragged.over = place else if (m.dragged.over == place) m.dragged.over = null }, m.dragged::end) { files -> m.dragged.end(); dropInto(m, n, place, files) }
        .bringIntoViewRequester(view).semantics { if (fits) stateDescription = if (over) "Let go to add to ${place.title}" else "${place.title} takes these files" }
        .drawWithContent {
            drawContent()
            if (fits) { val w = (if (over) 3.dp else 2.dp).toPx(); val round = CornerRadius(13.dp.toPx()); drawRoundRect(Colors.Highlight, alpha = if (over) .26f else .09f, cornerRadius = round); drawRoundRect(Colors.Highlight, cornerRadius = round, style = Stroke(w, pathEffect = if (over) null else PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))) }
        }
}

/** Where they were let go is where they go. What does not belong there is left out, and that is said. */
fun dropInto(m: AppModel, n: NodeState, place: DropPlace, files: List<PickedFile>): Job = m.run("The files could not be added.", "adding dropped files") {
    val (good, other) = files.partition { fileKind(it.name) == place.kind }
    val left = if (other.isEmpty()) "" else " ${plural(other.size, "file")} left out: ${place.title} takes ${place.takes}."
    if (good.isEmpty()) return@run m.toasts.show("Nothing was added. ${place.title} takes ${place.takes}.")
    when (place) {
        DropPlace.Slides -> m.importing(good) { f, at -> m.importInto(n.id, f, at) }
        DropPlace.AiNotes -> m.addAiNotes(n.id, good)
        DropPlace.Recordings -> m.addRecordings(n.id, good)
        DropPlace.Quiz, DropPlace.Cards -> {
            if (left.isNotEmpty()) m.toasts.show(left.trim())
            // One after the other, each with the normal check.
            for (f in good) { snapshotFlow { m.dialog }.first { it == null }; readQuestions(m, n, f, if (place == DropPlace.Quiz) Deck.Quiz else Deck.Cards).join() }
            return@run
        }
    }
    m.toasts.show("${plural(good.size, "file")} added to ${place.title}.$left")
}

/** Let go next to the boxes. Questions say themselves where they belong, everything else has to be put into its box. */
fun dropBeside(m: AppModel, n: NodeState, files: List<PickedFile>) {
    m.dragged.end(); if (m.dialog != null || m.session != null) return
    val questions = files.filter { fileKind(it.name) == FileKind.Questions }
    if (questions.isEmpty()) m.toasts.show(if (files.all { fileKind(it.name) == FileKind.Unknown }) "Only PDFs, recordings and zips with questions can be dropped here" else "Nothing was added. Let go of PDFs on “Slides” or “AI notes”, and of recordings on “Recordings”.")
    else m.run("The files could not be added.", "adding dropped files") { for (f in questions) { snapshotFlow { m.dialog }.first { it == null }; readQuestions(m, n, f, null).join() } }
}
