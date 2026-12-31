package app.notetaking.android

import android.app.Application
import android.os.Build
import android.os.Looper
import app.notetaking.application.NoUpdates
import app.notetaking.application.Prefs
import app.notetaking.application.QuickState
import app.notetaking.application.errors.AppInfo
import app.notetaking.application.errors.ErrorCenter
import app.notetaking.data.files.*
import app.notetaking.data.onedrive.*
import app.notetaking.data.pdf.PdfBoxTools
import app.notetaking.data.quicksync.DirectSync
import app.notetaking.data.recording.TabletAudio
import app.notetaking.data.secrets.androidSecrets
import app.notetaking.data.storage.AndroidConnections
import app.notetaking.data.storage.OpenedStore
import app.notetaking.data.storage.StoreFiles
import app.notetaking.data.update.*
import app.notetaking.ui.screens.AppModel
import app.notetaking.ui.screens.studyDay
import app.notetaking.ui.screens.Services
import app.notetaking.ui.screens.asPng
import app.notetaking.ui.screens.fontFile
import io.ktor.client.*
import io.ktor.client.engine.okhttp.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/** One background thread with a name that says what it does. */
fun thread(name: String, priority: Int = android.os.Process.THREAD_PRIORITY_DEFAULT) = Executors.newSingleThreadExecutor { r -> Thread({ android.os.Process.setThreadPriority(priority); r.run() }, name) }.asCoroutineDispatcher()

/** Lives as long as the process, so rotating the tablet or leaving the app never closes a note. */
class NotesApp : Application() {
    lateinit var errors: ErrorCenter private set
    lateinit var platform: AndroidPlatform private set
    lateinit var files: StoreFiles private set
    private lateinit var opening: Deferred<OpenedStore>
    private val wifi by lazy { Wifi(this) }
    /** On the main thread, with the clock of the screen: scrolling needs it. */
    val scope by lazy { CoroutineScope(SupervisorJob() + androidx.compose.ui.platform.AndroidUiDispatcher.Main + errors.handler("Something in the background failed.", "running a task")) }
    private var model: AppModel? = null

    override fun onCreate() {
        super.onCreate()
        val info = packageManager.getPackageInfo(packageName, 0)
        errors = ErrorCenter(
            AppInfo(info.versionName ?: "?", info.longVersionCode.toString(), "Android ${Build.VERSION.RELEASE}", "${Build.MANUFACTURER} ${Build.MODEL}"),
            FileReportStore(File(filesDir, "errors")), nowMs = System::currentTimeMillis, formatTime = ::formatLocalTime, newId = { UUID.randomUUID().toString().take(8) }, lock = JvmLock(),
        )
        errors.catchEverything(Looper.getMainLooper().thread)
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(this)
        platform = AndroidPlatform(this)
        files = StoreFiles(File(filesDir, "notes"), { AndroidConnections(this, it.path) }, thread("writing"), thread("reading"), System::currentTimeMillis)
        opening = scope.async(Dispatchers.IO) { errors.readSystemCrashes(this@NotesApp); files.open() }
    }

    private val making = kotlinx.coroutines.sync.Mutex()
    /**
     * Null when the notes cannot be opened. The error is on the screen then. The screen and the activity ask at the
     * same time, and there must only ever be one model and one sync for the notes.
     */
    suspend fun model(): AppModel? = model ?: making.withLock { model ?: make() }

