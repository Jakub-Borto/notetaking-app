package app.notetaking.data.update

import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

/**
 * The versions of the app on Windows:
 *
 * ```
 * Notetaking App.exe
 * app/Notetaking App.cfg            says which version the .exe starts
 * versions/1.2.3/app  runtime  launch.cfg  info.json
 * data/                             never touched by an update (INST-6)
 * ```
 *
 * Changing the version replaces one small file in one step, so an interruption leaves either the old or the new one.
 */
class Versions(private val root: File, private val name: String) {
    val exe = File(root, "$name.exe")
    private val cfg = File(root, "app/$name.cfg"); private val before = File(root, "app/previous.txt")
    private fun folder(v: String) = File(root, "versions/$v")

    /** The version that the .exe starts. Null when this is not a finished app folder. */
    val current: String? get() = cfg.takeIf { it.exists() }?.useLines { l -> l.firstNotNullOfOrNull { Regex("app\\.runtime=\\\$ROOTDIR\\\\versions\\\\([0-9.]+)\\\\runtime").matchEntire(it.trim())?.groupValues?.get(1) } }
    /** The one to go back to. */
    val previous: String? get() = before.takeIf { it.exists() }?.readText()?.trim()?.takeIf { it != current && isComplete(it) }
    fun info(v: String): UpdateInfo? = File(folder(v), "info.json").takeIf { it.exists() }?.let { Json { ignoreUnknownKeys = true }.decodeFromString(UpdateInfo.serializer(), it.readText()) }
    fun isComplete(v: String) = File(folder(v), "launch.cfg").exists() && File(folder(v), "app").isDirectory && File(folder(v), "runtime/bin").isDirectory

    /** Takes one version out of a downloaded folder. It counts only when everything is there. */
    fun unpack(zip: File, v: String) {
        if (isComplete(v)) return
        val part = File(root, "versions/$v.part"); part.deleteRecursively(); part.mkdirs(); val home = part.canonicalFile.toPath()
        ZipFile(zip).use { z ->
            val mark = "versions/$v/"
            for (e in z.entries()) {
                val at = e.name.replace('\\', '/').indexOf(mark); if (at < 0 || e.isDirectory) continue
                val to = File(part, e.name.substring(at + mark.length)); require(to.canonicalFile.toPath().startsWith(home)) { "The update contains a wrong path" }
                to.parentFile.mkdirs(); z.getInputStream(e).use { i -> to.outputStream().use { i.copyTo(it) } }
            }
        }
        check(File(part, "launch.cfg").exists() && File(part, "app").isDirectory && File(part, "runtime/bin").isDirectory) { "The update for version $v is not complete" }
        folder(v).deleteRecursively(); Files.move(part.toPath(), folder(v).toPath())
    }

    /** From now on the .exe starts this version. */
    fun use(v: String) {
        check(isComplete(v)) { "Version $v is not complete" }
        val old = current; if (old != null && old != v) replace(before, old.toByteArray())
        replace(cfg, File(folder(v), "launch.cfg").readBytes())
    }
    private fun replace(f: File, b: ByteArray) { val part = File(f.path + ".part"); part.outputStream().use { it.write(b); it.fd.sync() }; Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }

    /** Only the current and the previous version stay. */
    fun tidy() { val keep = setOfNotNull(current, previous); if (current == null) return; File(root, "versions").listFiles()?.forEach { if (it.name !in keep) { it.walk().forEach { f -> f.setWritable(true) }; it.deleteRecursively() } } }
}

/** Starts another version and makes sure that it really works. */
class WindowsInstaller(private val versions: Versions, private val data: File, private val schema: Int, private val prepareRestart: suspend () -> Unit, private val restart: (Restart) -> Unit) : Installer {
    private val failed = File(data, "updates-failed.txt")
    override fun item(info: UpdateInfo) = info.windows
    override suspend fun prepare(info: UpdateInfo, file: File) { versions.unpack(file, info.version) }
    override fun failedBefore(info: UpdateInfo) = failed.exists() && info.version in failed.readLines()
    override suspend fun install(info: UpdateInfo, file: File) { versions.unpack(file, info.version); prepareRestart(); restart(Restart(versions, data, info.version)) }
    /** An older version cannot read a newer database, so it is only offered while the format is the same. */
    override val previous: String? get() = versions.previous?.takeIf { (versions.info(it)?.schema ?: 0) >= schema }
    override suspend fun goBack() { val v = previous ?: throw IllegalStateException("There is no previous version"); prepareRestart(); failed.appendText("${versions.current}\n"); restart(Restart(versions, data, v)) }
}

/**
 * Runs in the old version after it has closed the notes. If the new version does not say within [limitMs] that its
 * first screen is there, it is ended and the old version starts again (INST-6).
 */
class Restart(private val versions: Versions, private val data: File, val version: String, private val limitMs: Long = 90_000, private val launch: () -> Process = { ProcessBuilder(versions.exe.path).directory(versions.exe.parentFile).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }) {
    /** True when the new version runs. [putBack] repairs what the new version may have changed before it failed. */
    fun run(putBack: () -> Unit): Boolean {
        val old = versions.current!!; val sign = started(data); sign.delete()
        versions.use(version)
        val p = try { launch() } catch (e: java.io.IOException) { null }
        val end = System.nanoTime() + limitMs * 1_000_000
        while (p != null && System.nanoTime() < end) {
            if (sign.exists() && sign.readText() == version) return true
            if (!p.isAlive) break
            Thread.sleep(100)
        }
        p?.let { it.descendants().forEach { c -> c.destroyForcibly() }; it.destroyForcibly().waitFor() }
        putBack()
        versions.use(old); File(data, "updates-failed.txt").appendText("$version\n"); launch()
        return false
    }

    companion object {
        private fun started(data: File) = File(data, "tmp-started.txt")
        /** Called by every version when its first screen is there. */
        fun sayStarted(data: File, version: String) { started(data).writeText(version) }
        /** The version that failed just now, once. */
        fun justFailed(data: File): String? { val seen = File(data, "updates-failed-shown.txt"); val all = File(data, "updates-failed.txt").takeIf { it.exists() }?.readLines().orEmpty(); val n = seen.takeIf { it.exists() }?.readText()?.toIntOrNull() ?: 0; if (all.size <= n) return null; seen.writeText("${all.size}"); return all.last() }
    }
}
