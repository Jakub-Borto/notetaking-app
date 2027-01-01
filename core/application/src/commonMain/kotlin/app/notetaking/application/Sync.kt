package app.notetaking.application

import app.notetaking.domain.model.Id
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What OneDrive is doing, in a form that the status line can show. */
sealed interface SyncState {
    data object NotConnected : SyncState
    /** Connected, with changes that will be uploaded soon. */
    data class Waiting(val changes: Int) : SyncState
    /** Something is on its way, and this is how far it is: [done] of [total] parts, and for files also in bytes. */
    sealed interface Moving : SyncState { val done: Int; val total: Int; val what: Moved; val bytes: Long; val allBytes: Long
        /** From 0 to 1. Null when it is only one small thing. */
        val fraction: Float? get() = if (allBytes > 0) (bytes.toDouble() / allBytes).toFloat().coerceIn(0f, 1f) else if (total > 1) (done.toFloat() / total).coerceIn(0f, 1f) else null
    }
    data class Uploading(override val done: Int = 0, override val total: Int = 1, override val what: Moved = Moved.Notes, override val bytes: Long = 0, override val allBytes: Long = 0) : Moving
    data class Uploaded(val atMs: Long) : SyncState
    data class Downloading(override val done: Int, override val total: Int, override val what: Moved = Moved.Notes, override val bytes: Long = 0, override val allBytes: Long = 0) : Moving
    data class UpToDate(val atMs: Long) : SyncState
    data object Offline : SyncState
    /** Notes and answers are the same everywhere. Files of that size wait, because there is only mobile data (DATA3-1). */
    data class WaitingForWifi(val bytes: Long) : SyncState
    /** Expected problems. [needsSignIn]: only the user can solve it. */
    data class Failed(val needsSignIn: Boolean = false, /** In plain words, such as that OneDrive is full. */ val reason: String = "") : SyncState
}

/** What is sent or brought. [Files]: pictures, PDFs and recordings. [Cleanup]: many small files in OneDrive become few. */
enum class Moved { Notes, Files, Cleanup }

/** The same words in the status line, the messages and the details (SYNC-12). [few]: what a single small upload is called. */
fun SyncState.Moving.text(few: String): String {
    val count = if (total > 1) " $done of $total" else ""
    // Small amounts change too quickly to be worth reading.
    val size = if (allBytes >= 1_000_000) "${bytes / 1_000_000} of ${(allBytes + 999_999) / 1_000_000} MB" else ""
    val name = when { what == Moved.Cleanup -> "Tidying up OneDrive…"; what == Moved.Files -> (if (this is SyncState.Uploading) "Sending" else "Getting") + if (total > 1) " files…" else " a file…"; this is SyncState.Uploading -> few; else -> return "Getting notes… $done of $total" }
    return name + count + if (size.isEmpty()) "" else if (count.isEmpty()) " $size" else ", $size"
}

/** The same for the toolbar of a note, where there is little room. */
fun SyncState.Moving.shortText(): String {
    val word = when { what == Moved.Cleanup -> "Tidying up"; this is SyncState.Uploading -> "Sent"; else -> "Got" }
    return if (total > 1) "$word $done of $total" else if (allBytes >= 1_000_000) "$word ${bytes / 1_000_000} of ${(allBytes + 999_999) / 1_000_000} MB" else if (this is SyncState.Uploading) "Saving…" else "Getting…"
}

/** Why the last sync did not work (SYNC-9). [text]: in plain words. [exact]: for finding the cause, without anything from the notes. */
class SyncProblem(val atMs: Long, val text: String, val exact: String)

/** What a sync the user started has brought (MERGE-9). [sent]: changes of this device that were uploaded. */
class SyncResult(val state: SyncState, val notes: Int = 0, val pages: Int = 0, val changes: Int = 0, val conflicts: List<Id> = emptyList(), val fromDevice: String = "", val sent: Int = 0, /** What of it came into the note that was named. Null: nothing. */ val inNote: SyncResult? = null)

