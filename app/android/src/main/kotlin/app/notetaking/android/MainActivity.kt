package app.notetaking.android

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.notetaking.ui.canvas.LocalPenErrors
import app.notetaking.ui.design.AppTheme
import app.notetaking.ui.design.Colors
import app.notetaking.ui.design.ErrorPopUp
import app.notetaking.ui.design.Toasts
import app.notetaking.ui.screens.App
import app.notetaking.ui.screens.AppModel
import app.notetaking.ui.screens.shared
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as NotesApp

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before anything else: files are chosen and permissions are asked through the activity.
        app.platform.attach(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        // The fastest mode of the screen, for the pen (INK-1).
        window.attributes = window.attributes.apply { preferredDisplayModeId = display.supportedModes.filter { it.physicalWidth == display.mode.physicalWidth && it.physicalHeight == display.mode.physicalHeight }.maxByOrNull { it.refreshRate }?.modeId ?: 0; layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        if (savedInstanceState == null) takeShared(intent)
        setContent {
            var model by remember { mutableStateOf<AppModel?>(null) }
            LaunchedEffect(Unit) { model = app.model() }
            CompositionLocalProvider(LocalPenErrors provides { app.errors.report(it, "The pen could not be drawn.", "drawing a stroke") }) {
                val m = model
                // Android writes the time until here into its log: the first screen can be used.
                LaunchedEffect(m?.ready) { if (m?.ready == true) { withFrameNanos {}; reportFullyDrawn() } }
                if (m != null) App(m) else AppTheme { Box(Modifier.fillMaxSize().background(Colors.Screen)) { ErrorPopUp(app.errors, app.platform, remember { Toasts() }) } }
            }
        }
    }

    /** Another app shares files with this one. Each intent counts once, also when the screen is turned. */
    private fun takeShared(i: android.content.Intent?) {
        if (i == null || i.action != android.content.Intent.ACTION_SEND && i.action != android.content.Intent.ACTION_SEND_MULTIPLE || i.getBooleanExtra(TAKEN, false)) return
        i.putExtra(TAKEN, true)
        val uris = if (i.action == android.content.Intent.ACTION_SEND) listOfNotNull(i.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)) else i.getParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java).orEmpty()
        app.scope.launch { app.model()?.let { m -> m.run("The shared files could not be read.", "copying shared files") { m.shared(m.toasts.during("Copying what was shared…") { w -> app.platform.take(uris.take(50)) { name, part -> w.set("Copying “$name”…", part) } }) } } }
    }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); setIntent(i); takeShared(i) }
    private companion object { const val TAKEN = "app.notetaking.taken" }

    override fun onStart() { super.onStart(); app.scope.launch { app.model()?.let { it.s.quick.inUse(true); it.cameBack() } } }
    /** Leaving the app always saves (TXT-3). The process can be ended by the system at any time after this. */
    override fun onStop() { super.onStop(); app.scope.launch { app.model()?.let { it.wentAway(); if (it.saveEverything()) it.s.sync.leaving(); if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) it.s.quick.inUse(false) } } }
    override fun onDestroy() { app.platform.detach(this); super.onDestroy() }
}
