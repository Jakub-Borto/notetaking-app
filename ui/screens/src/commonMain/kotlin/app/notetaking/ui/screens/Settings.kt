package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.Detail
import app.notetaking.domain.ink.PenSettings
import app.notetaking.ui.design.*
import app.notetaking.ui.design.res.Res

@Composable
private fun SettingRow(title: String, text: String, button: @Composable () -> Unit) = Column {
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(vertical = 10.dp), Arrangement.spacedBy(16.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).widthIn(min = 200.dp)) { Label(title, weight = FontWeight.Bold); Quiet(text, maxLines = 3) }
        button()
    }
    Line()
}

@Composable
fun SettingsScreen(m: AppModel) = Column {
    TopBar(m, { Title("Settings") })
    val settings by m.s.prefs.settings.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = edge(), end = edge(), bottom = 32.dp).widthIn(max = 980.dp).testTag("content")) {
        m.s.sync.account?.let { a ->
            val connected by a.isConnected.collectAsState(); val state by m.s.sync.state.collectAsState(); val last by m.s.sync.lastSyncMs.collectAsState()
            SettingRow("OneDrive", if (!connected) "Not connected. Your notes are only on this device" else if ((state as? app.notetaking.application.SyncState.Failed)?.needsSignIn == true) "Please sign in again. Your notes are safe on this device" else "Connected. ${if (last > 0) "Last sync ${dayAndClock(last, m.s.nowMs())}" else "Nothing synced yet"}") {
                if (connected) AppButton("Manage", { oneDriveDialog(m, a) }) else AppButton("Connect", { connectOneDrive(m, a) }, kind = ButtonKind.Primary)
            }
        }
        val microsoft = m.s.sync.account?.let { val id by it.clientId.collectAsState(); id }; val haiku by m.s.grading.key.collectAsState()
        SettingRow("Keys and IDs", listOfNotNull(microsoft?.let { if (it.isEmpty()) "The Microsoft app ID is missing" else "Microsoft app ID added" }, if (haiku.isEmpty()) "No Anthropic key. Open answers are not graded" else "Anthropic key added").joinToString(". ") + if (haiku.isEmpty() && microsoft.isNullOrEmpty()) "" else ". Encrypted on this device") { AppButton(if (microsoft?.isEmpty() == true || microsoft == null && haiku.isEmpty()) "Add" else "Edit", { keysDialog(m, m.s.sync.account) }) }
        if (m.s.platform.hasQuickSync) {
            val peers by m.s.quick.peers.collectAsState(); val quick by m.s.quick.state.collectAsState()
            SettingRow("Paired devices", if (peers.isEmpty()) "None. Quick sync needs a paired device" else "${peers.joinToString { it.name }}. Quick sync: ${quickText(quick).replaceFirstChar { it.lowercase() }}") { AppButton(if (peers.isEmpty()) "Pair new" else "Manage", { if (peers.isEmpty()) pairDialog(m) else pairedDevicesDialog(m) }) }
        }
        SettingRow("Pens and S Pen button", "${plural(settings.pens.size, "saved pen")}. Holding the button erases") { AppButton("Edit", { pensDialog(m) }) }
        SettingRow("Drawing detail", "How much is simplified while you zoom or scroll fast. Only for this device") {
            Segments(Detail.entries.map { it to it.name }, settings.detail, { d -> m.scope.launchUpdate(m) { it.copy(detail = d) } }, Modifier.width(320.dp))
        }
        SettingRow("Daily study goal", "Counts only while you are in a quiz or flashcards. The same on all devices") { GoalStepper(m) }
        val subjects = m.store.library.collectAsState().value.subjects
        SettingRow("When to offer the next lecture", if (subjects.isEmpty()) "There are no subjects yet" else subjects.joinToString(", ") { "${it.name} ${it.limit}%" } + " known") { AppButton("Edit", { limitsDialog(m) }, Modifier.testTag("limits")) }
        SettingRow("Storage", "How much your notes, slides and recordings use") { AppButton("Show", { storageDialog(m) }) }
        if (m.s.backups != null) SettingRow("Backups in OneDrive", "Made once a day by the first device that is synced. You can go back to one") { AppButton("Restore a backup", { backupsDialog(m) }) }
        SettingRow("Export everything", "All folders with PDFs, images, recordings and text, as one zip") { AppButton("Export", { exportEverythingDialog(m) }) }
        val update by m.s.updates.state.collectAsState(); val waits by m.s.updates.held.collectAsState()
        SettingRow("Updates", "Version ${m.s.updates.version}. " + when (val u = update) { is app.notetaking.application.UpdateState.Ready -> "Version ${u.version} is ready to install"; is app.notetaking.application.UpdateState.Downloading -> "Downloading version ${u.version}: ${u.percent}%"; else -> if (waits != null) "A new version waits for Wi-Fi" else "New versions are found once a day" }) {
            if (m.s.updates.previous != null) AppButton("Go back to previous version", { goBackDialog(m) })
            if (update is app.notetaking.application.UpdateState.Ready) AppButton("Install", { updateDialog(m) }, kind = ButtonKind.Primary) else AppButton("Check now", { m.run("The check for updates did not work.", "looking for updates") { val said = m.toasts.during("Looking for a new version…") { m.s.updates.checkNow() }; m.s.updates.held.value?.let { updateWifiDialog(m, it) } ?: m.toasts.show(said) } })
        }
        SettingRow("Recent errors", "The last 100 error reports") { AppButton("Show", { recentErrorsDialog(m) }) }
        SettingRow("Test the error pop-up", "Causes a real test error, so you can see what appears when something goes wrong") {
            AppButton("Test", { m.run("This is only a test.", "testing the error pop-up") { error("Test error, caused on purpose in Settings") } })
        }
        SettingRow("Licenses", "The work of others that this app is built on") { AppButton("Show", { licensesDialog(m) }) }
    }
}

