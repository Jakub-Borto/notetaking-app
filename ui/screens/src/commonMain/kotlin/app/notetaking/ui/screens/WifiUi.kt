package app.notetaking.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.ui.design.*

/** "1 recording and 2 PDFs" */
private fun things(l: List<Held>) = Held.entries.mapNotNull { k -> val n = l.count { it == k }; if (n == 0) null else if (k == Held.Notes) "your notes" else plural(n, k.word) }.let { if (it.size < 2) it.joinToString() else it.dropLast(1).joinToString() + " and " + it.last() }

/** "Upload 1 recording, 84 MB, without Wi-Fi?" */
fun wifiQuestion(h: HeldFiles) = (if (h.down.isEmpty()) "Upload" else if (h.up.isEmpty()) "Download" else "Sync") + " ${things(h.up + h.down)}, ${megabytes(h.bytes)}, without Wi-Fi?"

/** Asks once for everything that waits, and again only when something new comes (DATA3-1). */
fun wifiDialog(m: AppModel): Unit = m.show { close ->
    val held by m.s.sync.held.collectAsState(); val h = held; var said by remember { mutableStateOf(false) }
    if (h == null) { LaunchedEffect(Unit) { close() }; return@show }
    // Closing it in another way is the same as waiting.
    DisposableEffect(Unit) { onDispose { if (!said) m.run("Your answer could not be saved.", "waiting for Wi-Fi") { m.s.sync.waitForWifi(h.keys) } } }
    AppDialog(wifiQuestion(h), close, buttons = { AppButton("Now", { said = true; close(); m.run("The files could not be synced.", "using mobile data") { m.s.sync.useMobileData(h.keys) } }); AppButton("Wait for Wi-Fi", close, kind = ButtonKind.Primary) }) {
        Label("There is no Wi-Fi right now, so this would use your mobile data. A hotspot counts as mobile data too.", lineHeight = 24.sp)
        Quiet("Notes, questions and answers are tiny and always sync.${if (h.down.isNotEmpty()) "" else " The files are saved on this device."}", maxLines = 3)
    }
}

/** For one file that the user wants to see and that is not here yet. True when it asked. */
fun AppModel.askForFile(hash: String, bytes: Long, what: String): Boolean {
    if (s.sync.held.value?.keys?.contains(hash) != true) return false
    show { close -> AppDialog("Download this $what, ${megabytes(bytes)}, without Wi-Fi?", close, buttons = { AppButton("Now", { close(); run("The file could not be downloaded.", "using mobile data") { s.sync.useMobileData(setOf(hash)); toasts.show("Getting the $what…") } }); AppButton("Wait for Wi-Fi", close, kind = ButtonKind.Primary) }) {
        Label("It is not on this ${s.platform.word} yet, and there is no Wi-Fi right now. Only this one file would use your mobile data.", lineHeight = 24.sp)
    } }
    return true
}
