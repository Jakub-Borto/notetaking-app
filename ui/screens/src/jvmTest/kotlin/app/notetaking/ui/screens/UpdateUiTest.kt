package app.notetaking.ui.screens

import app.notetaking.application.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.*

class FakeUpdates : UpdateControl {
    override val version = "1.0.0"; override val state = MutableStateFlow<UpdateState>(UpdateState.None); override var previous: String? = null; var installed = 0; var back = 0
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

    @Test fun `INST-2 a folder inside OneDrive is pointed out`() = appTest(warning = "D:\\OneDrive\\Notes") { sees("Please move the app’s folder"); sees("D:\\OneDrive\\Notes"); picture("move-folder"); press("Understood"); seesNot("Please move the app’s folder") }
}
