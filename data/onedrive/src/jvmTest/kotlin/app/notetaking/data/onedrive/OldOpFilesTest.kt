package app.notetaking.data.onedrive

import app.notetaking.testkit.RandomUser
import app.notetaking.testkit.SimDevice
import java.io.File
import kotlin.random.Random
import kotlin.test.*

/** Operation files stay in OneDrive for a long time. Files of earlier versions, in `resources/format-<n>`, must stay readable. */
class OldOpFilesTest {
    private val resources = File(System.getProperty("repo.root"), "data/onedrive/src/jvmTest/resources")

    @Test fun `SYNC-1 operation files of every earlier version can be read`() {
        System.getenv("WRITE_FORMAT")?.let { n -> val dir = File(resources, "format-$n"); check(!File(dir, "ops.bin").exists()) { "Old formats are never written again" }; dir.mkdirs(); var now = 1_800_000_000_000; val d = SimDevice("d0", { now }); val u = RandomUser(d, Random(20261227)); repeat(200) { now += 900; if (it % 4 == 0) u.outside() else u.inside() }; File(dir, "ops.bin").writeBytes(OpFiles.pack(d.made)); File(dir, "picture.txt").writeText(d.picture()) }
        val formats = resources.listFiles()!!.filter { it.name.startsWith("format-") }; assertTrue(formats.isNotEmpty())
        for (f in formats) { val ops = assertNotNull(OpFiles.unpack(File(f, "ops.bin").readBytes())); assertTrue(ops.size > 100); assertTrue(ops.all { it.change != null }); val d = SimDevice("x", { 1_900_000_000_000 }); d.receive(ops); assertEquals(File(f, "picture.txt").readText().replace("\r\n", "\n"), d.picture(), f.name) }
        // A file from a newer version is refused with a clear message, and a damaged one is never half read.
        val b = File(formats[0], "ops.bin").readBytes(); assertTrue("newer version" in assertFailsWith<IllegalArgumentException> { OpFiles.unpack(b.copyOf().also { it[4] = 9 }) }.message!!); assertNull(OpFiles.unpack(b.copyOf(b.size - 5))); assertNull(OpFiles.unpack(b.copyOf().also { it[200] = (it[200] + 1).toByte() }))
    }
}