fun kotlinx.coroutines.CoroutineScope.launchUpdate(m: AppModel, change: (app.notetaking.application.DeviceSettings) -> app.notetaking.application.DeviceSettings): kotlinx.coroutines.Job = m.run("The setting could not be saved.", "changing a setting") { m.s.prefs.update({ applySettings(m) }, change) }

/** Settings that open notes use at once. */
fun applySettings(m: AppModel, tabs: Collection<NoteTab> = m.tabs.values) { val s = m.s.prefs.settings.value; for (t in tabs) t.controller.run { sensitivity = s.pressure; eraserSize = s.eraserSize; snapping = s.snap; coarseness = when (s.detail) { Detail.Sharpest -> 0f; Detail.Balanced -> .3f; Detail.Fastest -> .7f }; pen = s.pens.getOrElse(s.activePen) { s.pens[0] } } }

val PEN_COLORS = listOf(0xFF1B2233, 0xFF2456D6, 0xFFD0342C, 0xFF1E8E4E, 0xFFE07B00, 0xFF8A3FD1, 0xFFD6338A, 0xFF0F8B9D, 0xFF7A5230, 0xFF6B7384).map { it.toInt() }

fun pensDialog(m: AppModel): Unit = m.show { close ->
    val settings by m.s.prefs.settings.collectAsState()
    AppDialog("Pens and S Pen button", close, buttons = {
        AppButton("Add pen", { addPen(m) }, icon = Icons.Plus)
        AppButton("Done", close, kind = ButtonKind.Primary)
    }) {
        Column {
            settings.pens.forEachIndexed { i, p ->
                Line()
                Row(Modifier.heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    PenLine(p, Modifier.width(60.dp)); Label(p.name, Modifier.weight(1f), maxLines = 1)
                    AppButton("Edit", { penDialog(m, i) { pensDialog(m) } })
                }
            }
        }
        Label("Pressure sensitivity")
        PressureTest(m)
        Quiet("Holding the S Pen button erases. It stays an eraser until you let go and lift the pen.", maxLines = 3)
    }
}

@Composable
fun PenLine(p: PenSettings, modifier: Modifier = Modifier) = Box(modifier.height((p.width / 11f).coerceIn(3f, 18f).dp).clip(RoundedCornerShape(4.dp)).background(Color(p.color)).border(1.dp, if (Color(p.color).run { red + green + blue } < .9f) Colors.Quiet else Color.Transparent, RoundedCornerShape(4.dp)))

fun addPen(m: AppModel) = m.scope.launchUpdate(m) { s -> val c = PEN_COLORS.firstOrNull { c -> s.pens.none { it.color == c } } ?: PEN_COLORS[0]; s.copy(pens = s.pens + PenSettings(app.notetaking.application.newId(), penName(c), c, 55)) }

