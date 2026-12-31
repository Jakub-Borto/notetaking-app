package app.notetaking.data.update

import app.notetaking.application.UpdateState
import com.sun.net.httpserver.HttpServer
import io.ktor.client.*
import io.ktor.client.engine.java.*
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.*

/** Pretends to be a version of the app that starts, crashes or hangs. */
object Starter { @JvmStatic fun main(a: Array<String>) { when (a[2]) { "works" -> { Thread.sleep(200); Restart.sayStarted(File(a[0]), a[1]) }; "crashes" -> kotlin.system.exitProcess(3) }; Thread.sleep(20_000) } }

/** Changes between two versions without a pause, until it is killed. */
object Switcher { @JvmStatic fun main(a: Array<String>) { val root = File(a[0]); val v = Versions(root, "Notetaking App"); println("ready"); while (true) for (n in listOf("1.1", "1.0")) { if (n != v.current) File(root, "versions/$n").deleteRecursively(); v.unpack(File(root, "$n.zip"), n); v.use(n); println(n) } } }

class UpdateTest {
    private val folder = Files.createTempDirectory("update").toFile()
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val verifier = UpdateVerifier(Base64.getEncoder().encodeToString(keys.public.encoded))
    private fun sign(b: ByteArray, k: java.security.PrivateKey = keys.private) = Signature.getInstance("SHA256withECDSA").run { initSign(k); update(b); sign() }
    private val pages = HashMap<String, ByteArray>(); private val ranges = ArrayList<String>(); private var cut = false; @Volatile private var silent = ""
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = java.util.concurrent.Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }; createContext("/") { x ->
        if (silent.isNotEmpty() && x.requestURI.path.endsWith(silent)) Thread.sleep(60_000)
        val b = pages[x.requestURI.path]; val r = x.requestHeaders.getFirst("Range"); r?.let(ranges::add); val from = r?.let { Regex("\\d+").find(it)!!.value.toInt() } ?: 0
        if (b == null) x.sendResponseHeaders(404, -1) else { x.sendResponseHeaders(if (from > 0) 206 else 200, (b.size - from).toLong()); if (cut && b.size > 100_000) { cut = false; x.responseBody.write(b, from, (b.size - from) / 2) } else x.responseBody.write(b, from, b.size - from) }; x.close()
    }; start() }
    private val base = "http://127.0.0.1:${server.address.port}/r"
    @AfterTest fun clean() { server.stop(0); folder.deleteRecursively() }

    private class FakeInstaller : Installer { val prepared = ArrayList<String>(); val installed = ArrayList<File>(); var failed = false
        override fun item(info: UpdateInfo) = info.windows; override suspend fun prepare(info: UpdateInfo, file: File) { prepared += info.version }; override fun failedBefore(info: UpdateInfo) = failed; override suspend fun install(info: UpdateInfo, file: File) { installed += file } }
    private val installer = FakeInstaller(); private val errors = ArrayList<Throwable>()
    /** [silenceMs]: short only where a dead connection is tested. A busy computer can be silent for a second too. */
    private val metered = kotlinx.coroutines.flow.MutableStateFlow(false)
    private fun updater(build: Int = 1, silenceMs: Long = 25_000) = Updater("1.0", build, base, { HttpClient(Java) }, File(folder, "down"), installer, verifier, Dispatchers.IO, CoroutineScope(Dispatchers.Default), { errors += it }, silenceMs = silenceMs, metered = metered)
    private fun release(version: String, build: Int, file: ByteArray, key: java.security.PrivateKey = keys.private) {
        File(folder, "x").writeBytes(file); val info = """{"version":"$version","build":$build,"notes":"Better","windows":{"file":"app.zip","size":${file.size},"sha256":"${UpdateVerifier.sha256(File(folder, "x"))}"},"later":1}""".toByteArray()
        pages["/r/latest/download/update.json"] = info; pages["/r/latest/download/update.json.sig"] = sign(info, key); pages["/r/download/v$version/app.zip"] = file
    }

    @Test fun `INST-5 INST-7 a new version is downloaded, verified and offered`() = runBlocking {
        val u = updater(); assertEquals("This is the newest version.", u.checkNow()); val b = Random(1).nextBytes(6_000_000); release("1.1", 2, b); cut = true
        // The connection is lost in the middle. The next check goes on from there.
        // Depending on when the loss is noticed, that is already the same check.
        if (u.checkNow() != "Version 1.1 is ready to install.") assertEquals(UpdateState.None, u.state.value)
        assertEquals("Version 1.1 is ready to install.", u.checkNow()); assertTrue(ranges.any { it != "bytes=0-" }); assertEquals(UpdateState.Ready("1.1", "Better"), u.state.value); assertEquals(listOf("1.1"), installer.prepared)
        u.install(); assertContentEquals(b, installer.installed.single().readBytes()); assertEquals(emptyList(), errors)
        // The same or an older version is never offered.
        assertEquals("This is the newest version.", updater(2).checkNow()); installer.failed = true; assertEquals("This is the newest version.", updater().checkNow())
    }

    @Test fun `DATA3-1 INST-5 a new version waits for Wi-Fi, or for the user`() = runBlocking {
        val u = updater(); release("1.1", 2, Random(4).nextBytes(700_000)); metered.value = true; assertEquals("There is a new version. It waits for Wi-Fi.", u.checkNow()); assertEquals(700_000, u.held.value); assertEquals(UpdateState.None, u.state.value); assertTrue(installer.prepared.isEmpty())
        assertEquals("Version 1.1 is ready to install.", u.downloadAnyway()); assertNull(u.held.value)
        // Downloaded already: nothing has to be asked again. And with Wi-Fi it comes by itself.
        assertEquals("Version 1.1 is ready to install.", u.checkNow()); File(folder, "down").deleteRecursively(); val v = updater(); v.checkNow(); v.start(); metered.value = false; withTimeout(20_000) { while (v.state.value !is UpdateState.Ready) delay(10) }; assertEquals(emptyList(), errors)
    }

    @Test fun `INST-5 SYNC-8 a check on a dead connection ends soon, and the next one works`() = runBlocking {
        val u = updater(silenceMs = 1500); release("1.1", 2, Random(2).nextBytes(300_000)); val start = System.nanoTime()
        for (what in listOf("update.json", "app.zip")) { silent = what; assertTrue("No connection" in u.checkNow(), what) }; assertTrue((System.nanoTime() - start) / 1e9 < 10)
        silent = ""; assertEquals("Version 1.1 is ready to install.", u.checkNow()); assertEquals(emptyList(), errors)
    }

    @Test fun `INST-7 nothing with a wrong signature or a wrong content is installed`() = runBlocking {
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair().private
        release("1.1", 2, ByteArray(1000), other); updater().checkNow(); assertEquals(UpdateState.None, updater().also { it.checkNow() }.state.value); assertTrue("no valid signature" in errors[0].message!!); assertTrue(installer.prepared.isEmpty())
        errors.clear(); release("1.1", 2, ByteArray(1000)); pages["/r/download/v1.1/app.zip"] = ByteArray(1000) { 1 }; val u = updater(); u.checkNow(); assertEquals(UpdateState.None, u.state.value); assertTrue("not what was signed" in errors.single().message!!); assertTrue(installer.prepared.isEmpty()); assertEquals(0, File(folder, "down").listFiles().orEmpty().size)
        // Changed on the disk after the download.
        errors.clear(); release("1.1", 2, ByteArray(1000)); val w = updater(); w.checkNow(); File(folder, "down/app.zip").writeBytes(ByteArray(1000) { 2 }); assertFailsWith<IllegalStateException> { w.install() }; assertTrue(installer.installed.isEmpty())
        server.stop(0); assertTrue("No connection" in w.checkNow()); Unit
    }

    @Test fun `INST-7 the key in the app is a valid one`() { assertNull(UpdateVerifier.OWN.read("{}".toByteArray(), sign("{}".toByteArray()))); assertFailsWith<IllegalArgumentException> { UpdateInfo("../../x", 1) }; assertFailsWith<IllegalArgumentException> { UpdateInfo.Item("../x", 1, "").let { UpdateInfo("1.0", 1, windows = it) } } }

    private fun cfg(v: String) = "[Application]\napp.runtime=\$ROOTDIR\\versions\\$v\\runtime\n"
    private fun version(root: File, v: String) { for (f in listOf("app/a.jar", "runtime/bin/x.dll", "launch.cfg", "info.json")) File(root, "versions/$v/$f").apply { parentFile.mkdirs() }.writeText(when (f) { "launch.cfg" -> cfg(v); "info.json" -> """{"version":"$v","build":1,"schema":1}"""; else -> v }) }
    private fun zip(v: String, vararg more: Pair<String, String>, leave: String = "-"): File { val o = ByteArrayOutputStream(); ZipOutputStream(o).use { z -> for ((n, t) in listOf("Notetaking App/Notetaking App.exe" to "exe", "Notetaking App/versions/$v/app/a.jar" to v, "Notetaking App/versions/$v/runtime/bin/x.dll" to v, "Notetaking App/versions/$v/launch.cfg" to cfg(v), "Notetaking App/versions/$v/info.json" to """{"version":"$v","build":2,"schema":1}""") + more) if (leave !in n) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()) } }; return File(folder, "$v.zip").apply { writeBytes(o.toByteArray()) } }
    private fun installed(): Pair<File, Versions> { val root = File(folder, "App"); version(root, "1.0"); File(root, "app").mkdirs(); File(root, "app/Notetaking App.cfg").writeText(cfg("1.0")); File(root, "data/notes").mkdirs(); File(root, "data/notes/notes.db").writeText("my notes"); return root to Versions(root, "Notetaking App") }

    @Test fun `INST-6 a version is unpacked next to the old one and switched in one step`() {
        val (root, v) = installed(); assertEquals("1.0", v.current); v.unpack(zip("1.1"), "1.1"); assertEquals("1.0", v.current); v.use("1.1"); assertEquals("1.1", v.current); assertEquals("1.0", v.previous)
        version(root, "0.9"); v.tidy(); assertEquals(setOf("1.0", "1.1"), File(root, "versions").list()!!.toSet()); assertEquals("my notes", File(root, "data/notes/notes.db").readText())
        // Not complete, or trying to leave its folder.
        assertFailsWith<IllegalStateException> { v.unpack(zip("1.2", leave = "runtime"), "1.2") }; assertFailsWith<IllegalArgumentException> { v.unpack(zip("1.3", "Notetaking App/versions/1.3/../../data/notes/notes.db" to "evil"), "1.3") }; assertFailsWith<IllegalStateException> { v.use("1.3") }
        assertEquals("1.1", v.current); assertEquals("my notes", File(root, "data/notes/notes.db").readText())
    }

    @Test fun `INST-6 killing the app during an update always leaves a complete version`() {
        val (root, _) = installed(); for (n in listOf("1.0", "1.1")) zip(n).copyTo(File(root, "$n.zip")); val rnd = Random(1)
        repeat(12 * System.getProperty("stress", "1").toInt()) {
            val p = ProcessBuilder(File(System.getProperty("java.home"), "bin/java").path, "-XX:TieredStopAtLevel=1", "-cp", System.getProperty("java.class.path"), "app.notetaking.data.update.Switcher", root.path).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            val r = p.inputStream.bufferedReader(); assertEquals("ready", r.readLine()); assertNotNull(r.readLine()); val t = kotlin.concurrent.thread { r.forEachLine { } }; Thread.sleep(rnd.nextLong(0, 120)); assertTrue(p.isAlive); p.destroyForcibly().waitFor(); t.join()
            val v = Versions(root, "Notetaking App"); val now = assertNotNull(v.current); assertTrue(v.isComplete(now), "Version $now is not complete"); assertEquals(now, File(root, "versions/$now/app/a.jar").readText()); assertEquals("my notes", File(root, "data/notes/notes.db").readText())
        }
    }

    private fun start(data: File, version: String, how: String): Process = ProcessBuilder(File(System.getProperty("java.home"), "bin/java").path, "-cp", System.getProperty("java.class.path"), "app.notetaking.data.update.Starter", data.path, version, how).start()

    @Test fun `INST-6 when the new version does not start, the old one comes back`() {
        val (root, v) = installed(); val data = File(root, "data"); v.unpack(zip("1.1"), "1.1")
        for (how in listOf("crashes", "hangs")) { var back = false; val started = ArrayList<String>()
            assertFalse(Restart(v, data, "1.1", 2500) { started += v.current!!; start(data, "1.1", how) }.run { back = true }); assertEquals("1.0", v.current); assertTrue(back); assertEquals(listOf("1.1", "1.0"), started) }
        assertEquals("1.1", Restart.justFailed(data)); assertNull(Restart.justFailed(data))
        val i = WindowsInstaller(v, data, 1, {}, {}); assertTrue(i.failedBefore(UpdateInfo("1.1", 2))); assertFalse(i.failedBefore(UpdateInfo("1.2", 3)))
        lateinit var p: Process; assertTrue(Restart(v, data, "1.1", 20_000) { start(data, "1.1", "works").also { p = it } }.run { fail() }); assertEquals("1.1", v.current); p.destroyForcibly()
        // Going back is possible until the format of the database changes.
        assertEquals("1.0", i.previous); assertNull(WindowsInstaller(v, data, 2, {}, {}).previous)
    }
}
