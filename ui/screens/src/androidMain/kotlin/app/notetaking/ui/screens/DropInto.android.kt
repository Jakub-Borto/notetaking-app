package app.notetaking.ui.screens

import androidx.compose.ui.Modifier
import app.notetaking.application.PickedFile

/** Dragging files is for the laptop. The tablet and the phone have "Share" (SHARE-2). */
actual fun Modifier.fileTarget(wants: (List<String>) -> Boolean, over: (Boolean) -> Unit, end: () -> Unit, drop: (List<PickedFile>) -> Unit): Modifier = this
