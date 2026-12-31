package app.notetaking.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.domain.model.Id
import app.notetaking.ui.design.*
import kotlinx.coroutines.launch

/**
 * A sync that the user started. [what]: "all", "folder", "lecture" or "note". From the first moment on, it says what is
 * happening, and at the end how it went (SYNC-9).
 */
fun syncNow(m: AppModel, scope: Id?, what: String): kotlinx.coroutines.Job = m.run("The sync stopped unexpectedly.", "syncing $what") {
    if (m.s.sync.state.value == SyncState.NotConnected) { if (m.saveEverything()) m.toasts.show("OneDrive isn’t connected. Your notes are saved on this device.", "Connect") { m.go(Place.Settings) }; return@run }
    // Pressed again while it runs: show again what it does.
    if (m.syncing) { m.syncWork?.let(m.toasts::again); return@run }
    m.syncing = true; val work = m.toasts.begin("Checking OneDrive…"); m.syncWork = work
    val watcher = launch {
        while (true) {
            val now = m.s.sync.state.value as? SyncState.Moving; val quiet = m.s.sync.silentMs() / 1000
            if (quiet >= 8) work.set("OneDrive hasn’t answered for $quiet seconds. Still trying…", now?.fraction) else work.set(now?.text("Sending your changes…") ?: "Checking OneDrive…", now?.fraction)
            kotlinx.coroutines.delay(200)
        }
    }
    val r = try { if (!m.saveEverything()) return@run; m.s.sync.sync(scope) } finally { watcher.cancel(); m.syncing = false; m.syncWork = null; m.toasts.end(work) }
    val problem = m.s.sync.problem.value; fun details() = "Details" to { statusDialog(m) }
    when (val state = r.state) {
        SyncState.Offline -> details().let { (t, open) -> m.toasts.show("${problem?.text ?: "No internet connection."} Everything is saved here and is sent as soon as it works again.", t, open) }
        is SyncState.Failed -> if (state.needsSignIn) m.toasts.show("Microsoft wants you to sign in again. Your notes are safe on this device.", "Sign in") { m.s.sync.account?.let { connectOneDrive(m, it) } }
            else details().let { (t, open) -> m.toasts.show("${state.reason.ifEmpty { "Couldn't reach OneDrive." }} Your notes are safe on this device.", t, open) }
        else -> if (what == "note" && scope != null && r.changes > 0) syncResultDialog(m, scope, r) else m.toasts.show(syncText(m, what, r))
    }
}

private fun syncText(m: AppModel, what: String, r: SyncResult): String {
    val added = listOfNotNull(if (r.notes > 0) plural(r.notes, "note") else null, if (r.pages > 0) plural(r.pages, "page") else null, if (r.changes > 0) plural(r.changes, "change") else null).joinToString(" and ")
    val notes = m.library.all.values.count { it.type == app.notetaking.domain.model.NodeType.Note }
    val start = if (what == "all") (if (notes > 1) "Synced. All $notes notes are up to date." else "Synced. Everything is up to date.") else "Synced. This $what is up to date."
    return listOfNotNull(start, if (r.sent > 0) "Sent ${plural(r.sent, "change")}." else null, if (added.isNotEmpty()) "Added $added from your other device." else null).joinToString(" ")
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
    val problem by m.s.sync.problem.collectAsState(); val last by m.s.sync.lastSyncMs.collectAsState()
    AppDialog("Where your notes are", close, buttons = {
        problem?.let { p -> AppButton("Copy problem", { m.s.platform.copyText("Sync problem at ${dayAndClock(p.atMs, m.s.nowMs())}, version ${m.s.updates.version}: ${p.exact}"); m.toasts.show("Problem copied. Paste it to Claude Code.") }, icon = Icons.Copy) }
        if (m.s.sync.state.value != SyncState.NotConnected) AppButton("Sync now", { close(); syncNow(m, null, "all") }, icon = Icons.RefreshCw)
        AppButton("Close", close, kind = ButtonKind.Primary)
    }) {
        val unsaved = m.tabs.values.filter { it.note.hasUnsaved }.mapNotNull { m.library.all[it.note.id]?.name }
        InfoRow("This device", if (unsaved.isEmpty()) "Everything is saved" else "Still saving: ${unsaved.joinToString()}")
        val quick by m.s.quick.state.collectAsState(); if (quick != QuickState.Off && quick != QuickState.NotPaired) InfoRow("Quick sync", quickText(quick))
        val devices by m.s.sync.devices.collectAsState(); val waiting by androidx.compose.runtime.produceState(emptyList<Id>(), sync) { m.launchReporting("The waiting notes could not be listed.", "listing waiting notes") { value = m.s.sync.waitingNotes() } }
        InfoRow("OneDrive", when (val x = sync) {
            SyncState.NotConnected -> "Not connected. Your notes are only on this device."
            is SyncState.Waiting -> "${plural(x.changes, "change")} waiting to upload"
            is SyncState.Uploaded -> "Last upload ${dayAndClock(x.atMs, m.s.nowMs())}"; is SyncState.UpToDate -> "Up to date since ${dayAndClock(x.atMs, m.s.nowMs())}"
            else -> StatusLine.of(SaveState.Saved, x, ::clock).text
        })
        (sync as? SyncState.Moving)?.fraction?.let { ProgressBar(it, Modifier.fillMaxWidth().padding(bottom = 10.dp)) }
        if (sync != SyncState.NotConnected) InfoRow("Last complete sync", if (last > 0) dayAndClock(last, m.s.nowMs()) else "None yet")
        problem?.let { p -> InfoRow("Problem at ${dayAndClock(p.atMs, m.s.nowMs())}", "${p.text} The app keeps trying by itself.\n${p.exact}") }
        if (waiting.isNotEmpty()) InfoRow("Waiting to upload", waiting.mapNotNull { m.library.all[it]?.name }.let { l -> l.take(5).joinToString() + if (l.size > 5) " and ${l.size - 5} more" else "" })
        for (d in devices) InfoRow(d.name, "Last sync ${dayAndClock(d.lastSyncMs, m.s.nowMs())}")
    }
}

@androidx.compose.runtime.Composable
fun InfoRow(title: String, text: String) = Column { Line(); Column(Modifier.padding(vertical = 10.dp)) { Label(title, weight = FontWeight.Bold); Quiet(text, maxLines = 6) } }

/** The sign-in happens in the browser. Until it is done, the app says so and can be used as before. */
fun connectOneDrive(m: AppModel, a: CloudAccount) {
    if (a.clientId.value.isEmpty()) { keysDialog(m, a) { connectOneDrive(m, a) }; return }
    lateinit var job: kotlinx.coroutines.Job
    m.show { close -> AppDialog("Connect OneDrive", { job.cancel(); close() }, buttons = { AppButton("Cancel", { job.cancel(); close() }) }) {
        Label("Sign in on the Microsoft page that opens in your browser. Then come back here.", lineHeight = 24.sp)
        Quiet("The app only asks for access to its own folder in your OneDrive.", maxLines = 3)
    } }
    val waiting = m.dialog
    fun done() { if (m.dialog === waiting) m.dialog = null }
    job = m.launchHere {
        try { a.signIn(); done(); m.toasts.show("OneDrive is connected. Your notes are syncing.") } catch (e: kotlinx.coroutines.CancellationException) { done() } catch (e: Exception) { done(); m.errors.report(e, "OneDrive could not be connected.", "signing in to OneDrive", "Your notes are safe on this device.") }
    }
}

fun oneDriveDialog(m: AppModel, a: CloudAccount): Unit = m.show { close ->
    val devices by m.s.sync.devices.collectAsState(); val state by m.s.sync.state.collectAsState(); val settings by m.s.prefs.settings.collectAsState()
    AppDialog("OneDrive", close, buttons = {
        AppButton("Sign out", { close(); signOutDialog(m, a) })
        if ((state as? SyncState.Failed)?.needsSignIn == true) AppButton("Sign in again", { close(); connectOneDrive(m, a) }, kind = ButtonKind.Primary) else AppButton("Done", close, kind = ButtonKind.Primary)
    }) {
        Label("Connected with your Microsoft account. Changes upload ${if (m.s.quick.state.value is QuickState.Connected) "every 5 minutes while quick sync is connected" else "30 seconds after you stop writing"}.", lineHeight = 24.sp)
        if (devices.isNotEmpty()) Column {
            Label("Other devices", weight = FontWeight.Bold)
            for (d in devices) { Line(); Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), Arrangement.spacedBy(12.dp), androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Label(d.name); Quiet("Last sync ${dayAndClock(d.lastSyncMs, m.s.nowMs())}") }
                AppButton("Remove", { m.run("The device could not be removed.", "removing a device") { try { m.toasts.during("Removing “${d.name}”…") { m.s.sync.removeDevice(d.id) } } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; throw app.notetaking.application.errors.ExpectedProblem("OneDrive can’t be reached right now. Try again later.", e) }; m.toasts.show("“${d.name}” was removed. It counts again as soon as it syncs.") } })
            } }
            Quiet("Remove a device you no longer use. Notes are not deleted anywhere.", maxLines = 3)
        }
    }
}

