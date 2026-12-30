package app.notetaking.desktop

import app.notetaking.application.errors.ErrorCenter
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.io.RandomAccessFile
import kotlin.concurrent.thread

/** Where everything is. Nothing is ever written outside [data] (INST-1). */
class Folders(val data: File) {
    val tmp = File(data, "tmp"); val logs = File(data, "logs")

    fun useForEverything() {
        tmp.mkdirs(); logs.mkdirs()
        // What an earlier run left behind.
        tmp.listFiles()?.forEach { it.deleteRecursively() }
        System.setProperty("java.io.tmpdir", tmp.path)
        System.setProperty("org.sqlite.tmpdir", tmp.path)
        System.setProperty("skiko.data.path", File(data, "native").path)
        System.setProperty("jna.tmpdir", tmp.path)
        System.setProperty("jna.library.path", formulaLibrary().path)
        System.setProperty("java.util.prefs.userRoot", tmp.path)
    }

    /** Where the native part of the formulas is. Without this, its library would put it into the user's profile. */
    private fun formulaLibrary(): File {
        val folder = File(data, "native/formulas"); val file = File(folder, "ratex_ffi.dll"); val given = Folders::class.java.getResource("/native/ratex_ffi.dll") ?: return folder
        // Another size: it came with another version.
        val size = given.openConnection().run { useCaches = false; contentLengthLong.also { getInputStream().close() } }
        if (file.length() != size) { folder.mkdirs(); val part = File(folder, "ratex_ffi.part"); given.openStream().use { i -> part.outputStream().use { i.copyTo(it) } }; java.nio.file.Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
        return folder
    }

    private val root = data.parentFile
    /** Null for development builds that are not a finished app folder. */
    val versions: app.notetaking.data.update.Versions? = System.getProperty("jpackage.app-path")?.let { app.notetaking.data.update.Versions(root, File(it).name.removeSuffix(".exe")) }?.takeIf { it.current != null }

    /** The folder, when OneDrive syncs it (INST-2). */
    fun inOneDrive(env: Map<String, String> = System.getenv()): String? {
        val clouds = listOf("OneDrive", "OneDriveConsumer", "OneDriveCommercial").mapNotNull(env::get).filter { it.isNotBlank() }.map { File(it).absoluteFile.toPath().normalize() }; val at = root.absoluteFile.toPath().normalize()
        return root.path.takeIf { clouds.any(at::startsWith) || at.any { p -> p.toString().startsWith("OneDrive", true) } }
    }

    companion object {
        /**
         * The finished app starts from `<folder>/Notetaking App.exe` and keeps `data` next to it.
         * During development, data goes into the build folder.
         */
        fun find(): Folders {
            System.getProperty("app.data")?.let { return Folders(File(it).absoluteFile) }
            val exe = System.getProperty("jpackage.app-path")
            return Folders(if (exe != null) File(File(exe).absoluteFile.parentFile, "data") else File("build/dev-data").absoluteFile)
        }
    }
}

/** Only one window per data folder: two programs must never write to the same notes. */
class OneInstance(folder: File) {
    private val file = File(folder.apply { mkdirs() }, "running")
    private var lock: FileLock? = null
    private val port = File(folder, "running.port")

    /** Before another version starts. */
    fun release() { lock?.let { it.release(); it.acquiredBy().close() }; lock = null }
    fun acquire(): Boolean { lock = try { RandomAccessFile(file, "rw").channel.tryLock() } catch (e: OverlappingFileLockException) { null }; return lock != null }

    /** The second start only brings the first window to the front. */
    fun onWake(show: () -> Unit) {
        val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress()); port.writeText(server.localPort.toString())
        thread(isDaemon = true, name = "second start") { while (true) { server.accept().close(); java.awt.EventQueue.invokeLater(show) } }
    }
    fun wakeOther() { val p = port.takeIf { it.exists() }?.readText()?.toIntOrNull() ?: return; try { Socket(InetAddress.getLoopbackAddress(), p).close() } catch (e: java.io.IOException) { System.err.println("The running app did not answer: $e") } }
}

/** Java writes a file when native code crashes. The next start shows it (ERR-4). */
fun readNativeCrashes(logs: File, errors: ErrorCenter) {
    for (f in logs.listFiles { f -> f.name.startsWith("hs_err") && f.name.endsWith(".log") }.orEmpty()) {
        errors.systemCrash("The app stopped working because of an error in native code.", f.useLines { l -> l.take(120).joinToString("\n") }, f.lastModified())
        f.renameTo(File(logs, "seen-" + f.name))
    }
}