    private suspend fun make(): AppModel? {
        val opened = try { opening.await() } catch (e: CancellationException) { throw e } catch (e: Exception) { errors.report(e, "The notes could not be opened.", "opening the database", "Nothing was changed or deleted."); return null }
        val cores = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 4)
        val workers = Executors.newFixedThreadPool(cores) { r -> Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "drawing") }.asCoroutineDispatcher()
        val prefs = Prefs(opened.store); val store = HashedFiles(File(filesDir, "files"), Dispatchers.IO); val secrets = withContext(Dispatchers.IO) { androidSecrets(this@NotesApp) }
        val tasks = CoroutineScope(SupervisorJob() + Dispatchers.Default + errors.handler("Something in the background failed.", "running a task"))
        // Development builds can use a pretended OneDrive on the computer they are developed on.
        val fake = File(filesDir, "fake-cloud.txt").takeIf { packageName.endsWith(".dev") && it.exists() }?.readText()?.trim()
        val account = withContext(Dispatchers.IO) { if (fake != null) OneDriveAccount(secrets, { HttpClient(OkHttp) }, Dispatchers.IO, redirectAddress(this@NotesApp), { FakeAccount() }, "$fake/login", "$fake/v1.0/me/drive/special/approot")
            else OneDriveAccount(secrets, { HttpClient(OkHttp) }, Dispatchers.IO, redirectAddress(this@NotesApp), { TabletAccount(this@NotesApp, it) { platform.current } }) }
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        lateinit var m: AppModel
        val audio = TabletAudio(File(filesDir, "recordings")) { errors.report(it, "An interrupted recording could not be packed.", "saving an interrupted recording", "The recording itself is kept.") }
        val updates = BuildConfig.UPDATES.takeIf { it.isNotEmpty() }?.let { url ->
            val installer = ApkInstaller(this, { platform.current }) { files.updateBackup(opened.store, "before-update") }
            Updater(version, BuildConfig.VERSION_CODE, url, { HttpClient(OkHttp) }, File(cacheDir, "updates"), installer, UpdateVerifier.OWN, Dispatchers.IO, tasks, { errors.report(it, "The update could not be downloaded.", "looking for updates", "The app keeps working as before.") }, metered = wifi.metered).also { it.start() }
        }
        val sync = oneDrive(opened.store, store, account, tasks, File(filesDir, "tmp").path, { platform.word.replaceFirstChar { it.uppercase() } }, version, System::currentTimeMillis, { e, doing -> errors.report(e, "The sync stopped unexpectedly.", doing, "Your notes are safe on this device.") }, wifi.metered, ::studyDay, files::temporary) { f -> m.scope.launch { m.fileArrived(f) } }
        val quick = if (!platform.hasQuickSync) null else DirectSync(opened.store, store, secrets, prefs, tasks, true, platform.word.replaceFirstChar { it.uppercase() }, File(filesDir, "tmp").path, { f -> m.scope.launch { m.fileArrived(f) } }, { errors.report(it, "Quick sync stopped.", "syncing directly", "Your notes are safe, and OneDrive syncs as usual.") }, ready = { sync.awaitFirstLook() })
        sync.directly = { quick?.state?.value is QuickState.Connected }
        m = AppModel(Services(opened.store, prefs, errors, platform, platform, System::currentTimeMillis, store,
            PdfBoxTools(Dispatchers.IO, ::fontFile, listOf("NotoSansMath-Regular.ttf", "Roboto-Regular.ttf", "RobotoStatic-Regular.ttf", "NotoSansSymbols-Regular-Subsetted.ttf").map { File("/system/fonts", it) }.filter { it.exists() }, ::asPng), File(filesDir, "tmp").path, FolderCache(File(cacheDir, "previews"), Dispatchers.IO), sync, sync.backups, updates ?: NoUpdates, null, audio, FilePacker(File(filesDir, "tmp"), Dispatchers.IO), quick ?: app.notetaking.application.NoQuickSync, File(filesDir, "notes").path, workers, cores, app.notetaking.data.files.ZipReader(File(filesDir, "tmp"), Dispatchers.IO), packageName.endsWith(".dev"), app.notetaking.data.grading.HaikuGrader({ HttpClient(OkHttp) }, Dispatchers.IO, System::currentTimeMillis, File(filesDir, "fake-haiku.txt").takeIf { packageName.endsWith(".dev") && it.exists() }?.readText()?.trim() ?: app.notetaking.data.grading.HaikuGrader.ADDRESS), secrets), scope)
        model = m
        m.start(); sync.start(); quick?.start(); quick?.inUse(true)
        scope.launch { sync.state.collect { TransferJob.startFor(this@NotesApp, platform.current?.takeIf { a -> a.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) }, it) } }
        opened.recovery?.let { r -> errors.report(IllegalStateException("Damaged database: ${r.cause}. Restored from ${r.backup ?: "nothing"}, rescued ${r.rescued} operations, damaged file kept in ${r.keptIn}"), "The file with your notes was damaged.", "opening the database", "Everything that could be read was brought back. The damaged file was kept.") }
        m.run("The backup could not be made.", "making the daily backup") { delay(5000); files.dailyBackup(opened.store); files.check(opened.store)?.let { errors.report(IllegalStateException("Damaged database: $it"), "The file with your notes is damaged.", "checking the database", "Please close the app and open it again. It then repairs the file with the newest backup and everything that can still be read.") } }
        return m
    }
}
