package app.notetaking.ui.screens

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import app.notetaking.application.PickedFile

actual fun Modifier.dropFiles(onDrop: (List<PickedFile>, Offset) -> Unit): Modifier = this
