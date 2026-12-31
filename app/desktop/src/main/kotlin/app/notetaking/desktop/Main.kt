package app.notetaking.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import app.notetaking.application.NoUpdates
import app.notetaking.application.Prefs
import app.notetaking.application.QuickState
import app.notetaking.application.errors.APP_NAME
import app.notetaking.application.errors.AppInfo
import app.notetaking.application.errors.ErrorCenter
import app.notetaking.data.files.*
import app.notetaking.data.onedrive.*
import app.notetaking.data.pdf.PdfBoxTools
import app.notetaking.data.quicksync.DirectSync
import app.notetaking.data.recording.LaptopAudio
import app.notetaking.data.secrets.windowsSecrets
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.data.storage.StoreFiles
import app.notetaking.data.storage.db.NotesDb
import app.notetaking.data.update.*
import app.notetaking.data.update.Updater
import app.notetaking.ui.screens.App
import app.notetaking.ui.screens.AppModel
import app.notetaking.ui.screens.studyDay
import app.notetaking.ui.screens.Services
import app.notetaking.ui.screens.asPng
import app.notetaking.ui.screens.fontFile
import app.notetaking.ui.screens.mayClose
import app.notetaking.ui.screens.updateFailedDialog
import io.ktor.client.*
import io.ktor.client.engine.java.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.awt.Dimension
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.system.exitProcess

