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
}
