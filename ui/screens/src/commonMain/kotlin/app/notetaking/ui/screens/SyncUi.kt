package app.notetaking.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.domain.model.Id
import app.notetaking.ui.design.*

/** A sync that the user started. [what]: "all", "folder", "lecture" or "note". */
fun syncNow(m: AppModel, scope: Id?, what: String): kotlinx.coroutines.Job = m.run("The sync stopped unexpectedly.", "syncing $what") {
    if (!m.saveEverything()) return@run
    if (m.s.sync.state.value == SyncState.NotConnected) { m.toasts.show("OneDrive isn’t connected. Your notes are saved on this device.", "Connect") { m.go(Place.Settings) }; return@run }
    val r = m.s.sync.sync(scope)
    when (val state = r.state) {
        SyncState.Offline -> m.toasts.show("No internet. Everything is saved here and uploads later.")
        is SyncState.Failed -> m.toasts.show(if (state.needsSignIn) "Please sign in to OneDrive again. Your notes are safe on this device." else "Couldn't reach OneDrive. Your notes are safe on this device.", "Try again") { syncNow(m, scope, what) }
        else -> if (what == "note" && scope != null && r.changes > 0) syncResultDialog(m, scope, r) else m.toasts.show(syncText(m, what, r))
    }
}

private fun syncText(m: AppModel, what: String, r: SyncResult): String {
    val added = listOfNotNull(if (r.notes > 0) plural(r.notes, "note") else null, if (r.pages > 0) plural(r.pages, "page") else null, if (r.changes > 0) plural(r.changes, "change") else null).joinToString(" and ")
    val start = if (what == "all") "All ${m.library.all.values.count { it.type == app.notetaking.domain.model.NodeType.Note }} notes are up to date." else "This $what is up to date."
    return if (added.isEmpty()) start else "$start Added $added from your other device."
}

/** What a manual "Sync note" has brought (MERGE-9). */
private fun syncResultDialog(m: AppModel, note: Id, r: SyncResult): Unit = m.show { close ->
    AppDialog("This note is up to date", close, buttons = {
        AppButton("Go back to before", { close(); goBackBeforeSync(m, note) })
        if (r.conflicts.isNotEmpty()) AppButton("Choose version", { close(); chooseVersionDialog(m, note, r.conflicts) })
        AppButton("Done", close, kind = ButtonKind.Primary)
    }) {
        val what = listOfNotNull(if (r.pages > 0) plural(r.pages, "page") else null, plural(r.changes, "change")).joinToString(" and ")
        Label("Added $what from your ${r.fromDevice.ifEmpty { "other device" }}. Everything you wrote on this device is still here.", lineHeight = 24.sp)
        if (r.conflicts.isNotEmpty()) CardBox(Modifier.fillMaxWidth(), Colors.Screen) { Column(Modifier.padding(16.dp, 14.dp)) { Label("${plural(r.conflicts.size, "text box")} ${if (r.conflicts.size == 1) "was" else "were"} changed on both devices", weight = FontWeight.Bold); Quiet("Both versions are on the page, so you can choose.", maxLines = 3) } }
    }
}

/** Pressing the status line shows where the work is in detail (SAVE-3). */
fun statusDialog(m: AppModel): Unit = m.show { close ->
    val sync by m.s.sync.state.collectAsState()
    AppDialog("Where your notes are", close, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
        val unsaved = m.tabs.values.filter { it.note.hasUnsaved }.mapNotNull { m.library.all[it.note.id]?.name }
        InfoRow("This device", if (unsaved.isEmpty()) "Everything is saved" else "Still saving: ${unsaved.joinToString()}")
        InfoRow("OneDrive", when (val x = sync) {
            SyncState.NotConnected -> "Not connected. Your notes are only on this device."
            is SyncState.Waiting -> "${plural(x.changes, "change")} waiting to upload"
            is SyncState.Uploaded -> "Last upload ${dayAndClock(x.atMs, m.s.nowMs())}"; is SyncState.UpToDate -> "Up to date since ${dayAndClock(x.atMs, m.s.nowMs())}"
            else -> StatusLine.of(SaveState.Saved, x, ::clock).text
        })
    }
}

@androidx.compose.runtime.Composable
fun InfoRow(title: String, text: String) = Column { Line(); Column(Modifier.padding(vertical = 10.dp)) { Label(title, weight = FontWeight.Bold); Quiet(text, maxLines = 6) } }
