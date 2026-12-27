package app.notetaking.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import app.notetaking.application.Prefs
import app.notetaking.application.errors.APP_NAME
import app.notetaking.application.errors.AppInfo
import app.notetaking.application.errors.ErrorCenter
import app.notetaking.data.files.*
import app.notetaking.data.pdf.PdfBoxTools
import app.notetaking.data.storage.JdbcConnections
import app.notetaking.data.storage.StoreFiles
import app.notetaking.ui.screens.App
import app.notetaking.ui.screens.AppModel
import app.notetaking.ui.screens.Services
import app.notetaking.ui.screens.asPng
import app.notetaking.ui.screens.fontFile
import kotlinx.coroutines.*
import java.awt.Dimension
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.system.exitProcess

/** One background thread with a name that says what it does. */
fun thread(name: String, priority: Int = Thread.NORM_PRIORITY) = Executors.newSingleThreadExecutor { r -> Thread(r, name).apply { isDaemon = true; this.priority = priority } }.asCoroutineDispatcher()

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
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

    val files = StoreFiles(File(folders.data, "notes"), ::JdbcConnections, thread("writing"), thread("reading"), System::currentTimeMillis)
    val opened = try { runBlocking(Dispatchers.IO) { files.open() } } catch (e: Exception) { errors.report(e, "The notes could not be opened.", "opening the database", "Nothing was changed or deleted."); null }

    application(exitProcessOnExit = true) {
        val scope = rememberCoroutineScope()
        val state = rememberWindowState(size = DpSize(1280.dp, 800.dp), position = WindowPosition(androidx.compose.ui.Alignment.Center))
        val windowErrors = WindowExceptionHandlerFactory { WindowExceptionHandler { e -> errors.report(e, "Something in the window failed.", "using the window") } }
        androidx.compose.runtime.CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides windowErrors) {
            if (opened == null) { ErrorOnlyWindow(errors, ::exitApplication); return@CompositionLocalProvider }
            val platform = remember { DesktopPlatform(folders) }
            val model = remember {
                val cores = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6)
                val workers = Executors.newFixedThreadPool(cores) { r -> Thread(r, "drawing").apply { isDaemon = true; priority = 3 } }.asCoroutineDispatcher()
                AppModel(Services(opened.store, Prefs(opened.store), errors, platform, platform, System::currentTimeMillis, HashedFiles(File(folders.data, "files"), Dispatchers.IO),
                    PdfBoxTools(Dispatchers.IO, ::fontFile, listOf("segoeui.ttf", "seguisym.ttf").map { File(System.getenv("WINDIR") ?: "C:/Windows", "Fonts/$it") }.filter { it.exists() }, ::asPng), folders.tmp.path, FolderCache(File(folders.data, "cache"), Dispatchers.IO), workers = workers, workerCount = cores), CoroutineScope(scope.coroutineContext + SupervisorJob() + errors.handler("Something in the background failed.", "running a task")))
            }
            fun close() { model.run("The notes could not be saved before closing.", "closing the app") { if (model.saveEverything()) { model.close(); opened.store.close(); exitApplication() } } }
            Window(::close, state, title = APP_NAME, icon = null) {
                window.minimumSize = Dimension(560, 480)
                platform.window = window
                LaunchedEffect(Unit) {
                    single.onWake { window.toFront(); window.requestFocus() }
                    model.start()
                    opened.recovery?.let { r -> errors.report(IllegalStateException("Damaged database: ${r.cause}. Restored from ${r.backup ?: "nothing"}, rescued ${r.rescued} operations, damaged file kept in ${r.keptIn}"), "The file with your notes was damaged.", "opening the database", "Everything that could be read was brought back${if (r.backup != null) " from the last backup and from the damaged file" else ""}. The damaged file was kept.") }
                    model.run("The backup could not be made.", "making the daily backup") { files.dailyBackup(opened.store) }
                    model.run("The check of the database could not run.", "checking the database") { opened.store.findDamage()?.let { throw IllegalStateException("Damaged database: $it") } }
                }
                App(model)
            }
        }
    }
}
