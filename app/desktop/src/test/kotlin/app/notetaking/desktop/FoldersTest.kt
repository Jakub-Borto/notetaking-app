package app.notetaking.desktop

import java.io.File
import java.nio.file.Files
import kotlin.test.*

class FoldersTest {
    @Test fun `INST-2 a folder that OneDrive syncs is recognized`() {
        val home = Files.createTempDirectory("home").toFile(); val cloud = File(home, "Cloud"); val env = mapOf("OneDrive" to cloud.path, "OneDriveConsumer" to "")
        assertNotNull(Folders(File(cloud, "Notes/data")).inOneDrive(env)); assertNotNull(Folders(File(home, "OneDrive - Work/Notes/data")).inOneDrive(emptyMap()))
        assertNull(Folders(File(home, "Notes/data")).inOneDrive(env)); assertNull(Folders(File(home, "Cloudy/data")).inOneDrive(env)); home.deleteRecursively()
    }

    @Test fun `INST-1 only one instance runs, and the second one wakes the first`() {
        val data = Files.createTempDirectory("one").toFile(); val a = OneInstance(data); assertTrue(a.acquire()); val woken = java.util.concurrent.CountDownLatch(1); a.onWake { woken.countDown() }
        val b = OneInstance(data); assertFalse(b.acquire()); b.wakeOther(); assertTrue(woken.await(5, java.util.concurrent.TimeUnit.SECONDS)); a.release(); assertTrue(b.acquire()); b.release(); data.deleteRecursively()
    }

    @Test fun `INST-1 the library for formulas stays in the app's folder`() {
        // With its own package in the app, RaTeX would unpack it into the user's profile.
        assertEquals(null, Folders::class.java.classLoader.getResource("META-INF/ratex/native/windows-x86-64/ratex_ffi.dll")); assertTrue(Folders::class.java.getResource("/native/ratex_ffi.dll") != null)
        val before = listOf("java.io.tmpdir", "org.sqlite.tmpdir", "skiko.data.path", "jna.tmpdir", "java.util.prefs.userRoot", "jna.library.path").associateWith { System.getProperty(it) }; val home = java.nio.file.Files.createTempDirectory("app").toFile()
        try { val data = java.io.File(home, "data"); Folders(data).useForEverything(); val dll = java.io.File(data, "native/formulas/ratex_ffi.dll"); assertTrue(dll.length() > 1_000_000); assertEquals(dll.parentFile.path, System.getProperty("jna.library.path")); val made = dll.lastModified(); Folders(data).useForEverything(); assertEquals(made, dll.lastModified(), "Only once") }
        finally { for ((k, v) in before) if (v == null) System.clearProperty(k) else System.setProperty(k, v); home.deleteRecursively() }
    }

    @Test fun `AI-3 a zip in Downloads never replaces one that is there`() {
        val d = java.nio.file.Files.createTempDirectory("downloads").toFile(); try {
            assertEquals("Lecture 9.zip", freeName(d, "Lecture 9.zip").name); java.io.File(d, "Lecture 9.zip").writeText("old"); assertEquals("Lecture 9 (2).zip", freeName(d, "Lecture 9.zip").name); java.io.File(d, "Lecture 9 (2).zip").writeText("old"); assertEquals("Lecture 9 (3).zip", freeName(d, "Lecture 9.zip").name)
        } finally { d.deleteRecursively() }
    }
}