private fun signOutDialog(m: AppModel, a: CloudAccount): Unit = m.show { close ->
    AppDialog("Sign out of OneDrive?", close, buttons = { AppButton("Cancel", close); AppButton("Sign out", { close(); m.run("Signing out did not work.", "signing out of OneDrive") { m.toasts.during("Signing out…", 400) { a.signOut() }; m.toasts.show("Signed out. Your notes are still on this device.") } }, kind = ButtonKind.Primary) }) {
        Label("Your notes stay on this device and in OneDrive. They no longer sync until you connect again.", lineHeight = 24.sp)
    }
}

/** The client ID is typed or pasted once. Afterwards only its end is shown (SET-2). */
fun keysDialog(m: AppModel, a: CloudAccount?, after: (() -> Unit)? = null): Unit = m.show { close ->
    AppDialog("Keys and IDs", close, buttons = { if (after == null) AppButton("Done", close, kind = ButtonKind.Primary) else AppButton("Cancel", close) }) {
        if (a != null) MicrosoftId(m, a) { if (after != null) { close(); after() } }
        // Only what is needed right now, when the way to OneDrive leads here.
        if (after == null) { if (a != null) Line(); HaikuKey(m) }
    }
}

@Composable
private fun MicrosoftId(m: AppModel, a: CloudAccount, after: () -> Unit) {
    val saved by a.clientId.collectAsState(); var text by remember { mutableStateOf("") }; var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }; var busy by remember { mutableStateOf(false) }
    fun act(then: suspend () -> Unit) { busy = true; m.run("The ID could not be saved.", "saving the client ID") { try { if (text.isNotBlank()) { a.setClientId(text); text = "" }; then() } catch (e: app.notetaking.application.errors.ExpectedProblem) { result = false to e.userMessage } finally { busy = false } } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FirstInput(text, { text = it; result = null }, "Microsoft application (client) ID", saved.ifEmpty { "00000000-0000-0000-0000-000000000000" })
        Quiet("Encrypted and saved only on this device. It’s never sent to GitHub.", maxLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppButton("Save", { act { if (a.clientId.value.isNotEmpty()) { result = true to "Saved."; after() } else result = false to "Enter the client ID first." } })
            AppButton(if (busy) "Testing…" else "Test connection", { if (!busy) act { result = a.test() } })
        }
        result?.let { (ok, t) -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Icon(if (ok) Icons.CircleCheck else Icons.TriangleAlert, 20.dp, if (ok) Colors.Ok else Colors.Text); Label(t, lineHeight = 22.sp) } }
        a.redirect?.let { r -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("Redirect address of this tablet", weight = FontWeight.Bold)
            Quiet("Add it once to your app registration at Microsoft (Authentication, Add a platform, Mobile and desktop applications).", maxLines = 4)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Quiet(r, Modifier.weight(1f), maxLines = 3); AppButton("Copy", { m.s.platform.copyText(r); m.toasts.show("Address copied") }) }
        } }
    }
}

