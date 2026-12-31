package app.notetaking.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import app.notetaking.application.HistoryPoint
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.edit.Restoring
import app.notetaking.domain.merge.MemoryTables
import app.notetaking.domain.merge.Reducer
import app.notetaking.domain.model.*
import app.notetaking.ui.canvas.Loaded
import app.notetaking.ui.canvas.ObjectPainter
import app.notetaking.ui.canvas.forScreen
import app.notetaking.ui.canvas.picture
import app.notetaking.ui.design.*
import kotlinx.coroutines.withContext

private fun name(r: HistoryPoint.Reason) = when (r) { HistoryPoint.Reason.SavedByUser -> "Saved by you"; HistoryPoint.Reason.BeforeSync -> "Before syncing"; HistoryPoint.Reason.SessionStart -> "Before writing"; HistoryPoint.Reason.BeforeRestore -> "Before going back" }

/** The note as it was: simply what the operations that were known then add up to. */
private suspend fun AppModel.stateAt(p: HistoryPoint): List<Restoring.PageThen> {
    val ops = store.noteOpsAt(p.note, p.seen)
    return withContext(s.workers) { val t = MemoryTables(); Reducer(t, "history", s.nowMs).apply(ops); t.pagesOf(p.note).filter { it.exists }.sortedWith(PageState.PAGE_ORDER).map { Restoring.PageThen(it, t.objectsOn(it.id)) } }
}

fun historyDialog(m: AppModel, tab: NoteTab): Unit = m.show { close ->
    val found by produceState<List<HistoryPoint>?>(null) { value = m.read { m.store.history(tab.note.id) }.take(100) }
    val points = found.orEmpty()
    AppDialog("Version history", close, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
        Column {
            Line(); Row(Modifier.height(46.dp), verticalAlignment = Alignment.CenterVertically) { Label("Now") }
            for (p in points) key(p.id) {
                Line()
                Row(Modifier.heightIn(min = 56.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Label(name(p.reason)); Quiet(dayAndClock(p.atMs, m.s.nowMs())) }
                    AppButton("Preview", { previewDialog(m, tab, p) }); AppButton("Restore", { close(); goBackTo(m, tab, p) })
                }
            }
            if (found == null) Later { Doing("Looking for earlier versions…", null, Modifier.padding(vertical = 12.dp)) } else if (points.isEmpty()) { Line(); Label("Press Save in a note to mark a point here.", Modifier.padding(vertical = 12.dp), color = Colors.Quiet) }
        }
    }
}

/** A page exactly as it is in [objects], never from a stored preview. */
internal suspend fun AppModel.drawn(page: PageState, objects: List<ObjectState>, width: Int = 420): ImageBitmap {
    val r = Edits.pictured(page, objects); val loaded = Loaded.of(pictures, page, objects, r, width.toDouble() / r.width)
    return withContext(s.workers) { ObjectPainter({ loaded }, { texts }).picture(page, objects.sortedWith(ObjectState.DRAW_ORDER), r, width).forScreen() }
}

private fun previewDialog(m: AppModel, tab: NoteTab, p: HistoryPoint): Unit = m.show { close ->
    val pages by produceState<List<ImageBitmap>?>(null) { value = m.stateAt(p).filter { it.page.isShown }.take(30).map { m.drawn(it.page, it.objects) } }
    AppDialog("${name(p.reason)}, ${dayAndClock(p.atMs, m.s.nowMs())}", close, 760.dp, buttons = { AppButton("Back", { historyDialog(m, tab) }); AppButton("Restore this version", { close(); goBackTo(m, tab, p) }, kind = ButtonKind.Primary) }) {
        val list = pages
        if (list == null) Later { Doing("Drawing the pages as they were…", null) } else if (list.isEmpty()) Label("The note had no pages then.", color = Colors.Quiet)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { for (i in list) Image(i, "Page", Modifier.width(210.dp).background(Colors.Page)) }
    }
}

/** Nothing is deleted by this, and one undo takes it back (SAVE-4). */
fun goBackTo(m: AppModel, tab: NoteTab, p: HistoryPoint) = m.run("The earlier version could not be restored.", "restoring a version") { m.toasts.during("Bringing that version back…", 400) {
    if (!tab.note.flush()) return@during
    m.store.addHistory(tab.note.id, HistoryPoint.Reason.BeforeRestore)
    val then = m.stateAt(p); val now = m.store.pages(tab.note.id).map { Restoring.PageThen(it, tab.note.loadPage(it.id).all.toList()) }
    val drafts = Restoring.drafts(now, then, m.s.nowMs(), tab.note.seen)
    if (drafts.isEmpty()) { m.toasts.show("The note is already like that."); return@during }
    tab.note.edit(drafts)
    m.toasts.show("The note is back to that version", "Undo") { undo(m, tab) }
} }

fun goBackBeforeSync(m: AppModel, note: Id) = m.run("The note could not be set back.", "going back to before a sync") { val tab = m.tabs[note] ?: return@run; m.store.history(note).firstOrNull { it.reason == HistoryPoint.Reason.BeforeSync }?.let { goBackTo(m, tab, it) } }
