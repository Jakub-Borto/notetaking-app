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
    data class Failed(val needsSignIn: Boolean = false, /** In plain words, such as that OneDrive is full. */ val reason: String = "") : SyncState
}

/** Why the last sync did not work (SYNC-9). [text]: in plain words. [exact]: for finding the cause, without anything from the notes. */
class SyncProblem(val atMs: Long, val text: String, val exact: String)

/** What a sync the user started has brought (MERGE-9). [sent]: changes of this device that were uploaded. */
class SyncResult(val state: SyncState, val notes: Int = 0, val pages: Int = 0, val changes: Int = 0, val conflicts: List<Id> = emptyList(), val fromDevice: String = "", val sent: Int = 0)

/** Something the user should hear about after an automatic sync (MERGE-9, BIN-4). */
sealed interface SyncNotice {
    /** [notes]: how many changes each note got. */
    class Added(val notes: Map<Id, Int>, val device: String) : SyncNotice
    /** Deleted on the other device while this one had new work in it. */
    class DeletedWhileWorking(val id: Id, val name: String) : SyncNotice
    class CameBack(val name: String) : SyncNotice
}

/** The sign-in, for Settings (SET-1, SET-2). */
interface CloudAccount {
    val isConnected: StateFlow<Boolean>
    /** The end of the client ID, or empty. */
    val clientId: StateFlow<String>
    /** The tablet's address that has to be registered with Microsoft. Null on the laptop, which needs none of its own. */
    val redirect: String?
    suspend fun setClientId(id: String)
    /** Says in plain words whether it works. */
    suspend fun test(): Pair<Boolean, String>
    suspend fun signIn()
    suspend fun signOut()
}

/** Another device as it last reported itself. */
class OtherDevice(val id: String, val name: String, val lastSyncMs: Long)

/** Everything the screens need from OneDrive sync. */
interface SyncControl {
    val state: StateFlow<SyncState>
    /** Both ways, for one note, one folder with everything inside, or everything when null (SYNC-4). */
    suspend fun sync(scope: Id?): SyncResult
    /** The user has opened a folder, lecture or note (SYNC-3). */
    fun entered(place: Id?)
    val notices: kotlinx.coroutines.flow.Flow<SyncNotice>
    val devices: StateFlow<List<OtherDevice>>
    /** A lost or sold device must not hold back cleaning up. */
    suspend fun removeDevice(id: String)
    /** When everything was last the same as in OneDrive. 0: never. */
    val lastSyncMs: StateFlow<Long>
    /** Notes with changes that are not in OneDrive yet. */
    suspend fun waitingNotes(): List<Id>
    /** Sends what is left, when the user leaves the app. */
    suspend fun leaving()
    /** Null as soon as a sync has worked again. */
    val problem: StateFlow<SyncProblem?>
    /** How long OneDrive has not said anything although it was asked. 0 when nothing was asked. */
    fun silentMs(): Long = 0
    /** Null where there is no OneDrive, as in tests. */
    val account: CloudAccount?
}

object NoSync : SyncControl {
    override val state = MutableStateFlow<SyncState>(SyncState.NotConnected)
    override suspend fun sync(scope: Id?) = SyncResult(SyncState.NotConnected)
    override fun entered(place: Id?) = Unit
    override val notices = kotlinx.coroutines.flow.emptyFlow<SyncNotice>()
    override val devices = MutableStateFlow(emptyList<OtherDevice>())
    override suspend fun removeDevice(id: String) = Unit
    override val lastSyncMs = MutableStateFlow(0L)
    override val problem = MutableStateFlow<SyncProblem?>(null)
    override suspend fun leaving() = Unit
    override suspend fun waitingNotes() = emptyList<Id>()
    override val account: CloudAccount? = null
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
                    else StatusLine("${sync.reason.ifEmpty { "Couldn't reach OneDrive." }} Your notes are safe on this device.", Kind.Problem, true)
            }
        }
    }
}
