package app.notetaking.application

import kotlin.test.*

class StatusTest {
    @Test fun `SAVE-3 the status line says exactly what the SPEC lists`() {
        fun text(sync: SyncState, saving: SaveState = SaveState.Saved) = StatusLine.of(saving, sync) { "20:31" }.text
        assertEquals("Saving to device…", text(SyncState.UpToDate(1), SaveState.Saving)); assertEquals("Saved on this device", text(SyncState.Waiting(3))); assertEquals("Saving to OneDrive…", text(SyncState.Uploading))
        assertEquals("Saved to OneDrive at 20:31", text(SyncState.Uploaded(1))); assertEquals("Getting notes… 12 of 48", text(SyncState.Downloading(12, 48))); assertEquals("Up to date", text(SyncState.UpToDate(1)))
        assertEquals("Offline, saved on this device", text(SyncState.Offline)); assertEquals("Couldn't reach OneDrive. Your notes are safe on this device.", text(SyncState.Failed())); assertTrue(StatusLine.of(SaveState.Saved, SyncState.Failed()) { "" }.canRetry)
        // Never claims more than is true: an unsaved edit always comes first.
        for (s in listOf(SyncState.UpToDate(1), SyncState.Uploaded(1))) assertNotEquals(StatusLine.Kind.Done, StatusLine.of(SaveState.Failed, s) { "" }.kind)
    }
}