fun penName(color: Int) = when (color) { PEN_COLORS[0] -> "Black pen"; PEN_COLORS[1] -> "Blue pen"; PEN_COLORS[2] -> "Red pen"; PEN_COLORS[3] -> "Green pen"; PEN_COLORS[4] -> "Orange pen"; PEN_COLORS[5] -> "Purple pen"; PEN_COLORS[6] -> "Pink pen"; PEN_COLORS[7] -> "Teal pen"; PEN_COLORS[8] -> "Brown pen"; else -> "Grey pen" }

/** Color and thickness of one pen. Only new ink changes (INK-3). */
fun penDialog(m: AppModel, index: Int, after: () -> Unit = {}): Unit = m.show { close ->
    val settings by m.s.prefs.settings.collectAsState()
    val pen = settings.pens.getOrNull(index)
    fun done() { close(); after() }
    fun change(p: PenSettings) = m.scope.launchUpdate(m) { it.copy(pens = it.pens.mapIndexed { i, old -> if (i == index) p else old }) }
    AppDialog(pen?.name ?: "Pen", ::done, buttons = {
        if (settings.pens.size > 1) AppButton("Remove pen", { done(); m.scope.launchUpdate(m) { s -> s.copy(pens = s.pens.filterIndexed { i, _ -> i != index }, activePen = 0) } }, kind = ButtonKind.Destructive, icon = Icons.Trash2)
        AppButton("Done", ::done, kind = ButtonKind.Primary)
    }) {
        if (pen == null) return@AppDialog
        Label("Color")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (c in PEN_COLORS) Pressable({ change(pen.copy(color = c, name = penName(c))) }, Modifier.size(MinTouch), penName(c), round = 22.dp, background = Color(c), hover = Color(c), border = androidx.compose.foundation.BorderStroke(1.dp, Colors.Quiet)) { if (c == pen.color) Icon(Icons.Check, 22.dp, Color.White) }
        }
        Label("Thickness: ${pen.width / 100}.${(pen.width % 100 / 10)}${pen.width % 10} mm")
        Slider((pen.width - 15) / 285f, { change(pen.copy(width = (15 + it * 285).toInt() / 5 * 5)) }, "Thickness", Modifier.fillMaxWidth())
        Box(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(10.dp)).background(Colors.Page), Alignment.Center) { PenLine(pen, Modifier.fillMaxWidth(.7f)) }
        Quiet("Only new writing changes. What is already on the pages stays as it is.", maxLines = 3)
    }
}

fun recentErrorsDialog(m: AppModel): Unit = m.show { close ->
    var open by remember { mutableStateOf<app.notetaking.application.errors.ErrorReport?>(null) }
    val list = remember { m.errors.recent() }
    val r = open
    AppDialog("Recent errors", close, 860.dp, buttons = {
        if (r != null) { AppButton("Back to the list", { open = null }); AppButton("Copy error", { m.s.reports.copy(r.asText()); m.toasts.show("Error copied. Paste it to Claude Code.") }, icon = Icons.ClipboardPaste) }
        AppButton("Close", close, kind = ButtonKind.Primary)
    }) {
        if (r != null) androidx.compose.foundation.text.selection.SelectionContainer { androidx.compose.foundation.text.BasicText(r.asText(), Modifier.fillMaxWidth().background(Colors.Desk, RoundedCornerShape(10.dp)).padding(14.dp), textStyle(14.sp, lineHeight = 21.sp).copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)) }
        else if (list.isEmpty()) Label("No errors so far.", color = Colors.Quiet)
        else Column { for (e in list) { Line(); Pressable({ open = e }, Modifier.fillMaxWidth().heightIn(min = 56.dp), round = 6.dp, align = Alignment.CenterStart) { Column(Modifier.padding(6.dp)) { Label(e.trace.substringBefore('\n'), maxLines = 1); Quiet("${e.time}, ${e.doing}") } } } }
    }
}

fun licensesDialog(m: AppModel): Unit = m.show { close ->
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { text = listOf("Figtree" to "figtree", "Lucide icons" to "lucide", "Libraries" to "libraries").mapNotNull { (title, f) -> try { title + "\n\n" + Res.readBytes("files/licenses/$f.txt").decodeToString() } catch (e: org.jetbrains.compose.resources.MissingResourceException) { null } }.joinToString("\n\n\n") }
    AppDialog("Licenses", close, 860.dp, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) { androidx.compose.foundation.text.selection.SelectionContainer { Label(text, size = 14.sp, color = Colors.Quiet, lineHeight = 20.sp) } }
}

