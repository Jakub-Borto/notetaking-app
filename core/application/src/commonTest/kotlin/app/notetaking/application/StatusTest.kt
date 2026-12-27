package app.notetaking.application

import kotlin.test.*

class StatusTest {
    @Test fun `SAVE-3 the status line says exactly what the SPEC lists`() {
        fun text(sync: SyncState, saving: SaveState = SaveState.Saved) = StatusLine.of(saving, sync) { "20:31" }.text
        assertEquals("Saving to device…", text(SyncState.UpToDate(1), SaveState.Saving)); assertEquals("Saved on this device", text(SyncState.Waiting(3))); assertEquals("Saving to OneDrive…", text(SyncState.Uploading()))
        assertEquals("Saved to OneDrive at 20:31", text(SyncState.Uploaded(1))); assertEquals("Getting notes… 12 of 48", text(SyncState.Downloading(12, 48))); assertEquals("Up to date", text(SyncState.UpToDate(1)))
        assertEquals("Offline, saved on this device", text(SyncState.Offline)); assertEquals("Couldn't reach OneDrive. Your notes are safe on this device.", text(SyncState.Failed())); assertTrue(StatusLine.of(SaveState.Saved, SyncState.Failed()) { "" }.canRetry)
        // How far it is, with a bar (SYNC-12). A small upload needs neither.
        fun line(s: SyncState) = StatusLine.of(SaveState.Saved, s) { "" }
        assertEquals("Saving to OneDrive… 12 of 48", text(SyncState.Uploading(12, 48))); assertEquals(.25f, line(SyncState.Uploading(12, 48)).fraction); assertNull(line(SyncState.Uploading()).fraction); assertNull(line(SyncState.UpToDate(1)).fraction)
        assertEquals("Sending files… 3 of 17, 45 of 120 MB", text(SyncState.Uploading(3, 17, Moved.Files, 45_000_000, 120_000_000))); assertEquals("Getting files… 3 of 17", text(SyncState.Downloading(3, 17, Moved.Files, 10, 900_000)))
        assertEquals("Getting a file… 89 of 179 MB", text(SyncState.Downloading(0, 1, Moved.Files, 89_100_000, 178_250_674))); assertEquals(.5f, line(SyncState.Downloading(0, 1, Moved.Files, 50, 100)).fraction); assertEquals("Tidying up OneDrive… 3 of 20", text(SyncState.Uploading(3, 20, Moved.Cleanup)))
        assertEquals(listOf("Sent 3 of 17", "Got 120 of 263", "Sent 89 of 179 MB", "Saving…", "Saved 20:31"), listOf(SyncState.Uploading(3, 17, Moved.Files, 1, 2), SyncState.Downloading(120, 263, Moved.Files), SyncState.Uploading(0, 1, Moved.Files, 89_100_000, 178_250_674), SyncState.Uploading(), SyncState.Uploaded(1)).map { StatusLine.of(SaveState.Saved, it) { "20:31" }.short })
        // Never claims more than is true: an unsaved edit always comes first.
        for (s in listOf(SyncState.UpToDate(1), SyncState.Uploaded(1))) assertNotEquals(StatusLine.Kind.Done, StatusLine.of(SaveState.Failed, s) { "" }.kind)
    }
}
