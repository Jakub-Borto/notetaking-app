package app.notetaking.data.files

import app.notetaking.application.errors.AppInfo
import app.notetaking.application.errors.ErrorCenter
import app.notetaking.application.errors.ErrorReport
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class FileReportStoreTest {
    private val folder = Files.createTempDirectory("reports").toFile()
    @AfterTest fun clean() { folder.deleteRecursively() }
    private fun report(i: Int, crashed: Boolean = false) = ErrorReport("id%03d".format(i), 1000L + i, "t", "what", "safe", "Error: $i\n at x", "d", "s", AppInfo("1", "1", "w", "d"), listOf("a"), crashed = crashed)

    @Test fun `ERR-7 keeps the newest 100 reports, newest first`() {
        val s = FileReportStore(folder); repeat(130) { s.save(report(it)) }
        assertEquals((129 downTo 30).toList(), s.recent().map { it.id.drop(2).toInt() }); assertEquals(100, folder.list()!!.size)
    }

    @Test fun `ERR-4 a crash stays unseen until the pop-up was closed`() {
        val s = FileReportStore(folder); s.save(report(1, true)); s.save(report(2))
        assertEquals(listOf("id001"), FileReportStore(folder).unseenCrashes().map { it.id })
        s.markSeen("id001"); assertTrue(s.unseenCrashes().isEmpty()); assertEquals(2, s.recent().size)
    }

    @Test fun `ERR-4 a damaged report never stops the start`() {
        val s = FileReportStore(folder); s.save(report(1)); File(folder, "0000000009999-bad-crash.json").writeText("{ half a rep")
        assertEquals(1, s.recent().size); assertTrue(s.unseenCrashes().isEmpty())
    }

    @Test fun `ERR-4 errors on background threads reach the pop-up and the app keeps running`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        try {
            val errors = ErrorCenter(AppInfo("1", "1", "w", "d"), FileReportStore(folder), nowMs = System::currentTimeMillis, formatTime = ::formatLocalTime, newId = { "x" + System.nanoTime() }, lock = JvmLock())
            errors.catchEverything(Thread.currentThread())
            Thread({ error("broken in the background") }, "worker").apply { start(); join() }
            assertContains(assertNotNull(errors.shown.value).report.trace, "broken in the background")
        } finally { Thread.setDefaultUncaughtExceptionHandler(before) }
    }

    @Test fun `a crash while writing leaves the old file untouched`() {
        val f = File(folder, "x.txt").apply { writeText("old") }
        assertFailsWith<IllegalStateException> { f.writeAtomically { it.write(1); error("power cut") } }
        assertEquals("old", f.readText()); assertEquals(listOf("x.txt"), folder.list()!!.toList())
    }
}
