package app.notetaking.ui.screens

import app.notetaking.application.*
import app.notetaking.domain.model.Id
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.*

class FakeQuick(override val listens: Boolean) : QuickSync {
    override val state = MutableStateFlow<QuickState>(QuickState.Off); override val peers = MutableStateFlow(emptyList<PairedDevice>()); override val address = MutableStateFlow(""); val codes = ArrayList<String>(); var stopped = 0; var entered = ""; val opened = ArrayList<Id?>(); var photo: String? = null
    override fun newCode() = "ABCD-EFGH-JKMN-PQRS-TVWX-000${codes.size}".also { codes += it }; override fun picture(code: String) = List(21) { y -> BooleanArray(21) { x -> (x * y) % 3 == 0 } }; override fun stopPairing() { stopped++ }
    override fun read(photo: Pixels) = this.photo; override suspend fun enter(code: String): Boolean { if (code.length < 24) return false; entered = code; peers.value = listOf(PairedDevice("l", "Windows laptop")); return true }
    override suspend fun remove(id: String) { peers.value = emptyList() }; override suspend fun setAddress(address: String) { this.address.value = address }; override fun ownAddresses() = listOf("192.168.1.20"); override fun opened(note: Id?) { opened += note }; override fun inUse(yes: Boolean) = Unit
}

class QuickSyncUiTest {
    @Test fun `QS-7 the laptop shows a code that stays the same, and says when it is paired`() { val q = FakeQuick(false); appTest(quick = q) {
        press("Settings"); press("Pair new"); sees("Pair your tablet"); sees("Or type it there: ABCD-EFGH-JKMN-PQRS-TVWX-0000"); picture("pair-laptop"); press("Tablet not found?"); type("Address of the tablet", "192.168.1.20"); press("Save"); sees("Or type it there: ABCD-EFGH-JKMN-PQRS-TVWX-0000"); assertEquals(1, q.codes.size); assertEquals("192.168.1.20", q.address.value); assertEquals(0, q.stopped)
        q.peers.value = listOf(PairedDevice("t", "Tablet")); q.state.value = QuickState.Connected("Tablet"); sees("Paired with Tablet"); press("Done"); assertEquals(1, q.stopped); sees("Tablet. Quick sync: connected to Tablet"); press("Manage", 0); press("Remove"); toast("can’t connect any more")
    } }

    @Test fun `QS-7 the tablet reads the code from a photo or takes a typed one`() { val q = FakeQuick(true); appTest(tablet = true, quick = q) {
        press("Settings"); press("Pair new"); picture("pair-tablet"); type("Or type the code", "abc"); press("Pair"); sees("The code has 24 letters and digits. Please check it."); type("Or type the code", "ABCD-EFGH-JKMN-PQRS-TVWX-0000"); press("Pair"); toast("Code saved"); assertEquals("ABCD-EFGH-JKMN-PQRS-TVWX-0000", q.entered); press("Manage"); sees("Address of this tablet: 192.168.1.20")
    } }

    @Test fun `QS-2 QS-8 the switch in a note works for the whole app and problems are said quietly`() { val q = FakeQuick(false); appTest(quick = q) {
        samples(); test.runOnIdle { model.go(app.notetaking.application.Place.Note(named("To do").id)) }; settled(); until("told") { q.opened.lastOrNull() == named("To do").id }
        // Without a paired device the switch leads to pairing.
        press("Quick sync is off"); sees("Pair your tablet"); press("Cancel"); assertFalse(services.prefs.settings.value.quickSync); q.peers.value = listOf(PairedDevice("t", "Tablet")); press("Quick sync is off"); toast("Quick sync is on. OneDrive still gets a copy every 5 minutes."); until("on") { services.prefs.settings.value.quickSync }
        q.state.value = QuickState.Connected("Tablet"); toast("connected to Tablet"); q.state.value = QuickState.Unreachable; toast("OneDrive syncs as usual"); assertNull(model.dialog); pressTag("status"); sees("Your other device can’t be reached. OneDrive syncs as usual"); press("Close"); press("Quick sync is on"); toast("through OneDrive only"); press("Home"); until("left") { q.opened.last() == null }
    } }
}
