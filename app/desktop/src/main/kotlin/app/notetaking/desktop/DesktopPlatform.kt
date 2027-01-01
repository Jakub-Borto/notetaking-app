package app.notetaking.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Window
import app.notetaking.application.*
import app.notetaking.application.errors.APP_NAME
import app.notetaking.application.errors.ErrorCenter
import app.notetaking.data.files.writeAtomically
import app.notetaking.ui.design.AppTheme
import app.notetaking.ui.design.ErrorPopUp
import app.notetaking.ui.design.ReportActions
import app.notetaking.ui.design.Toasts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.*
import java.awt.datatransfer.*
import java.awt.image.BufferedImage
import com.sun.jna.platform.win32.KnownFolders
import com.sun.jna.platform.win32.Shell32Util
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO

class DesktopPlatform(private val folders: Folders) : Platform, ReportActions {
    var window: Frame? = null
    override val isTablet = false

    private val clipboard get() = Toolkit.getDefaultToolkit().systemClipboard
    override fun copyText(text: String) = clipboard.setContents(StringSelection(text), null)
    override fun copy(text: String) = copyText(text)

    @Volatile override var ownsClipboard = false; private set
    override fun copyPicture(png: ByteArray) {
        val image = ImageIO.read(png.inputStream())
        clipboard.setContents(object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
            override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.imageFlavor
            override fun getTransferData(f: DataFlavor): Any = if (f == DataFlavor.imageFlavor) image else throw UnsupportedFlavorException(f)
        }) { _, _ -> ownsClipboard = false }
        ownsClipboard = true
    }

    override suspend fun pastePicture(): PickedFile? = withContext(Dispatchers.IO) {
        val c = clipboard.getContents(null) ?: return@withContext null
        if (c.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            @Suppress("UNCHECKED_CAST") val f = (c.getTransferData(DataFlavor.javaFileListFlavor) as List<File>).firstOrNull { it.extension.lowercase() in PICTURES }
            if (f != null) return@withContext PickedFile(f.name, f.path)
        }
        if (!c.isDataFlavorSupported(DataFlavor.imageFlavor)) return@withContext null
        val i = c.getTransferData(DataFlavor.imageFlavor) as Image
        val b = i as? BufferedImage ?: BufferedImage(i.getWidth(null), i.getHeight(null), BufferedImage.TYPE_INT_ARGB).also { it.createGraphics().run { drawImage(i, 0, 0, null); dispose() } }
        val f = File(folders.tmp, "paste-${UUID.randomUUID()}.png"); f.writeAtomically { ImageIO.write(b, "png", it) }
        PickedFile("Pasted image.png", f.path)
    }

    override suspend fun pasteText(): String? = withContext(Dispatchers.IO) { val c = clipboard.getContents(null); if (c != null && c.isDataFlavorSupported(DataFlavor.stringFlavor)) c.getTransferData(DataFlavor.stringFlavor) as String else null }

    /** Windows' own file window, on the thread that belongs to it. */
    private suspend fun ask(title: String, mode: Int, name: String?, types: Set<String>, many: Boolean = false): List<File> = withContext(Dispatchers.Main) {
        val d = FileDialog(window, title, mode); d.isMultipleMode = many
        d.file = name ?: types.joinToString(";") { "*.$it" }
        d.isVisible = true
        val chosen = d.files.toList(); d.dispose(); chosen
    }

    override suspend fun pick(kind: Pick, many: Boolean, copying: (String, Float) -> Unit): List<PickedFile> = when (kind) {
        Pick.Pdf -> ask("Choose a PDF", FileDialog.LOAD, null, setOf("pdf"), many)
        Pick.Image -> ask("Choose an image", FileDialog.LOAD, null, PICTURES, many)
        Pick.Audio -> ask("Choose a recording", FileDialog.LOAD, null, setOf("m4a", "mp3", "wav", "mp4", "aif", "aiff"), many)
        Pick.Questions -> ask("Choose the zip with the questions", FileDialog.LOAD, null, setOf("zip", "json"), many)
        Pick.Text -> ask("Choose the MD file", FileDialog.LOAD, null, setOf("md", "markdown", "txt"), many)
    }.map { PickedFile(it.name, it.path) }

    override suspend fun takePhoto(): PickedFile? = null

    override suspend fun deliver(files: List<OutFile>, title: String): String? {
        for (f in files) {
            val to = ask(title, FileDialog.SAVE, f.name, emptySet()).firstOrNull() ?: return null
            withContext(Dispatchers.IO) { to.writeAtomically { out -> File(f.path).inputStream().use { it.copyTo(out) } } }
        }
        return if (files.size == 1) "“${files[0].name}” was saved" else "${files.size} files were saved"
    }

    override suspend fun handOver(folder: String, files: List<OutFile>) = throw UnsupportedOperationException()
    override suspend fun toDownloads(file: OutFile): String = withContext(Dispatchers.IO) {
        // Windows knows where it is, also when the user has moved it to another drive.
        val folder = File(Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Downloads)); val to = freeName(folder, file.name)
        to.writeAtomically { out -> File(file.path).inputStream().use { it.copyTo(out) } }
        // In two parts: in one, a name with spaces opens "Documents" instead.
        ProcessBuilder("explorer.exe", "/select,", to.path).start(); to.name
    }

    override fun save(name: String, text: String, done: (String?) -> Unit) {
        val d = FileDialog(window, "Save report", FileDialog.SAVE).apply { file = name; isVisible = true }
        val f = d.files.firstOrNull(); d.dispose()
        if (f == null) return done(null)
        try { f.writeAtomically(text.encodeToByteArray()); done("Report saved") } catch (e: java.io.IOException) { done("The report could not be saved: ${e.message}") }
    }

    companion object { val PICTURES = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp") }
}

/** When the notes cannot be opened at all, the error itself must still be visible. */
@Composable
fun ErrorOnlyWindow(errors: ErrorCenter, exit: () -> Unit) = Window(exit, title = APP_NAME) {
    val toasts = remember { Toasts() }; val platform = remember { DesktopPlatform(Folders.find()) }; val shown by errors.shown.collectAsState()
    AppTheme { Box(Modifier.fillMaxSize()) { ErrorPopUp(errors, platform, toasts) } }
    if (shown == null) LaunchedEffect(Unit) { exit() }
}

/** "Lecture 9.zip", or "Lecture 9 (2).zip" when there is one already. */
internal fun freeName(folder: File, name: String): File {
    var f = File(folder, name); var i = 2; while (f.exists()) f = File(folder, "${name.substringBeforeLast('.')} (${i++}).${name.substringAfterLast('.')}"); return f
}
