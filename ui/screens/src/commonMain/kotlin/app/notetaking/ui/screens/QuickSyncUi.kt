package app.notetaking.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.ui.canvas.decodePicture
import app.notetaking.ui.canvas.pixelsOf
import app.notetaking.ui.design.*
import kotlinx.coroutines.withContext

fun quickText(s: QuickState): String = when (s) {
    QuickState.Off -> "Off"; QuickState.NotPaired -> "Pair your two devices first"; QuickState.Searching -> "Looking for your other device…"
    is QuickState.Connected -> "Connected to ${s.device}"; QuickState.Unreachable -> "Your other device can’t be reached. OneDrive syncs as usual"
}

/** For the whole app, from inside a note (QS-2). */
fun toggleQuickSync(m: AppModel) {
    val on = !m.s.prefs.settings.value.quickSync
    if (on && m.s.quick.peers.value.isEmpty()) return pairDialog(m)
    m.scope.launchUpdate(m) { it.copy(quickSync = on) }
    m.toasts.show(if (on) "Quick sync is on. OneDrive still gets a copy every 5 minutes." else "Quick sync is off. Syncing through OneDrive only.")
}

/** Says once when the connection comes or does not come, and then stays quiet (QS-8). */
suspend fun watchQuickSync(m: AppModel) {
    var before: QuickState = QuickState.Off
    m.s.quick.state.collect { s ->
        if (s is QuickState.Connected && before !is QuickState.Connected) m.toasts.show("Quick sync: connected to ${s.device}")
        if (s == QuickState.Unreachable && before != QuickState.Unreachable) m.toasts.show("Quick sync can’t reach your other device. OneDrive syncs as usual. University Wi-Fi may block it; a phone hotspot works.")
        if (s != QuickState.Searching) before = s
    }
}

/** The laptop shows a code and the tablet reads it (QS-7). */
fun pairDialog(m: AppModel): Unit = if (m.s.quick.listens) enterCode(m) else showCode(m)

private fun showCode(m: AppModel) {
    // It stays the same while the user looks something up or types the address.
    val code = m.s.quick.newCode(); val squares = m.s.quick.picture(code)
    m.show { shut -> ShowCode(m, code, squares) { m.s.quick.stopPairing(); shut() } }
}

@Composable
private fun ShowCode(m: AppModel, code: String, squares: List<BooleanArray>, close: () -> Unit) {
    val state by m.s.quick.state.collectAsState()
    val name = (state as? QuickState.Connected)?.device
    AppDialog(if (name == null) "Pair your tablet" else "Paired with $name", close, buttons = { if (name == null) AppButton("Tablet not found?", { addressDialog(m) }); if (name == null) AppButton("Cancel", close) else AppButton("Done", close, kind = ButtonKind.Primary) }) {
        if (name != null) { Label("From now on both devices find each other by themselves when they are in the same Wi-Fi or hotspot.", lineHeight = 24.sp); return@AppDialog }
        Canvas(Modifier.align(Alignment.CenterHorizontally).size(236.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(18.dp).semantics { contentDescription = "Pairing code" }) {
            // Whole pixels, so that no light lines appear between the squares.
            val s = kotlin.math.floor(size.width / squares.size); val o = (size.width - s * squares.size) / 2
            squares.forEachIndexed { y, row -> row.forEachIndexed { x, on -> if (on) drawRect(Color.Black, Offset(o + x * s, o + y * s), Size(s, s)) } }
        }
        Label("On the tablet: Settings, “Paired devices”, “Pair new”. Then take a photo of this code.", lineHeight = 24.sp)
        Quiet("Or type it there: $code", maxLines = 2)
    }
}

private fun enterCode(m: AppModel): Unit = m.show { close ->
    var text by remember { mutableStateOf("") }; var problem by remember { mutableStateOf("") }
    suspend fun use(code: String) { if (m.s.quick.enter(code)) { close(); m.toasts.show("Code saved. The laptop connects in a moment.") } else problem = "The code has 24 letters and digits. Please check it." }
    AppDialog("Pair your laptop", close, buttons = { AppButton("Cancel", close); if (text.isNotBlank()) AppButton("Pair", { m.run("Pairing did not work.", "pairing") { use(text) } }, kind = ButtonKind.Primary) }) {
        Label("On the laptop: Settings, “Paired devices”, “Pair new”. It shows a code.", lineHeight = 24.sp)
        DashedButton("Take a photo of the code", Icons.Camera, { m.run("The photo could not be read.", "reading the pairing code") {
            val photo = m.s.platform.takePhoto() ?: return@run
            val code = m.toasts.during("Reading the code…", 400) { withContext(m.s.workers) { sequenceOf(1200, 2400).firstNotNullOfOrNull { side -> decodePicture(photo.path, side)?.let(::pixelsOf)?.let(m.s.quick::read) } } }
            if (code == null) problem = "There is no pairing code in this photo. Hold the tablet closer and straight." else use(code)
        } }, Modifier.fillMaxWidth().height(110.dp))
        TextInput(text, { text = it; problem = "" }, Modifier.fillMaxWidth(), "ABCD-EFGH-…", "Or type the code")
        if (problem.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.TriangleAlert, 20.dp); Label(problem, lineHeight = 22.sp) }
    }
}

fun pairedDevicesDialog(m: AppModel): Unit = m.show { close ->
    val peers by m.s.quick.peers.collectAsState(); val state by m.s.quick.state.collectAsState()
    AppDialog("Paired devices", close, buttons = { AppButton("Pair new", { close(); pairDialog(m) }, icon = Icons.Plus); AppButton("Done", close, kind = ButtonKind.Primary) }) {
        Quiet(quickText(state), maxLines = 3)
        Column { for (p in peers) { Line(); Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(if (m.s.quick.listens) Icons.Laptop else Icons.Smartphone, 22.dp, Colors.Quiet); Label(p.name, Modifier.weight(1f), weight = FontWeight.Bold); AppButton("Remove", { m.run("The device could not be removed.", "removing a paired device") { m.s.quick.remove(p.id); m.toasts.show("“${p.name}” was removed. It can’t connect any more.") } }) } } }
        if (peers.isEmpty()) Label("Nothing is paired yet. Quick sync sends your writing straight to your other device in the same Wi-Fi or hotspot.", color = Colors.Quiet, lineHeight = 24.sp)
        if (m.s.quick.listens) Quiet("Address of this tablet: ${m.s.quick.ownAddresses().joinToString().ifEmpty { "no Wi-Fi" }}", maxLines = 3) else if (peers.isNotEmpty()) AppButton("Tablet not found?", { close(); addressDialog(m) })
    }
}

/** The last way when the network hides the devices from each other. */
private fun addressDialog(m: AppModel): Unit { val back = m.dialog; m.show { close ->
    var text by remember { mutableStateOf(m.s.quick.address.value) }; fun leave() { close(); m.dialog = back }
    AppDialog("Tablet not found?", ::leave, buttons = { AppButton("Cancel", ::leave); AppButton("Save", { m.run("The address could not be saved.", "saving an address") { m.s.quick.setAddress(text); leave() } }, kind = ButtonKind.Primary) }) {
        Label("Both devices must be in the same Wi-Fi or hotspot. The tablet shows its address in Settings, “Paired devices”.", lineHeight = 24.sp)
        FirstInput(text, { text = it }, "Address of the tablet", "192.168.1.20")
        Quiet("University Wi-Fi often blocks direct connections. A hotspot from your phone is the known way around it.", maxLines = 3)
    }
} }
