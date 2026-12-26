package app.notetaking.application.errors

import kotlin.test.*

class ErrorCenterTest {
    private object NoLock : ErrorCenter.Lock { override fun <T> withLock(block: () -> T) = block() }
    private val store = MemoryReportStore()
    private var id = 0; private var now = 1_000L
    private fun center(store: ReportStore = this.store) = ErrorCenter(AppInfo("1.0.0", "57", "Windows 11", "Laptop"), store, nowMs = { now++ }, formatTime = { "2026-12-27 00:07:12" }, newId = { "id${id++}" }, lock = NoLock)
    private fun fail(message: String = "disk I/O error"): Throwable = try { throw IllegalStateException(message, RuntimeException("the cause")) } catch (e: Exception) { e }

    @Test fun `ERR-1 ERR-2 an unexpected error opens the pop-up with everything in it`() {
        val c = center(); c.screen = "Note, page 3"
        repeat(60) { c.event("event $it") }
        c.report(fail(), "The last stroke couldn't be saved.", "saving a stroke")
        val text = assertNotNull(c.shown.value).report.asText()
        for (part in listOf("The last stroke couldn't be saved.", NOTES_SAFE, "IllegalStateException: disk I/O error", "Caused by", "the cause", "ErrorCenterTest", "Doing:    saving a stroke", "Note, page 3", "1.0.0 (build 57)", "Windows 11", "Laptop", "2026-12-27 00:07:12", "event 59", "event 10"))
            assertContains(text, part)
        assertFalse("event 9\n" in text, "Only the last 50 events are kept")
    }

    @Test fun `ERR-3 try again closes the pop-up and repeats the action`() {
        val c = center(); var tries = 0
        c.report(fail(), "x", "y") { tries++ }
        c.retry()
        assertEquals(1, tries); assertNull(c.shown.value)
    }

    @Test fun `ERR-4 a crash is on disk first and appears at the next start, once`() {
        center().crash(fail("crashed"), "thread main")
        val next = center()
        assertContains(assertNotNull(next.shown.value).report.trace, "crashed")
        next.close()
        assertNull(center().shown.value)
    }

    @Test fun `ERR-5 the same error again only raises the counter`() {
        val c = center()
        val e = fail()
        repeat(5) { c.report(e, "x", "y") }
        assertEquals(5, c.shown.value!!.report.count)
        c.close(); assertNull(c.shown.value); assertEquals(1, c.recent().size)
    }

    @Test fun `ERR-5 no pop-up while the pen is down`() {
        val c = center(); c.setPenDown(true)
        c.report(fail(), "x", "y"); assertNull(c.shown.value)
        c.setPenDown(false); assertNotNull(c.shown.value)
    }

    @Test fun `ERR-5 different errors are shown one after the other`() {
        val c = center()
        c.report(fail("one"), "first", "y"); c.report(ArithmeticException("two"), "second", "y")
        assertEquals("first", c.shown.value!!.report.what); c.close(); assertEquals("second", c.shown.value!!.report.what)
    }

    @Test fun `ERR-6 reports hide names, paths, keys and sign-in data`() {
        val c = center()
        c.redactor.setNames(mapOf("Eigenvalues secret note" to "n1234567890"))
        val token = "eyJ" + "a".repeat(30) + "." + "b".repeat(30)
        val guid = "11111111-2222-3333-4444-555555555555"
        c.event("opened Eigenvalues secret note")
        c.report(fail("C:\\Users\\someone\\Notes app\\data\\x.db failed for me@example.com with $token and $guid, refresh_token=abcdefgh1234, Eigenvalues secret note, /data/user/0/app/files/Algebra.pdf"), "x", "y")
        val text = c.shown.value!!.report.asText()
        for (secret in listOf("Eigenvalues", "someone", "me@example", token, guid, "abcdefgh1234", "Algebra")) assertFalse(secret in text, "$secret is still in the report")
        assertContains(text, "<n1234567>")
    }

    @Test fun `ERR-7 only the last 100 reports are kept`() {
        val c = center()
        repeat(120) { i -> c.report(IllegalStateException("no $i").apply { }, "x$i", "y"); c.close() }
        assertTrue(c.recent().size <= 100)
    }

    @Test fun `ERR-8 an expected problem shows a plain message and no pop-up`() {
        val c = center()
        c.report(ExpectedProblem("This PDF is damaged. Your notes are safe. Try another file."), "x", "y")
        assertNull(c.shown.value); assertContains(c.problem.value!!, "damaged")
    }

    @Test fun `ERR-4 the pop-up still opens when the report cannot be written`() {
        val broken = object : ReportStore by store { override fun save(report: ErrorReport) = throw IllegalStateException("disk full") }
        val c = center(broken); c.report(fail(), "x", "y"); assertNotNull(c.shown.value)
    }
}
