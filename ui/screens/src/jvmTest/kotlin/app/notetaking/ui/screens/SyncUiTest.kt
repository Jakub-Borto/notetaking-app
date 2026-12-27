package app.notetaking.ui.screens

import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.domain.model.*
import app.notetaking.testkit.textBox
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.*

/** A OneDrive that does what the test says. */
class FakeSync : SyncControl, CloudAccount {
    override val state = MutableStateFlow<SyncState>(SyncState.NotConnected); override val notices = MutableSharedFlow<SyncNotice>(extraBufferCapacity = 5)
    override val devices = MutableStateFlow(emptyList<OtherDevice>()); override val lastSyncMs = MutableStateFlow(0L); override val account get() = this
    override val isConnected = MutableStateFlow(false); override val clientId = MutableStateFlow(""); override val redirect: String? = "msauth://app/abc"
    val asked = ArrayList<Id?>(); val entered = ArrayList<Id?>(); var result: () -> SyncResult = { SyncResult(state.value) }; var browser = CompletableDeferred<Unit>()
    override suspend fun sync(scope: Id?): SyncResult { asked += scope; return result() }
    override fun entered(place: Id?) { entered += place }
    override suspend fun removeDevice(id: String) { devices.value = devices.value.filter { it.id != id } }
    override suspend fun leaving() = Unit
    var waiting = emptyList<Id>(); override suspend fun waitingNotes() = waiting
    override suspend fun setClientId(id: String) { if (id.length != 36) throw ExpectedProblem("That is not a client ID."); clientId.value = masked(id) }
    override suspend fun test() = true to "Microsoft knows this ID."
    override suspend fun signIn() { browser.await(); isConnected.value = true; state.value = SyncState.UpToDate(System.currentTimeMillis()) }
    override suspend fun signOut() { isConnected.value = false; state.value = SyncState.NotConnected }
}

class SyncUiTest {
    private val sync = FakeSync()

    @Test fun `SET-1 SET-2 entering the client ID, connecting, and signing out`() = appTest(sync = sync) {
        press("Settings"); sees("The Microsoft app ID is missing"); press("Connect"); type("Microsoft application (client) ID", "hello"); press("Save"); sees("That is not a client ID.")
        type("Microsoft application (client) ID", "11111111-2222-3333-4444-555555555555"); press("Test connection"); sees("Microsoft knows this ID."); picture("keys"); press("Save")
        // The browser is open now. Cancelling is possible, and nothing is stuck.
        sees("Sign in on the Microsoft page", true); press("Cancel"); seesNot("Sign in on the Microsoft page that opens in your browser. Then come back here.")
        press("Connect"); sees("Sign in on the Microsoft page", true); test.runOnIdle { sync.browser.complete(Unit) }; toast("OneDrive is connected"); seesNot("Not connected. Your notes are only on this device")
        sync.devices.value = listOf(OtherDevice("t", "Tablet", System.currentTimeMillis())); press("Manage"); sees("Tablet"); picture("onedrive"); press("Remove"); toast("was removed"); press("Sign out"); sees("Sign out of OneDrive?"); press("Sign out"); toast("Signed out")
        press("Edit", 0); test.waitForIdle(); assertFalse(sync.clientId.value.contains("2222-3333")); sees("Keys and IDs")
    }

    @Test fun `SYNC-4 SYNC-3 every place has its own sync button, and entering a place looks for changes`() = appTest(sync = sync) {
        samples(); sync.state.value = SyncState.UpToDate(0); press("Sync all"); until("all") { sync.asked == listOf<Id?>(null) }
        test.runOnIdle { model.go(app.notetaking.application.Place.Inside(named("Math").id)) }; press("Sync folder"); until("folder") { sync.asked.last() == named("Math").id }; assertTrue(named("Math").id in sync.entered)
        test.runOnIdle { model.go(app.notetaking.application.Place.Inside(named("Lecture 2: Matrices").id)) }; press("Sync lecture"); until("lecture") { sync.asked.last() == named("Lecture 2: Matrices").id }
        test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("Eigenvalues").id)) }; settled(); press("Sync only this note"); until("note") { sync.asked.last() == named("Eigenvalues").id }
        press("Home"); press("Bin"); press("Sync all"); until("bin") { sync.asked.last() == null }
        sync.result = { SyncResult(SyncState.Offline) }; press("Sync all"); toast("No internet. Everything is saved here"); sync.result = { SyncResult(SyncState.Failed()) }; press("Sync all"); toast("Couldn't reach OneDrive")
    }

    @Test fun `MERGE-9 MERGE-5 a manual sync shows what came and lets the user choose a version`() = appTest(sync = sync) {
        samples(); test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("To do").id)) }; settled(); sync.state.value = SyncState.UpToDate(0)
        val note = named("To do").id; val page = runBlocking { store.pages(note)[0].id }
        // The other device changed the same text box.
        val add = runBlocking { store.commit(listOf(Draft(note, page, "t", Change.ObjectAdd(9_000_000_000_000, textBox(2000, 9000, "old")))))[0] }
        val old = runBlocking { store.objects(page).first { it.id == "t" }.text.versions.keys.toList() }
        sync.result = { runBlocking {
            store.addHistory(note, HistoryPoint.Reason.BeforeSync)
            store.commit(listOf(Draft(note, page, "t", Change.TextSet(RichText("mine"), old)))); store.merge(OpMaker("tablet", HybridClock({ System.currentTimeMillis() }), 1).make(listOf(Draft(note, page, "t", Change.TextSet(RichText("theirs"), old))), "g")) }
            SyncResult(SyncState.UpToDate(0), pages = 2, changes = 14, conflicts = listOf("t"), fromDevice = "Tablet") }
        press("Sync only this note"); sees("Added 2 pages and 14 changes from your Tablet", true); sees("1 text box was changed on both devices", true); picture("sync-conflict"); press("Choose version"); sees("mine", true); sees("theirs", true); assertTrue(add.time > 0)
    }

    @Test fun `MERGE-9 BIN-4 automatic syncs only show a small message`() = appTest(sync = sync) {
        samples(); val id = named("To do").id; test.runOnIdle { sync.notices.tryEmit(SyncNotice.Added(mapOf(id to 3, named("Eigenvalues").id to 1), "Tablet")) }; toast("New in 2 notes from “Tablet”"); assertNull(model.dialog)
        runBlocking { services.organizer.delete(id) }; test.runOnIdle { sync.notices.tryEmit(SyncNotice.DeletedWhileWorking(id, "To do")) }; toast("was deleted on your other device"); press("Restore"); until("restored") { library[id] != null }
    }

    @Test fun `SET-5 after three days without a sync there is a warning`() = appTest(tablet = true, sync = sync) {
        samples(); sync.isConnected.value = true; sync.state.value = SyncState.UpToDate(0); test.runOnIdle { warnIfNotSynced(model) }; test.waitForIdle(); assertNull(model.toasts.current)
        ahead = 4 * 86_400_000L; sync.lastSyncMs.value = System.currentTimeMillis(); test.runOnIdle { warnIfNotSynced(model) }; toast("have not synced for 4 days. Uninstalling the app would delete everything that isn’t in OneDrive."); press("Sync now"); until("sync") { sync.asked.isNotEmpty() }
    }
}