/** One background thread with a name that says what it does. */
fun thread(name: String, priority: Int = Thread.NORM_PRIORITY) = Executors.newSingleThreadExecutor { r -> Thread(r, name).apply { isDaemon = true; this.priority = priority } }.asCoroutineDispatcher()

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    StartTimes.mark("Java is running")
    val folders = Folders.find()
    // Libraries unpack their native parts. All of it stays inside the app's folder.
    folders.useForEverything()
    val single = OneInstance(folders.data)
    if (!single.acquire()) { single.wakeOther(); exitProcess(0) }

    val errors = ErrorCenter(
        AppInfo(System.getProperty("app.version", "dev"), System.getProperty("app.build", "0"), "${System.getProperty("os.name")} ${System.getProperty("os.version")}", System.getenv("PROCESSOR_IDENTIFIER")?.let { "PC, ${Runtime.getRuntime().availableProcessors()} cores" } ?: "PC"),
        FileReportStore(File(folders.data, "errors")), nowMs = System::currentTimeMillis, formatTime = ::formatLocalTime, newId = { UUID.randomUUID().toString().take(8) }, lock = JvmLock(),
    )
    errors.catchEverything(null)
    readNativeCrashes(folders.logs, errors)

    StartTimes.mark("only instance")
    // The parts of Java that draw take a while to load. That happens while the notes are being opened.
    kotlin.concurrent.thread(isDaemon = true, name = "warm up") { java.awt.Toolkit.getDefaultToolkit(); java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice; org.jetbrains.skia.Paint().close() }
    val files = StoreFiles(File(folders.data, "notes"), ::JdbcConnections, thread("writing"), thread("reading"), System::currentTimeMillis)
    val opened = try { runBlocking(Dispatchers.IO) { files.open() } } catch (e: Exception) { errors.report(e, "The notes could not be opened.", "opening the database", "Nothing was changed or deleted."); null }

    StartTimes.mark("notes are open")
    application(exitProcessOnExit = true) {
        val scope = rememberCoroutineScope()
        val state = rememberWindowState(size = DpSize(1280.dp, 800.dp), position = WindowPosition(androidx.compose.ui.Alignment.Center))
        val icon = remember { androidx.compose.ui.graphics.painter.BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(Restart::class.java.getResourceAsStream("/icon.png")!!.readBytes()).toComposeImageBitmap()) }
        val windowErrors = WindowExceptionHandlerFactory { WindowExceptionHandler { e -> errors.report(e, "Something in the window failed.", "using the window") } }
        androidx.compose.runtime.CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides windowErrors) {
            if (opened == null) { ErrorOnlyWindow(errors, ::exitApplication); return@CompositionLocalProvider }
            val platform = remember { DesktopPlatform(folders) }
            var restart by remember { mutableStateOf<Restart?>(null) }
            val tasks = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default + errors.handler("Something in the background failed.", "running a task")) }
            val model = remember {
                val cores = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6)
                val workers = Executors.newFixedThreadPool(cores) { r -> Thread(r, "drawing").apply { isDaemon = true; priority = 3 } }.asCoroutineDispatcher()
                val prefs = Prefs(opened.store); val store = HashedFiles(File(folders.data, "files"), Dispatchers.IO); val secrets = windowsSecrets(File(folders.data, "secrets"))
                // Development builds can use a pretended OneDrive on this computer.
                val fake = System.getenv("NOTES_FAKE_CLOUD")?.takeIf { System.getProperty("app.release") != "true" }
                val newClient = { HttpClient(Java) { if (fake != null) engine { protocolVersion = java.net.http.HttpClient.Version.HTTP_1_1 } } }
                val account = if (fake != null) OneDriveAccount(secrets, newClient, Dispatchers.IO, null, { FakeAccount() }, "$fake/login", "$fake/v1.0/me/drive/special/approot")
                    else OneDriveAccount(secrets, newClient, Dispatchers.IO, null, { id -> LaptopAccount(id, secrets) { java.awt.Desktop.getDesktop().browse(it.toURI()) } })
                lateinit var model: AppModel
                val version = System.getProperty("app.version", "dev")
                val updates = folders.versions?.let { v -> System.getProperty("app.updates")?.takeIf { it.isNotEmpty() }?.let { url ->
                    val installer = WindowsInstaller(v, folders.data, NotesDb.Schema.version.toInt(), { files.updateBackup(opened.store, "before-update") }) { restart = it }
                    Updater(version, System.getProperty("app.build", "0").toInt(), url, newClient, File(folders.data, "updates"), installer, UpdateVerifier.OWN, Dispatchers.IO, tasks, { errors.report(it, "The update could not be downloaded.", "looking for updates", "The app keeps working as before.") }).also { it.start() }
                } }
                val sync = oneDrive(opened.store, store, account, tasks, folders.tmp.path, { "Laptop" }, version, System::currentTimeMillis, { e, doing -> errors.report(e, "The sync stopped unexpectedly.", doing, "Your notes are safe on this device.") }, day = ::studyDay, temporary = files::temporary) { f -> model.scope.launch { model.fileArrived(f) } }
                val quick = DirectSync(opened.store, store, secrets, prefs, tasks, false, "Laptop", folders.tmp.path, { f -> model.scope.launch { model.fileArrived(f) } }, { errors.report(it, "Quick sync stopped.", "syncing directly", "Your notes are safe, and OneDrive syncs as usual.") }, ready = { sync.awaitFirstLook() })
                sync.directly = { quick.state.value is QuickState.Connected }
                model = AppModel(Services(opened.store, prefs, errors, platform, platform, System::currentTimeMillis, store,
                    PdfBoxTools(Dispatchers.IO, ::fontFile, listOf("segoeui.ttf", "seguisym.ttf").map { File(System.getenv("WINDIR") ?: "C:/Windows", "Fonts/$it") }.filter { it.exists() }, ::asPng), folders.tmp.path, FolderCache(File(folders.data, "cache"), Dispatchers.IO), sync, sync.backups, updates ?: NoUpdates, folders.inOneDrive(), LaptopAudio(folders.tmp), FilePacker(folders.tmp, Dispatchers.IO), quick, File(folders.data, "notes").path, workers, cores, app.notetaking.data.files.ZipReader(folders.tmp, Dispatchers.IO), System.getProperty("app.release") != "true", app.notetaking.data.grading.HaikuGrader(newClient, Dispatchers.IO, System::currentTimeMillis, System.getenv("NOTES_FAKE_HAIKU")?.takeIf { System.getProperty("app.release") != "true" } ?: app.notetaking.data.grading.HaikuGrader.ADDRESS), secrets), CoroutineScope(scope.coroutineContext + SupervisorJob() + errors.handler("Something in the background failed.", "running a task")))
                sync.start(); quick.start(); quick.inUse(true)
                if (fake != null && !account.isConnected.value) tasks.launch { account.setClientId("11111111-2222-3333-4444-555555555555"); account.signIn() }
                model
            }
            /** Nothing may use the database any more when it is closed. */
            suspend fun closeNotes() { model.finish(); withTimeoutOrNull(10_000) { tasks.coroutineContext.job.cancelAndJoin() }; opened.store.close() }
            var visible by remember { mutableStateOf(!QuickStart.isTraining) }; var closing by remember { mutableStateOf<Job?>(null) }
            fun close() { closing = model.run("The notes could not be saved before closing.", "closing the app") { if (model.saveEverything()) {
                // The window is gone at once, and the last changes still get a few seconds to reach OneDrive.
                visible = false; withTimeoutOrNull(15_000) { model.s.sync.leaving() }
                closeNotes(); exitApplication()
            } } }
            restart?.let { r ->
                // This version closes the notes, starts the other one and stays until that one really works.
                LaunchedEffect(r) {
                    closeNotes(); single.release()
                    withContext(Dispatchers.IO) { r.run(files::undoMigration) }; exitApplication()
                }
                RestartWindow(r.version); return@CompositionLocalProvider
            }
            Window({ if (mayClose(model, ::close)) close() }, state, visible, title = APP_NAME, icon = icon) {
                window.minimumSize = Dimension(560, 480); remember { StartTimes.mark("window is there") }
                platform.window = window
                DisposableEffect(Unit) { val l = object : java.awt.event.WindowAdapter() { override fun windowActivated(e: java.awt.event.WindowEvent) = model.cameBack(); override fun windowDeactivated(e: java.awt.event.WindowEvent) = model.wentAway() }; window.addWindowListener(l); onDispose { window.removeWindowListener(l) } }
                LaunchedEffect(Unit) {
                    single.onWake { closing?.cancel(); visible = true; window.toFront(); window.requestFocus() }
                    model.start()
                    launch { snapshotFlow { model.ready }.first { it }; if (QuickStart.isTraining) { QuickStart.draw(model); close(); return@launch }; withFrameNanos {}; StartTimes.mark("Home can be used"); withContext(Dispatchers.IO) { StartTimes.write(File(folders.logs, "start-times.txt")); Restart.sayStarted(folders.data, System.getProperty("app.version", "dev")); Restart.justFailed(folders.data) }?.let { v -> if (v != System.getProperty("app.version")) updateFailedDialog(model, v) }; delay(60_000); withContext(Dispatchers.IO) { folders.versions?.tidy(); QuickStart.prepare(folders.data, System.getProperty("app.version", "dev")) } }
                    opened.recovery?.let { r -> errors.report(IllegalStateException("Damaged database: ${r.cause}. Restored from ${r.backup ?: "nothing"}, rescued ${r.rescued} operations, damaged file kept in ${r.keptIn}"), "The file with your notes was damaged.", "opening the database", "Everything that could be read was brought back${if (r.backup != null) " from the last backup and from the damaged file" else ""}. The damaged file was kept.") }
                    model.run("The backup could not be made.", "making the daily backup") { files.dailyBackup(opened.store) }
                    model.run("The check of the database could not run.", "checking the database") { files.check(opened.store)?.let { errors.report(IllegalStateException("Damaged database: $it"), "The file with your notes is damaged.", "checking the database", "Please close the app and open it again. It then repairs the file with the newest backup and everything that can still be read.") } }
                }
                App(model)
            }
        }
    }
}
