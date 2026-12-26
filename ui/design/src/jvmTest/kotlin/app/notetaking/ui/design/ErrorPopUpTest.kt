package app.notetaking.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import app.notetaking.application.errors.*
import kotlin.test.*

class ErrorPopUpTest {
    private object NoLock : ErrorCenter.Lock { override fun <T> withLock(block: () -> T) = synchronized(this, block) }
    private val errors = ErrorCenter(AppInfo("1.0", "1", "Windows 11", "PC"), MemoryReportStore(), nowMs = { 5 }, formatTime = { "2026-12-27 00:07:12" }, newId = { "a" + System.nanoTime() }, lock = NoLock)
    private var copied = ""; private var saved = ""
    private val actions = object : ReportActions {
        override fun copy(text: String) { copied = text }
        override fun save(name: String, text: String, done: (String?) -> Unit) { saved = "$name|$text"; done("Report saved") }
    }

    private fun show(test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val toasts = Toasts()
        setContent { AppTheme { Box(Modifier.fillMaxSize()) { ToastHost(toasts); ErrorPopUp(errors, actions, toasts) } } }
        test()
    }

    @Test fun `ERR-1 ERR-3 the pop-up shows the exact error, copies it, saves it and closes`() = show {
        onNodeWithTag("error-pop-up").assertDoesNotExist()
        runOnIdle { errors.report(IllegalStateException("test error 42"), "The last stroke couldn't be saved.", "saving") }
        onNodeWithText("Something went wrong").assertIsDisplayed()
        onNodeWithTag("error-details").assertTextContains("IllegalStateException: test error 42", substring = true)
        onNodeWithText("Try again").assertDoesNotExist()
        onNodeWithText("Copy error").performClick(); runOnIdle { assertContains(copied, "test error 42") }
        onNodeWithText("Save report").performClick(); runOnIdle { assertContains(saved, "test error 42"); assertTrue(saved.startsWith("error-2026-12-27-00-07-12.txt")) }
        onNodeWithText("Close").performClick()
        onNodeWithTag("error-pop-up").assertDoesNotExist()
    }

    @Test fun `ERR-3 try again is offered where it makes sense`() = show {
        var tried = false
        runOnIdle { errors.report(IllegalStateException("x"), "w", "d") { tried = true } }
        onNodeWithText("Try again").performClick(); runOnIdle { assertTrue(tried) }
    }
}