/** The user decides when (INST-5). Notes are saved and backed up first (INST-6). */
fun updateDialog(m: AppModel): Unit = m.show { close ->
    val u = m.s.updates.state.collectAsState().value as? app.notetaking.application.UpdateState.Ready
    AppDialog("Update ready", close, buttons = { AppButton("Later", close); AppButton("Install", { close(); restartInto(m) { m.s.updates.install() } }, kind = ButtonKind.Primary) }) {
        Label("Version ${u?.version.orEmpty()} was downloaded and checked. Your notes are saved and backed up first, and nothing in them changes.", lineHeight = 24.sp)
        if (!u?.notes.isNullOrBlank()) CardBox(Modifier.fillMaxWidth(), Colors.Screen) { Label(u!!.notes.trim(), Modifier.padding(16.dp, 14.dp), lineHeight = 22.sp) }
        Quiet(if (m.s.platform.isTablet) "The app closes for a moment. Open it again afterwards." else "The app restarts by itself. If the new version does not start, this one comes back.", maxLines = 3)
        // Samsung has no exception for a single app, so the user has to switch it off for a moment.
        if (m.s.platform.isTablet) Quiet("Is Samsung’s Auto Blocker on? Turn it off first in the ${m.s.platform.word}’s Settings, “Security and privacy”, “Auto Blocker”. Turn it on again afterwards.", maxLines = 4)
    }
}

private fun goBackDialog(m: AppModel): Unit = m.show { close ->
    AppDialog("Go back to version ${m.s.updates.previous.orEmpty()}?", close, buttons = { AppButton("Cancel", close); AppButton("Go back", { close(); restartInto(m) { m.s.updates.goBack() } }, kind = ButtonKind.Primary) }) {
        Label("The app restarts. All your notes stay as they are. Version ${m.s.updates.version} is not offered again, but newer ones are.", lineHeight = 24.sp)
    }
}

private fun restartInto(m: AppModel, change: suspend () -> Unit) = m.run("The update could not be installed.", "installing an update") { if (m.saveEverything()) m.toasts.during("Saving a backup of your notes. The app restarts in a moment…") { change() } else m.toasts.show("Something is not saved yet. Please try again in a moment.") }

/** Says once that an update worked (INST-9). Not after the first start, and not after going back to an older version. */
suspend fun sayUpdated(m: AppModel) {
    val now = m.s.updates.version; val settings = m.s.prefs.settings.value; val old = settings.lastVersion
    val parts = versionParts(now) ?: return
    if (now == old) return
    val before = versionParts(old) ?: listOf(0)
    if (settings.firstStartDone && parts.zip(before + List(parts.size) { 0 }).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } == true) m.show { close ->
        AppDialog("The update worked", close, buttons = { AppButton("OK", close, kind = ButtonKind.Primary) }) {
            Label("You now have version $now. Your notes are just as you left them.", lineHeight = 24.sp)
        }
    }
    // Afterwards, so that a busy disk does not delay the message.
    m.s.prefs.update { it.copy(lastVersion = now) }
}

/** Null for a development version without numbers. */
private fun versionParts(v: String): List<Int>? = v.split('.').map { it.toIntOrNull() ?: return null }

/** The new version did not start and the old one is back (INST-6). */
fun updateFailedDialog(m: AppModel, version: String): Unit = m.show { close ->
    AppDialog("The update did not work", close, buttons = { AppButton("OK", close, kind = ButtonKind.Primary) }) {
        Label("Version $version did not start on this computer, so version ${m.s.updates.version} is running again. Your notes are safe and nothing has changed.", lineHeight = 24.sp)
        Quiet("Version $version is not offered again. The next one is.", maxLines = 3)
    }
}

/** A new version was found, and there is only mobile data. */
private fun updateWifiDialog(m: AppModel, bytes: Long): Unit = m.show { close ->
    AppDialog("Download the new version, ${app.notetaking.application.megabytes(bytes)}, without Wi-Fi?", close, buttons = {
        AppButton("Now", { close(); m.run("The update could not be downloaded.", "downloading an update") { m.toasts.show(m.toasts.during("Downloading the new version…") { m.s.updates.downloadAnyway() }) } }); AppButton("Wait for Wi-Fi", close, kind = ButtonKind.Primary)
    }) { Label("There is no Wi-Fi right now, so this would use your mobile data. With Wi-Fi it is downloaded by itself.", lineHeight = 24.sp) }
}
