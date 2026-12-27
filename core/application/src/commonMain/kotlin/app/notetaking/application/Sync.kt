package app.notetaking.application

import app.notetaking.domain.model.Id
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What OneDrive is doing, in a form that the status line can show. */
sealed interface SyncState {
    data object NotConnected : SyncState
    /** Connected, with changes that will be uploaded soon. */
    data class Waiting(val changes: Int) : SyncState
    data object Uploading : SyncState
    data class Uploaded(val atMs: Long) : SyncState
    data class Downloading(val done: Int, val total: Int) : SyncState
    data class UpToDate(val atMs: Long) : SyncState
    data object Offline : SyncState
    /** Expected problems. [needsSignIn]: only the user can solve it. */
    data class Failed(val needsSignIn: Boolean = false) : SyncState
}

/** What a sync the user started has brought (MERGE-9). */
class SyncResult(val state: SyncState, val notes: Int = 0, val pages: Int = 0, val changes: Int = 0, val conflicts: List<Id> = emptyList(), val fromDevice: String = "")

/** Everything the screens need from OneDrive sync. */
interface SyncControl {
    val state: StateFlow<SyncState>
    /** Both ways, for one note, one folder with everything inside, or everything when null (SYNC-4). */
    suspend fun sync(scope: Id?): SyncResult
    /** The user has opened a folder, lecture or note (SYNC-3). */
    fun entered(place: Id?)
}

object NoSync : SyncControl {
    override val state = MutableStateFlow<SyncState>(SyncState.NotConnected)
    override suspend fun sync(scope: Id?) = SyncResult(SyncState.NotConnected)
    override fun entered(place: Id?) = Unit
}

/** The status line always says where the work is (SAVE-3). */
class StatusLine(val text: String, val kind: Kind, val canRetry: Boolean = false) {
    enum class Kind { Done, Busy, Problem }

    companion object {
        /** [saving]: an edit has not reached the disk yet. [clock]: turns a time into "20:31". */
        fun of(saving: SaveState, sync: SyncState, clock: (Long) -> String): StatusLine = when {
            saving == SaveState.Failed -> StatusLine("Couldn't save the last change. It is still in memory.", Kind.Problem, true)
            saving == SaveState.Saving -> StatusLine("Saving to device…", Kind.Busy)
            else -> when (sync) {
                SyncState.NotConnected, is SyncState.Waiting -> StatusLine("Saved on this device", Kind.Done)
                SyncState.Uploading -> StatusLine("Saving to OneDrive…", Kind.Busy)
                is SyncState.Uploaded -> StatusLine("Saved to OneDrive at ${clock(sync.atMs)}", Kind.Done)
                is SyncState.Downloading -> StatusLine("Getting notes… ${sync.done} of ${sync.total}", Kind.Busy)
                is SyncState.UpToDate -> StatusLine("Up to date", Kind.Done)
                SyncState.Offline -> StatusLine("Offline, saved on this device", Kind.Done)
                is SyncState.Failed -> if (sync.needsSignIn) StatusLine("Please sign in to OneDrive again. Your notes are safe on this device.", Kind.Problem, true)
                    else StatusLine("Couldn't reach OneDrive. Your notes are safe on this device.", Kind.Problem, true)
            }
        }
    }
}
