package app.notetaking.application

import app.notetaking.domain.model.FileRef

/** Imported files, stored once under the hash of their content and never changed (IMG-2, PDF-1). */
interface FileStore {
    /** Copies a file in. Returns only after it is completely on the disk. */
    suspend fun add(path: String, extension: String, /** From 0 to 1. */ progress: (Float) -> Unit = {}): FileRef
    /** Where the file is, or null when it is not on this device yet. */
    fun path(hash: String): String?
    /** For files that arrive from the other device: checks the content before it counts. */
    suspend fun accept(path: String, hash: String): Boolean
    /** Reads the whole file again and says whether it is still what it was. */
    suspend fun check(hash: String): Boolean
    suspend fun all(): Map<String, Long>
    /** Removes what nothing refers to any more. Files that came in during the last day stay: their note may still be on its way. */
    suspend fun deleteUnused(used: Set<String>)
}
