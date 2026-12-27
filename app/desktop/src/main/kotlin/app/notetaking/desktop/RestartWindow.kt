package app.notetaking.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import app.notetaking.application.errors.APP_NAME
import app.notetaking.ui.design.*

/** Shown while the old version waits for the new one. It cannot be closed: the notes are already closed. */
@Composable
fun RestartWindow(version: String) = Window({}, rememberWindowState(size = DpSize(460.dp, 150.dp), position = WindowPosition(Alignment.Center)), title = APP_NAME, undecorated = true, resizable = false) {
    AppTheme { Column(Modifier.fillMaxSize().background(Colors.Screen).padding(24.dp), Arrangement.Center) { Label("Starting version $version…", weight = androidx.compose.ui.text.font.FontWeight.Bold); Spacer(Modifier.height(6.dp)); Quiet("Your notes are saved. If it does not start, the previous version comes back.", maxLines = 3) } }
}
