package app.notetaking.application

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface UpdateState {
    data object None : UpdateState
    data class Downloading(val version: String, val percent: Int) : UpdateState
    /** Downloaded and verified. The user decides when to install it (INST-5). */
    data class Ready(val version: String, val notes: String) : UpdateState
}

interface UpdateControl {
    val version: String
    val state: StateFlow<UpdateState>
    /** The size of a new version that waits for Wi-Fi, in bytes (DATA3-1). */
    val held: StateFlow<Long?> get() = NO_HELD
    /** Gets it now, with mobile data. Returns a message for the user. */
    suspend fun downloadAnyway(): String = checkNow()
    /** Looks for a new version now. Returns a message for the user. */
    suspend fun checkNow(): String
    /** Everything has to be saved before. The app ends or restarts. Throws an ExpectedProblem when it cannot be installed. */
    suspend fun install()
    /** The version that "Go back to previous version" returns to. Only on the laptop. */
    val previous: String?
    suspend fun goBack()
}

private val NO_HELD = MutableStateFlow<Long?>(null)

object NoUpdates : UpdateControl {
    override val version = "dev"; override val state = MutableStateFlow<UpdateState>(UpdateState.None); override val previous: String? = null
    override suspend fun checkNow() = "This is a development version. It has no updates."
    override suspend fun install() = Unit
    override suspend fun goBack() = Unit
}
