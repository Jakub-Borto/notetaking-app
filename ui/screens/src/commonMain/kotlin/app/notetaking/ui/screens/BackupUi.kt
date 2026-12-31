package app.notetaking.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.ui.design.*

/** The backups in OneDrive, with date, device and size (BACK-7). */
fun backupsDialog(m: AppModel): Unit = m.show { close ->
    val keeper = m.s.backups; var problem by remember { mutableStateOf<String?>(null) }
    val list by produceState<List<CloudBackup>?>(null) { value = try { keeper?.list().orEmpty() } catch (e: ExpectedProblem) { problem = e.userMessage; emptyList() } }
    AppDialog("Restore a backup", close, 640.dp, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
        Quiet("OneDrive keeps a backup of the last two days and of about a week ago. It has all notes, questions, answers and progress.", maxLines = 4)
        val all = list
        if (all == null) Later { Doing("Looking for backups…", null) } else if (problem != null) Label(problem!!, lineHeight = 24.sp) else if (all.isEmpty()) Label("There is no backup yet. The first one is made by itself, as soon as everything is synced and there is Wi-Fi.", lineHeight = 24.sp)
        else Column { for (b in all) key(b.id) { Line(); Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("backup"), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Label(exactly(b.atMs), weight = FontWeight.Bold); Quiet("${if (b.beforeRestore) "Before a restore, " else ""}${b.device.lowercase()}, ${size(b.bytes)}") }
            AppButton("Restore", { restoreBackupDialog(m, b) })
        } } }
    }
}

private fun restoreBackupDialog(m: AppModel, b: CloudBackup): Unit = m.show { close ->
    AppDialog("Go back to ${exactly(b.atMs)}?", { backupsDialog(m) }, 640.dp, buttons = { AppButton("Cancel", { backupsDialog(m) }); AppButton("Restore", { close(); restoreBackup(m, b.id) }, kind = ButtonKind.Primary) }) {
        for (t in listOf("All notes, folders and questions go back to how they were then, on all your devices.", "What is new since then goes to the bin, and you can bring it back from there.", "Answers and study time stay."))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Label("•", color = Colors.Quiet); Label(t, lineHeight = 24.sp) }
        Quiet("How it is now is saved first and stays in the list for 30 days, so you can take this back. It loads and sends about ${size(b.bytes)} each.", maxLines = 4)
    }
}

fun restoreBackup(m: AppModel, id: String) { m.run("The backup could not be restored.", "restoring a backup") {
    val keeper = m.s.backups ?: return@run; if (!m.saveEverything()) return@run
    val before = m.toasts.during("Restoring the backup…") { w -> keeper.restore(id) { text, part -> w.set(text, part) } }
    m.toasts.show("The backup is restored", "Undo") { restoreBackup(m, before) }
} }
