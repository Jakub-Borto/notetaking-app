package app.notetaking.ui.screens

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import app.notetaking.application.PickedFile
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DropTargetDropEvent
import java.io.File

actual fun Modifier.dropFiles(onDrop: (List<PickedFile>, Offset) -> Unit): Modifier = composed {
    val now by rememberUpdatedState(onDrop); val place = remember { arrayOf(Offset.Zero) }
    val target = remember { object : DragAndDropTarget {
        override fun onDrop(event: DragAndDropEvent): Boolean {
            val t = event.awtTransferable; if (!t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return false
            @Suppress("UNCHECKED_CAST") val files = t.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
            val e = event.nativeEvent as? DropTargetDropEvent; val scale = e?.dropTargetContext?.component?.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0
            val at = e?.location?.let { Offset((it.x * scale).toFloat(), (it.y * scale).toFloat()) - place[0] } ?: Offset.Zero
            now(files.map { PickedFile(it.name, it.path) }, at); return true
        }
    } }
    onGloballyPositioned { place[0] = it.positionInRoot() }.dragAndDropTarget({ it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) }, target)
}