/** What automatic syncs bring is only mentioned, never asked (MERGE-9, BIN-4). */
fun showNotice(m: AppModel, n: SyncNotice) {
    fun from(d: String) = if (d.isEmpty()) "your other device" else "“$d”"
    when (n) {
        is SyncNotice.Added -> { val here = (m.nav.place as? Place.Note)?.id; val c = here?.let(n.notes::get); m.toasts.show(if (c != null) "${plural(c, "change")} added from ${from(n.device)}" else "New in ${plural(n.notes.size, "note")} from ${from(n.device)}") }
        is SyncNotice.DeletedWhileWorking -> m.toasts.show("“${n.name}” was deleted on your other device. Your new work is in the bin with it.", "Restore") { m.run("It could not be restored.", "restoring from the bin") { m.s.organizer.restore(n.id) } }
        is SyncNotice.CameBack -> m.toasts.show("“${n.name}” had new work and is back in the bin for 30 days.")
    }
}

/** After three days without a sync, the user should know (SET-5). */
fun warnIfNotSynced(m: AppModel) {
    val a = m.s.sync.account ?: return; val notes = m.library.all.values.filter { it.type == app.notetaking.domain.model.NodeType.Note }.ifEmpty { return }
    val since = maxOf(m.s.sync.lastSyncMs.value, notes.minOf { app.notetaking.domain.model.HybridClock.ms(it.made?.stamp?.time ?: 0) })
    if (m.s.nowMs() - since < 3 * 86_400_000L) return
    val text = "Your notes have not synced for ${(m.s.nowMs() - since) / 86_400_000} days." + if (m.s.platform.isTablet) " Uninstalling the app would delete everything that isn’t in OneDrive." else " The newest work is only on this laptop."
    if (a.isConnected.value) m.toasts.show(text, "Sync now") { syncNow(m, null, "all") } else m.toasts.show(text, "Connect") { m.go(Place.Settings) }
}

/** Syncing a database that is in use can damage it (INST-2). */
@androidx.compose.runtime.Composable
fun PlaceWarning(folder: String, close: () -> Unit) = AppDialog("Please move the app’s folder", close, buttons = { AppButton("Understood", close, kind = ButtonKind.Primary) }) {
    Label("The app is inside a folder that OneDrive syncs. OneDrive copies the file with your notes while it is being written, and that can damage it.", lineHeight = 24.sp)
    Quiet(folder, maxLines = 3)
    Label("Close the app and move its whole folder somewhere else, for example to C:\\Notes. Your notes move with it. They still sync, because the app does that by itself.", lineHeight = 24.sp)
}
