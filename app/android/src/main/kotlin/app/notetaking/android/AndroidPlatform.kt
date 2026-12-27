package app.notetaking.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import app.notetaking.application.*
import app.notetaking.data.files.writeAtomically
import app.notetaking.ui.design.ReportActions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class AndroidPlatform(private val context: Context) : Platform, ReportActions {
    override val isTablet = true
    private val tmp = File(context.filesDir, "tmp").apply { mkdirs(); listFiles()?.forEach { it.deleteRecursively() } }
    private val out = File(context.filesDir, "out").apply { mkdirs() }

    // ---- what needs the activity

    private var activity: ComponentActivity? = null
    val current: ComponentActivity? get() = activity
    private var chosen: CompletableDeferred<List<Uri>>? = null
    private var photo: CompletableDeferred<Boolean>? = null
    private var documents: ActivityResultLauncher<Array<String>>? = null
    private var pictures: ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var camera: ActivityResultLauncher<Uri>? = null

    private var permission: ActivityResultLauncher<Array<String>>? = null; private var answered: CompletableDeferred<Unit>? = null

    /** The notification is only nice to have. Recording also works without it. */
    suspend fun allowMicrophone(): Boolean {
        fun has() = context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!has()) { val wait = CompletableDeferred<Unit>(); answered = wait; (permission ?: return false).launch(arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.POST_NOTIFICATIONS)); wait.await() }
        return has()
    }

    fun attach(a: ComponentActivity) {
        permission = a.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answered?.complete(Unit) }
        activity = a
        documents = a.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { chosen?.complete(it) }
        pictures = a.registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { chosen?.complete(it) }
        camera = a.registerForActivityResult(ActivityResultContracts.TakePicture()) { photo?.complete(it) }
    }
    fun detach(a: ComponentActivity) { if (activity === a) activity = null }

    private fun uri(f: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)

    private suspend fun copyIn(uri: Uri): PickedFile = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "File"
        val f = File(tmp, "${UUID.randomUUID()}-${name.takeLast(60).replace('/', '_')}")
        f.writeAtomically { o -> (context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("The file cannot be read")).use { it.copyTo(o) } }
        PickedFile(name, f.path)
    }

    override suspend fun pick(kind: Pick, many: Boolean): List<PickedFile> {
        val wait = CompletableDeferred<List<Uri>>(); chosen?.complete(emptyList()); chosen = wait
        when (kind) {
            Pick.Pdf -> documents!!.launch(arrayOf("application/pdf"))
            Pick.Image -> pictures!!.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            Pick.Audio -> documents!!.launch(arrayOf("audio/*"))
        }
        return wait.await().take(if (many) 100 else 1).map { copyIn(it) }
    }

    override suspend fun takePhoto(): PickedFile? {
        val f = File(tmp, "photo-${UUID.randomUUID()}.jpg"); val wait = CompletableDeferred<Boolean>(); photo?.complete(false); photo = wait
        camera!!.launch(uri(f))
        return if (wait.await() && f.length() > 0) PickedFile("Photo.jpg", f.path) else null
    }

    // ---- clipboard

    private val clipboard get() = context.getSystemService(ClipboardManager::class.java)
    override fun copyText(text: String) = clipboard.setPrimaryClip(ClipData.newPlainText("Text", text))
    override fun copy(text: String) = copyText(text)
    override fun copyPicture(png: ByteArray) { val f = File(out, "clipboard.png"); f.writeAtomically(png); clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, OWN, uri(f))) }
    override val ownsClipboard get() = clipboard.primaryClipDescription?.label == OWN
    override suspend fun pastePicture(): PickedFile? {
        val c = clipboard.primaryClip ?: return null
        if (!c.description.hasMimeType("image/*")) return null
        return c.getItemAt(0)?.uri?.let { copyIn(it) }
    }

    override suspend fun pasteText(): String? = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()

    private companion object { const val OWN = "Picture from the notes app" }

    // ---- giving files to other apps

    override suspend fun deliver(files: List<OutFile>, title: String): String? { share(files, title); return null }
    override suspend fun handOver(folder: String, files: List<OutFile>) = share(files, "Files for AI")

    private suspend fun share(files: List<OutFile>, title: String) {
        val uris = withContext(Dispatchers.IO) { files.map { f -> val named = File(File(out, "share").apply { mkdirs() }, f.name); File(f.path).copyTo(named, true); uri(named) } }
        val type = files.map { when (it.name.substringAfterLast('.').lowercase()) { "pdf" -> "application/pdf"; "txt", "md" -> "text/plain"; "zip" -> "application/zip"; "m4a", "mp3", "aac", "wav" -> "audio/*"; "png", "jpg" -> "image/*"; else -> "*/*" } }.distinct().singleOrNull() ?: "*/*"
        val i = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uris.size == 1) i.putExtra(Intent.EXTRA_STREAM, uris[0]) else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        i.clipData = ClipData.newUri(context.contentResolver, title, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        (activity ?: return).startActivity(Intent.createChooser(i, title))
    }

    override fun save(name: String, text: String, done: (String?) -> Unit) {
        val f = File(File(out, "share").apply { mkdirs() }, name); f.writeText(text)
        activity?.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), name)); done(null)
    }
}
