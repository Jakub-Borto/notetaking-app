package app.notetaking.ui.screens

import app.notetaking.application.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.onAllNodesWithText
import kotlin.test.*

class FakeUpdates : UpdateControl {
    override var version = "1.0.0"; override val state = MutableStateFlow<UpdateState>(UpdateState.None); override var previous: String? = null; var installed = 0; var back = 0
    override suspend fun checkNow() = "This is the newest version."
    override suspend fun install() { installed++ }
    override suspend fun goBack() { back++ }
}

class UpdateUiTest {
    private val updates = FakeUpdates()

    @Test fun `INST-5 INST-6 an update is offered and installed only when the user says so`() = appTest(updates = updates) {
        samples(); test.waitForIdle(); seesNot("Update ready"); updates.state.value = UpdateState.Downloading("1.1.0", 40); press("Settings"); sees("Downloading version 1.1.0: 40%", true); press("Check now"); toast("newest version")
        updates.state.value = UpdateState.Ready("1.1.0", "The pen is faster"); press("Home"); press("Update ready"); sees("The pen is faster"); picture("update"); press("Later"); assertEquals(0, updates.installed)
        // What is still being typed is saved first.
        test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("To do").id)) }; settled(); draw(0, 3000 to 9000, 6000 to 9500); press("Home"); press("Update ready"); press("Install"); until("installed") { updates.installed == 1 }; assertTrue(model.tabs.values.none { it.note.hasUnsaved })
        updates.previous = "0.9.0"; press("Settings"); test.runOnIdle { model.go(app.notetaking.application.Place.Home) }; press("Settings"); press("Go back to previous version"); sees("Go back to version 0.9.0?"); press("Go back"); until("back") { updates.back == 1 }
        test.runOnIdle { updateFailedDialog(model, "1.1.0") }; sees("The update did not work"); press("OK")
    }

    @Test fun `INST-5 the tablet reminds of Samsung's Auto Blocker before an update and the laptop does not`() {
        for (tablet in listOf(true, false)) appTest(tablet = tablet, updates = updates) {
            updates.state.value = UpdateState.Ready("1.1.0", "The pen is faster"); press("Update ready"); sees("Your notes are saved and backed up first", true)
            if (tablet) { sees("Is Samsung’s Auto Blocker on?", true); picture("update-tablet") } else assertTrue(test.onAllNodesWithText("Auto Blocker", substring = true).fetchSemanticsNodes().isEmpty())
            press("Later")
        }
    }

    @Test fun `INST-9 after an update the app says once that it worked`() = appTest(updates = updates, lastVersion = "") {
        val text = "The update worked"
        fun start(version: String, last: String) { updates.version = version; runBlocking { services.prefs.update { it.copy(lastVersion = last) } }; var done = false; test.runOnIdle { model.dialog = null; model.launchHere { sayUpdated(model); done = true } }; until("looked at the version") { done } }
        fun last() = services.prefs.settings.value.lastVersion
        // By the real start of the app. The first version did not write down its number.
        sees(text); sees("You now have version 1.0.0", true); picture("updated"); press("OK"); seesNot(text); until("saved") { last() == "1.0.0" }
        start("1.0.1", "1.0.1"); seesNot(text)
        start("1.0.10", "1.0.9"); sees(text); press("OK")
        start("1.0.9", "1.0.10"); seesNot(text); assertEquals("1.0.9", last())
        start("dev", "1.0.9"); seesNot(text); assertEquals("1.0.9", last())
        runBlocking { services.prefs.update { it.copy(firstStartDone = false) } }; start("1.0.1", ""); seesNot(text); assertEquals("1.0.1", last())
    }

    @Test fun `INST-2 a folder inside OneDrive is pointed out`() = appTest(warning = "D:\\OneDrive\\Notes") { sees("Please move the app’s folder"); sees("D:\\OneDrive\\Notes"); picture("move-folder"); press("Understood"); seesNot("Please move the app’s folder") }
}
