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
            val files = files(event)
            val e = event.nativeEvent as? DropTargetDropEvent; val scale = e?.dropTargetContext?.component?.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0
            val at = e?.location?.let { Offset((it.x * scale).toFloat(), (it.y * scale).toFloat()) - place[0] } ?: Offset.Zero
            now(files.map { PickedFile(it.name, it.path) }, at); return true
        }
    } }
    onGloballyPositioned { place[0] = it.positionInRoot() }.dragAndDropTarget({ it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) }, target)
}

private fun hasFiles(e: DragAndDropEvent) = e.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
@Suppress("UNCHECKED_CAST") private fun files(e: DragAndDropEvent) = e.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>

actual fun Modifier.fileTarget(wants: (List<String>) -> Boolean, over: (Boolean) -> Unit, end: () -> Unit, drop: (List<PickedFile>) -> Unit): Modifier = composed {
    val wantsNow by rememberUpdatedState(wants); val overNow by rememberUpdatedState(over); val endNow by rememberUpdatedState(end); val dropNow by rememberUpdatedState(drop)
    val target = remember { object : DragAndDropTarget {
        override fun onEntered(event: DragAndDropEvent) = overNow(true)
        override fun onExited(event: DragAndDropEvent) = overNow(false)
        override fun onEnded(event: DragAndDropEvent) = endNow()
        override fun onDrop(event: DragAndDropEvent): Boolean { dropNow(files(event).map { PickedFile(it.name, it.path) }); return true }
    } }
    dragAndDropTarget({ hasFiles(it) && wantsNow(files(it).map { f -> f.name }) }, target)
}
