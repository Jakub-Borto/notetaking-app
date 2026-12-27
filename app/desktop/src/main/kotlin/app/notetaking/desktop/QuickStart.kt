package app.notetaking.desktop

import app.notetaking.ui.screens.App
import app.notetaking.ui.screens.AppModel
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Java can keep the classes of a program ready in a file, which halves the time to start. Making that file is slow, so
 * it happens once per version, in a second process without a window, while the app is already being used.
 */
object QuickStart {
    /** This process only exists to make the file. */
    val isTraining = System.getProperty("app.train") != null
    private fun file(data: File, version: String) = File(data, "start-$version.jsa")

    /** The classes for drawing are only loaded by drawing. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    suspend fun draw(m: AppModel) {
        kotlinx.coroutines.delay(1000); m.dialog = null
        val scene = androidx.compose.ui.ImageComposeScene(1280, 800) { App(m) }
        try { for (i in 0 until 12) { scene.render(i * 50_000_000L); kotlinx.coroutines.delay(60) } } finally { scene.close() }
    }

    /** Blocks until the file is there. Does nothing when it already is, or when this is not a finished app folder. */
    fun prepare(data: File, version: String) {
        val done = file(data, version); val java = File(System.getProperty("java.home"), "bin/java.exe"); if (done.exists() || !java.exists() || System.getProperty("jpackage.app-path") == null) return
        data.listFiles { f -> f.name.startsWith("start-") && f.name.contains(".jsa") }.orEmpty().forEach { it.setWritable(true); it.delete() }
        val part = File(done.path + ".part"); val home = File(data, "tmp/train").apply { deleteRecursively(); mkdirs() }
        // The same settings as in the start file, or Java would not accept what is stored.
        val p = ProcessBuilder(java.path, "-XX:ArchiveClassesAtExit=${part.path}", "-Xmx1g", "-XX:+UseZGC", "-XX:-UsePerfData", "-Dapp.train=1", "-Dapp.data=${home.path}", "-Dskiko.library.path=${System.getProperty("skiko.library.path")}", "-Dcompose.application.configure.swing.globals=true", "-cp", System.getProperty("java.class.path"), "app.notetaking.desktop.MainKt")
            .directory(home).redirectErrorStream(true).redirectOutput(File(data, "logs/quick-start.txt")).start()
        if (!p.waitFor(3, TimeUnit.MINUTES)) p.destroyForcibly().waitFor()
        // Only a bonus: when it did not work, the app starts a little slower, and the log says why.
        if (p.exitValue() == 0 && part.exists()) { part.setWritable(true); part.renameTo(done) }
        home.deleteRecursively()
    }
}