/** Something the user should hear about after an automatic sync (MERGE-9). */
sealed interface SyncNotice {
    /** [notes]: how many changes each note got. */
    class Added(val notes: Map<Id, Int>, val device: String) : SyncNotice
}

/** What waits for Wi-Fi, for the question whether to go on without it (DATA3-1). [keys]: what the answer is about. */
class HeldFiles(val keys: Set<String>, val up: List<Held>, val down: List<Held>, val bytes: Long, /** The user has already said that all of it should wait. */ val asked: Boolean) {
    companion object { /** Not a file: many notes at once, as on the first day. */ const val NOTES = "notes" }
}
enum class Held(val word: String) { Recording("recording"), Pdf("PDF"), Picture("picture"), Notes("notes") }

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
    /** Everything, both ways (SYNC-4). [note]: the open one. Its files go first, and the result says what came into it. */
    suspend fun sync(note: Id? = null): SyncResult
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
    /** Null when nothing waits for Wi-Fi. */
    val held: StateFlow<HeldFiles?> get() = NOTHING_HELD
    /** Sends or gets these although there is only mobile data. */
    suspend fun useMobileData(keys: Set<String>) = Unit
    /** Does not ask again for these. They follow as soon as there is Wi-Fi. */
    suspend fun waitForWifi(keys: Set<String>) = Unit
    /** How long OneDrive has not said anything although it was asked. 0 when nothing was asked. */
    fun silentMs(): Long = 0
    /** Null where there is no OneDrive, as in tests. */
    val account: CloudAccount?
}

private val NOTHING_HELD = MutableStateFlow<HeldFiles?>(null)

object NoSync : SyncControl {
    override val state = MutableStateFlow<SyncState>(SyncState.NotConnected)
    override suspend fun sync(note: Id?) = SyncResult(SyncState.NotConnected)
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
class StatusLine(val text: String, val kind: Kind, val canRetry: Boolean = false, /** How far it is, for a bar. */ val fraction: Float? = null, /** Where there is little room. */ val short: String = text.replace(" to OneDrive at", "")) {
    enum class Kind { Done, Busy, Problem, /** For Wi-Fi. */ Waiting }

    companion object {
        /** [saving]: an edit has not reached the disk yet. [clock]: turns a time into "20:31". */
        fun of(saving: SaveState, sync: SyncState, clock: (Long) -> String): StatusLine = when {
            saving == SaveState.Failed -> StatusLine("Couldn't save the last change. It is still in memory.", Kind.Problem, true)
            saving == SaveState.Saving -> StatusLine("Saving to device…", Kind.Busy)
            else -> when (sync) {
                SyncState.NotConnected, is SyncState.Waiting -> StatusLine("Saved on this device", Kind.Done)
                is SyncState.Moving -> StatusLine(sync.text("Saving to OneDrive…"), Kind.Busy, fraction = sync.fraction, short = sync.shortText())
                is SyncState.Uploaded -> StatusLine("Saved to OneDrive at ${clock(sync.atMs)}", Kind.Done)
                is SyncState.UpToDate -> StatusLine("Up to date", Kind.Done)
                SyncState.Offline -> StatusLine("Offline, saved on this device", Kind.Done)
                is SyncState.WaitingForWifi -> StatusLine("Waiting for Wi-Fi, ${megabytes(sync.bytes)}", Kind.Waiting)
                is SyncState.Failed -> if (sync.needsSignIn) StatusLine("Please sign in to OneDrive again. Your notes are safe on this device.", Kind.Problem, true)
                    else StatusLine("${sync.reason.ifEmpty { "Couldn't reach OneDrive." }} Your notes are safe on this device.", Kind.Problem, true)
            }
        }
    }
}

/** "84 MB", never less than 1. */
fun megabytes(bytes: Long) = "${maxOf(1, (bytes + 999_999) / 1_000_000)} MB"
