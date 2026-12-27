package app.notetaking.application

import app.notetaking.domain.model.Id
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface QuickState {
    data object Off : QuickState
    data object NotPaired : QuickState
    data object Searching : QuickState
    data class Connected(val device: String) : QuickState
    /** They cannot reach each other. OneDrive does the work until they can (QS-8). */
    data object Unreachable : QuickState
}
class PairedDevice(val id: String, val name: String)

/** Direct sync between the two devices (section 11 of the SPEC). */
interface QuickSync {
    val state: StateFlow<QuickState>
    val peers: StateFlow<List<PairedDevice>>
    /** The tablet listens and scans, the laptop shows the code and connects. */
    val listens: Boolean
    /** Laptop: a new code to show. It works until [stopPairing]. */
    fun newCode(): String
    /** The code as black and white squares. */
    fun picture(code: String): List<BooleanArray>
    fun stopPairing()
    /** Tablet: finds a code in a photo. */
    fun read(photo: Pixels): String?
    /** Tablet: remembers the laptop with this code. False when it is not a complete code. */
    suspend fun enter(code: String): Boolean
    suspend fun remove(id: String)
    /** Laptop: where to look when the tablet is not found by itself. */
    suspend fun setAddress(address: String)
    val address: StateFlow<String>
    /** Tablet: its own addresses, to type into the laptop. */
    fun ownAddresses(): List<String>
    /** The note on the screen. */
    fun opened(note: Id?)
    /** The connection only exists while the app is in use. */
    fun inUse(yes: Boolean)
}

object NoQuickSync : QuickSync {
    override val state = MutableStateFlow<QuickState>(QuickState.NotPaired); override val peers = MutableStateFlow(emptyList<PairedDevice>()); override val listens = false; override val address = MutableStateFlow("")
    override fun newCode() = ""; override fun picture(code: String) = emptyList<BooleanArray>(); override fun stopPairing() = Unit; override fun read(photo: Pixels): String? = null; override suspend fun enter(code: String) = false
    override suspend fun remove(id: String) = Unit; override suspend fun setAddress(address: String) = Unit; override fun ownAddresses() = emptyList<String>(); override fun opened(note: Id?) = Unit; override fun inUse(yes: Boolean) = Unit
}
