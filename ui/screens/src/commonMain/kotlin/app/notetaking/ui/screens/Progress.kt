package app.notetaking.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.*
import app.notetaking.domain.model.FileRef
import app.notetaking.domain.model.Id
import app.notetaking.ui.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

// Whatever takes longer than a moment says what it does and, where that is known, how far it is (UI-8).

/** Only when it takes longer than a moment, so that nothing flickers. */
@Composable
fun Later(afterMs: Long = 300, content: @Composable () -> Unit) { var now by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(afterMs); now = true }; if (now) content() }

/** A sign that turns, what is being done, and a bar when it is known how far it is. For dialogs. */
@Composable
fun Doing(text: String, part: Float?, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Turning(Colors.Quiet); Label(text, color = Colors.Quiet) }
    if (part != null) ProgressBar(part, Modifier.fillMaxWidth())
}

/** Something that has to come from OneDrive first, and what OneDrive is doing right now. */
@Composable
fun BoxScope.FileOnItsWay(m: AppModel, text: String, file: FileRef? = null) {
    val held by m.s.sync.held.collectAsState()
    val sync by m.s.sync.state.collectAsState(); val line = StatusLine.of(SaveState.Saved, sync, ::clock)
    Column(Modifier.align(Alignment.Center).padding(24.dp).widthIn(max = 520.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Label(text, color = Colors.Quiet, align = TextAlign.Center, lineHeight = 24.sp)
        if (line.kind == StatusLine.Kind.Busy) Doing(line.text, line.fraction) else if (sync != SyncState.NotConnected) Quiet(line.text, maxLines = 3)
        if (file != null && held?.keys?.contains(file.hash) == true) AppButton("Get it now, ${megabytes(file.size)}", { m.askForFile(file.hash, file.size, "PDF") }, kind = ButtonKind.Primary)
    }
}

/** Lets the user choose files. The tablet copies them first, and says so. */
suspend fun AppModel.choose(kind: Pick, many: Boolean = false): List<PickedFile> {
    var w: Toasts.Work? = null
    try { return s.platform.pick(kind, many) { name, part -> (w ?: toasts.begin("").also { w = it }).set("Copying “$name”…", part) } } finally { w?.let(toasts::end) }
}

/** Takes files in one after the other. [take]: does it and reports how far it is with this one. */
suspend fun AppModel.importing(files: List<PickedFile>, take: suspend (PickedFile, (Float) -> Unit) -> Unit) = toasts.during("Importing…") { w ->
    for ((i, f) in files.withIndex()) { w.set(if (files.size > 1) "Importing ${i + 1} of ${files.size}: “${f.name}”" else "Importing “${f.name}”…", 0f); take(f, w::at) }
}

/**
 * Closing while a lot is still on its way (SYNC-12). A few changes are sent quickly after the window is gone. Otherwise the
 * user decides. [close]: really closes. Returns false when there is something to ask.
 */
fun mayClose(m: AppModel, close: () -> Unit): Boolean {
    if ((m.s.sync.state.value as? SyncState.Moving)?.fraction == null) return true
    m.show { shut ->
        val sync by m.s.sync.state.collectAsState(); val now = sync as? SyncState.Moving; var wait by remember { mutableStateOf(false) }
        // Between two steps there is a moment without anything on its way.
        LaunchedEffect(wait, now == null) { if (wait && now == null) { delay(3000); shut(); close() } }
        AppDialog("OneDrive is not finished yet", shut, buttons = {
            AppButton("Keep the app open", shut)
            if (!wait) AppButton("Close when it’s done", { wait = true })
            AppButton("Close now", { shut(); close() }, kind = ButtonKind.Primary)
        }) {
            Doing(now?.text("Sending your changes…") ?: "Finishing…", now?.fraction ?: 1f)
            Label(if (wait) "The app closes by itself when everything is done." else "Everything is saved on this device. If you close now, the rest continues the next time you open the app.", lineHeight = 24.sp)
        }
    }
    return false
}
