package app.notetaking.application

/** One backup in OneDrive (BACK-7). [beforeRestore]: made by itself just before another one was restored. */
class CloudBackup(val id: String, val atMs: Long, val device: String, val bytes: Long, val beforeRestore: Boolean)

/** The daily backups in OneDrive. Null in [Services] where there is no OneDrive. */
interface CloudBackups {
    /** The newest first. */
    suspend fun list(): List<CloudBackup>
    /** Brings everything back to how it was, on all devices. Returns the backup of the state from just before, which takes this back. */
    suspend fun restore(id: String, says: (text: String, part: Float?) -> Unit): String
}
