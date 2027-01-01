package app.notetaking.ui.screens

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.onAllNodesWithContentDescription
import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.domain.model.*
import app.notetaking.testkit.textBox
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.*

/** A OneDrive that does what the test says. */
class FakeSync : SyncControl, CloudAccount, CloudBackups {
    var backups = emptyList<CloudBackup>(); var broken: String? = null; val restored = ArrayList<String>()
    override suspend fun list() = broken?.let { throw ExpectedProblem(it) } ?: backups
    override suspend fun restore(id: String, says: (String, Float?) -> Unit): String { says("Restoring…", .5f); restored += id; return "before" }
    override val state = MutableStateFlow<SyncState>(SyncState.NotConnected); override val notices = MutableSharedFlow<SyncNotice>(extraBufferCapacity = 5)
    override val devices = MutableStateFlow(emptyList<OtherDevice>()); override val lastSyncMs = MutableStateFlow(0L); override val account get() = this
    override val isConnected = MutableStateFlow(false); override val clientId = MutableStateFlow(""); override val redirect: String? = "msauth://app/abc"
    override val held = MutableStateFlow<HeldFiles?>(null); val now = ArrayList<Set<String>>(); val later = ArrayList<Set<String>>(); override suspend fun useMobileData(keys: Set<String>) { now += keys }; override suspend fun waitForWifi(keys: Set<String>) { later += keys; held.value = held.value?.let { HeldFiles(it.keys, it.up, it.down, it.bytes, true) } }
    val asked = ArrayList<Id?>(); val entered = ArrayList<Id?>(); var result: () -> SyncResult = { SyncResult(state.value) }; var browser = CompletableDeferred<Unit>()
    override val problem = MutableStateFlow<SyncProblem?>(null); var silent = 0L; override fun silentMs() = silent; var wait: CompletableDeferred<Unit>? = null
    override suspend fun sync(note: Id?): SyncResult { asked += note; wait?.await(); return result() }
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
        press("Settings"); sees("The Microsoft app ID is missing", true); press("Connect"); type("Microsoft application (client) ID", "hello"); press("Save"); sees("That is not a client ID.")
        type("Microsoft application (client) ID", "11111111-2222-3333-4444-555555555555"); press("Test connection"); sees("Microsoft knows this ID."); picture("keys"); press("Save")
        // The browser is open now. Cancelling is possible, and nothing is stuck.
        sees("Sign in on the Microsoft page", true); press("Cancel"); seesNot("Sign in on the Microsoft page that opens in your browser. Then come back here.")
        press("Connect"); sees("Sign in on the Microsoft page", true); test.runOnIdle { sync.browser.complete(Unit) }; toast("OneDrive is connected"); seesNot("Not connected. Your notes are only on this device")
        sync.devices.value = listOf(OtherDevice("t", "Tablet", System.currentTimeMillis())); press("Manage"); sees("Tablet"); picture("onedrive"); press("Remove"); toast("was removed"); press("Sign out"); sees("Sign out of OneDrive?"); press("Sign out"); toast("Signed out")
        press("Edit", 0); test.waitForIdle(); assertFalse(sync.clientId.value.contains("2222-3333")); sees("Keys and IDs")
    }

    @Test fun `SYNC-4 SYNC-3 every place has the same button, which always syncs everything, and entering a place looks for changes`() = appTest(sync = sync) {
        samples(); sync.state.value = SyncState.UpToDate(0); sync.result = { SyncResult(SyncState.UpToDate(0), sent = 1) }; val all = "Synced. All 5 notes are up to date. Sent 1 change."; press("Sync all"); toast(all); assertEquals(listOf<Id?>(null), sync.asked)
        for (place in listOf("Math", "Lecture 2: Matrices")) { test.runOnIdle { model.go(app.notetaking.application.Place.Inside(named(place).id)) }; seesNot("Sync folder"); seesNot("Sync lecture"); val n = sync.asked.size; press("Sync all"); until(place) { sync.asked.size == n + 1 && !model.syncing }; toast(all); assertNull(sync.asked.last(), place); assertTrue(named(place).id in sync.entered) }
        // From a note it is everything too. Its name is only there so that its files go first and what came into it is shown.
        test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("Eigenvalues").id)) }; settled(); press("Sync all"); until("note") { sync.asked.last() == named("Eigenvalues").id && !model.syncing }; toast(all); assertNull(model.dialog)
        press("Home"); press("Bin"); press("Sync all"); until("bin") { sync.asked.last() == null }
        sync.result = { SyncResult(SyncState.Offline) }; press("Sync all"); toast("No internet connection. Everything is saved here"); sync.result = { SyncResult(SyncState.Failed()) }; press("Sync all"); toast("Couldn't reach OneDrive")
    }

    @Test fun `SYNC-9 a pressed sync button says at once what happens, and at the end how it went`() = appTest(sync = sync) {
        samples(); sync.state.value = SyncState.UpToDate(0); val wait = CompletableDeferred<Unit>(); sync.wait = wait; press("Sync all"); toast("Checking OneDrive…"); sees("Syncing…"); picture("syncing")
        sync.state.value = SyncState.Uploading(); toast("Sending your changes…"); sync.state.value = SyncState.Downloading(3, 10); toast("Getting notes… 3 of 10")
        // It stays as long as it takes, and says when OneDrive is silent.
        test.mainClock.advanceTimeBy(8000); toast("Getting notes… 3 of 10"); sync.silent = 12_300; toast("OneDrive hasn’t answered for 12 seconds. Still trying…"); picture("sync-silent"); sync.silent = 0; toast("Getting notes… 3 of 10")
        // Pressing again does not begin a second one.
        press("Sync all"); test.waitForIdle(); assertEquals(1, sync.asked.size); sync.result = { SyncResult(SyncState.UpToDate(0), sent = 2) }; sync.state.value = SyncState.UpToDate(0); wait.complete(Unit); toast("Synced. All 5 notes are up to date. Sent 2 changes."); sees("Sync all"); assertFalse(model.syncing)
    }

    @Test fun `SYNC-9 SAVE-3 a sync that did not work says why, with details to copy`() = appTest(sync = sync) {
        samples(); sync.state.value = SyncState.UpToDate(0); sync.isConnected.value = true; sync.problem.value = SyncProblem(System.currentTimeMillis(), "OneDrive doesn’t answer.", "Offline: No connection, caused by WentSilent: The connection went silent"); sync.result = { sync.state.value = SyncState.Offline; SyncResult(SyncState.Offline) }
        press("Sync all"); toast("OneDrive doesn’t answer. Everything is saved here and is sent as soon as it works again."); picture("sync-problem"); press("Details"); sees("caused by WentSilent", true); sees("The app keeps trying by itself", true); picture("sync-details"); press("Copy problem"); until("copied") { "WentSilent" in platform.clipboard && "version" in platform.clipboard }
        press("Close"); sync.result = { sync.state.value = SyncState.Failed(reason = "Your OneDrive is full."); SyncResult(sync.state.value) }; press("Sync all"); toast("Your OneDrive is full. Your notes are safe on this device.")
        sync.result = { sync.state.value = SyncState.Failed(needsSignIn = true); SyncResult(sync.state.value) }; press("Sync all"); toast("Microsoft wants you to sign in again."); sees("Sign in")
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
            SyncResult(SyncState.UpToDate(0), notes = 1, pages = 3, changes = 20, fromDevice = "Tablet", inNote = SyncResult(SyncState.UpToDate(0), pages = 2, changes = 14, conflicts = listOf("t"), fromDevice = "Tablet")) }
        press("Sync all"); sees("Added 2 pages and 14 changes from your tablet", true); sees("1 text box was changed on several devices", true); picture("sync-conflict"); press("Choose version"); sees("mine", true); sees("theirs", true); assertTrue(add.time > 0)
    }

    @Test fun `MERGE-9 automatic syncs only show a small message`() = appTest(sync = sync) {
        samples(); val id = named("To do").id; test.runOnIdle { sync.notices.tryEmit(SyncNotice.Added(mapOf(id to 3, named("Eigenvalues").id to 1), "Tablet")) }; toast("New in 2 notes from your tablet"); assertNull(model.dialog)
        test.runOnIdle { sync.notices.tryEmit(SyncNotice.Added(mapOf(id to 3, named("Eigenvalues").id to 1), "Laptop and Phone")) }; toast("New in 2 notes from your laptop and phone")
    }

    /** Another device, which only knows what it is told here. */
    private class Other(val app: TestApp, val id: String = "laptop-1") { private val maker = OpMaker(id, HybridClock({ System.currentTimeMillis() }), 1); fun say(vararg d: Draft) = runBlocking { app.store.merge(maker.make(d.toList(), newId())) } }
    private fun TestApp.write(note: Id, n: Int) = runBlocking { val p = store.pages(note)[0].id; store.commit(List(n) { Draft(note, p, newId(), Change.ObjectAdd(it.toLong(), app.notetaking.testkit.stroke(1000, 9000 + it * 300, 40, 9000, 9000 + it * 300, 40, color = 0xFFD00000.toInt()))) }) }

    @Test fun `SYNC3-9 a window asks about something that was deleted elsewhere while there was new work in it`() = appTest(sync = sync, tablet = true) {
        samples(); sync.devices.value = listOf(OtherDevice("laptop-1", "Laptop", 0)); val o = Other(this); val note = named("To do").id; val before = store.seen; write(note, 34)
        o.say(nodeDraft(note, Change.Bin(true, 0, seen = before))); sees("“To do” was deleted while this tablet was offline"); val day = exactly(System.currentTimeMillis()).substringBefore(","); sees("Deleted on your laptop: $day", true); sees("Last changed on this tablet: $day", true); sees("New on this tablet: 34 strokes"); picture("deleted-one")
        // Only for reading, and back to the question.
        press("Show"); sees("“To do”, as it is now in the bin"); until("drawn") { test.onAllNodesWithContentDescription("Page").fetchSemanticsNodes().isNotEmpty() }; picture("deleted-show")
        // What was new is red, and nothing else in this note is. The window draws exactly this.
        val seen = runBlocking { val p = store.pages(note)[0]; model.drawn(p, store.objects(p.id).filter { it.isShown }).toPixelMap() }; val x = 5000 * seen.width / 21000
        assertTrue((0 until seen.height).count { y -> seen[x, y].let { it.red > .6f && it.green < .5f && it.blue < .5f } } >= 34, "The new work can be seen")
        press("Back"); sees("“To do” was deleted while this tablet was offline")
        press("Restore"); until("restored") { library[note] != null && services.deletions.open.value.isEmpty() && model.dialog == null }; toast("is back on all devices, with your new work")
        val again = store.seen; write(note, 1); o.say(nodeDraft(note, Change.Bin(true, 0, seen = again))); sees("New on this tablet: 1 stroke"); press("Keep deleted"); until("kept") { services.deletions.open.value.isEmpty() && model.dialog == null }; assertTrue(library.all[note]!!.isBinned)
    }

    @Test fun `SYNC3-9 several things are one list, and closing it keeps them deleted`() = appTest(sync = sync, width = 420, height = 850, tablet = true) {
        samples(); sync.devices.value = listOf(OtherDevice("laptop-1", "Laptop", 0)); val o = Other(this); val a = named("To do").id; val b = named("Eigenvalues").id; val page = runBlocking { store.pages(b)[0] }; val before = store.seen; write(a, 2); write(b, 3)
        o.say(nodeDraft(a, Change.Bin(true, 0, seen = before)), pageDraft(page, Change.Bin(true, 0, seen = before))); sees("2 things were deleted while this phone was offline"); sees("A page of “Eigenvalues”"); sees("New on this phone: 3 strokes"); picture("deleted-two")
        press("Keep all deleted"); until("kept") { services.deletions.open.value.isEmpty() && model.dialog == null }; assertTrue(library.all[a]!!.isBinned); assertTrue(runBlocking { store.page(page.id)!!.isBinned })
    }

    @Test fun `SYNC3-9 the window waits while something else is open`() = appTest(sync = sync) {
        samples(); val o = Other(this); val note = named("To do").id; val before = store.seen; write(note, 1); test.runOnIdle { newFolderDialog(model) }; val open = model.dialog; assertNotNull(open)
        o.say(nodeDraft(note, Change.Bin(true, 0, seen = before))); until("noticed") { services.deletions.open.value.size == 1 }; repeat(20) { test.mainClock.advanceTimeBy(100); test.waitForIdle() }; assertSame(open, model.dialog); test.runOnIdle { model.dialog = null }; sees("“To do” was deleted while this laptop was offline"); sees("Deleted on another device", true)
    }

    @Test fun `BACK-7 a backup is chosen by its day, device and size, with a clear question and a way back`() = appTest(sync = sync, tablet = true, width = 412, height = 900) {
        samples(); val at = System.currentTimeMillis() - 86_400_000; sync.backups = listOf(CloudBackup("two", at + 3_600_000, "Phone", 31_000_000, true), CloudBackup("one", at, "Laptop", 30_000_000, false)); test.runOnIdle { model.go(app.notetaking.application.Place.Settings) }
        press("Restore a backup"); sees(exactly(at)); sees("laptop, 30", true); sees("Before a restore, phone", true); picture("phone-backups"); press("Restore", 1); sees("Go back to ${exactly(at)}?"); sees("Answers and study time stay."); picture("phone-backup-question"); press("Cancel"); sees("Restore a backup"); assertTrue(sync.restored.isEmpty())
        press("Restore", 1); press("Restore"); until("restored") { sync.restored == listOf("one") }; toast("The backup is restored"); press("Undo"); until("undone") { sync.restored == listOf("one", "before") }
        sync.broken = "The backups are in OneDrive, and OneDrive can’t be reached right now."; press("Restore a backup"); sees("The backups are in OneDrive, and OneDrive can’t be reached right now.")
    }

    @Test fun `SYNC3-8 there is no quick sync on a phone`() = appTest(sync = sync, tablet = true, width = 412, height = 900) {
        samples(); test.runOnIdle { model.go(app.notetaking.application.Place.Settings) }; sees("Storage"); seesNot("Paired devices"); test.runOnIdle { model.go(app.notetaking.application.Place.Help) }; sees("Writing"); seesNot("Quick sync")
        test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("To do").id)) }; settled(); press("More"); sees("PDF"); seesNot("Quick sync")
    }

    @Test fun `DATA3-1 it asks once for everything that waits, and the status line leads back to the question`() = appTest(sync = sync, tablet = true, width = 412, height = 900) {
        samples(); test.runOnIdle { sync.state.value = SyncState.WaitingForWifi(84_000_000); sync.held.value = HeldFiles(setOf("a"), listOf(Held.Recording), emptyList(), 84_000_000, false) }
        sees("Upload 1 recording, 84 MB, without Wi-Fi?"); picture("wifi"); press("Wait for Wi-Fi"); until("said") { sync.later == listOf(setOf("a")) && model.dialog == null }
        test.runOnIdle { sync.held.value = HeldFiles(setOf("a", "b", "c"), listOf(Held.Recording, Held.Pdf), listOf(Held.Picture), 90_000_000, false) }; sees("Sync 1 recording, 1 PDF and 1 picture, 90 MB, without Wi-Fi?"); test.runOnIdle { model.dialog = null }; until("closing is waiting") { sync.later.size == 2 }
        pressTag("status"); sees("without Wi-Fi?", true); press("Now"); until("now") { sync.now == listOf(setOf("a", "b", "c")) }; assertEquals(2, sync.later.size)
    }

    @Test fun `SET-5 after three days without a sync there is a warning`() = appTest(tablet = true, sync = sync) {
        samples(); sync.isConnected.value = true; sync.state.value = SyncState.UpToDate(0); test.runOnIdle { warnIfNotSynced(model) }; test.waitForIdle(); assertNull(model.toasts.current)
        ahead = 4 * 86_400_000L; sync.lastSyncMs.value = System.currentTimeMillis(); test.runOnIdle { warnIfNotSynced(model) }; toast("have not synced for 4 days. Uninstalling the app would delete everything that isn’t in OneDrive."); press("Sync now"); until("sync") { sync.asked.isNotEmpty() }
    }
}
