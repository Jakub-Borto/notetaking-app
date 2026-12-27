package app.notetaking.data.onedrive

/** Expected problems. They are shown in the status line, never in the error pop-up (ERR-8). */
sealed class RemoteProblem(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Offline(cause: Throwable? = null) : RemoteProblem("No connection", cause)
    /** OneDrive asks to wait. */
    class Busy(val waitMs: Long) : RemoteProblem("OneDrive is busy, wait $waitMs ms")
    class SignIn(cause: Throwable? = null) : RemoteProblem("The sign-in has expired", cause)
    class Full : RemoteProblem("OneDrive is full")
    /** Another device has reported changes that are not in OneDrive, for example because someone deleted them there. */
    class Missing(val device: String) : RemoteProblem("Changes of a device are not in OneDrive")
    /** A file in OneDrive has other content than it should. The device that has the changes sends them again. */
    class Damaged(what: String) : RemoteProblem("Damaged in OneDrive: $what")
}

class RemoteFile(val name: String, val size: Long, val isFolder: Boolean = false)

/**
 * The app's own folder in OneDrive (SYNC-1). Every name stands for exactly one content, so uploading something twice
 * after a lost connection changes nothing.
 */
interface Remote {
    /** How long nothing has come back although something was asked. */
    fun silentMs(): Long = 0
    /** The user does not want to wait for requests that are silent already. New ones get their full time. */
    fun hurry() = Unit
    /** Empty when the folder does not exist yet. */
    suspend fun list(folder: String): List<RemoteFile>
    suspend fun read(path: String): ByteArray?
    /** Without [replace], a file that already exists stays as it is: the same name always means the same content. False when that was the case. */
    suspend fun write(path: String, bytes: ByteArray, replace: Boolean = false): Boolean
    /** Continues where an interrupted upload stopped (SYNC-7). */
    suspend fun upload(path: String, file: String, progress: (Long) -> Unit = {})
    /** Continues where an interrupted download stopped. False when the file is not there. */
    suspend fun download(path: String, file: String, progress: (Long) -> Unit = {}): Boolean
    suspend fun delete(path: String)
}

/** Who is signed in. Implemented with Microsoft's libraries on each device. */
interface Account {
    /** Null when the user has to sign in again. [fresh]: the last one was refused. */
    suspend fun token(fresh: Boolean = false): String?
    /** Opens the sign-in page of Microsoft. Cancelled when the user closes it. */
    suspend fun signIn()
    suspend fun signOut()
}
