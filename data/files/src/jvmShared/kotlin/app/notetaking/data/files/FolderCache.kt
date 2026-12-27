package app.notetaking.data.files

import app.notetaking.application.Cache
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File

/** Keeps at most [limit] bytes; the files that were used longest ago go first. */
class FolderCache(private val folder: File, private val io: CoroutineDispatcher, private val limit: Long = 300_000_000) : Cache {
    private var written = 0
    override suspend fun get(name: String) = withContext(io) { File(folder, name).takeIf { it.exists() }?.let { it.setLastModified(System.currentTimeMillis()); it.readBytes() } }
    override suspend fun put(name: String, bytes: ByteArray) = withContext(io) { File(folder, name).writeAtomically(bytes); if (++written % 200 == 0) trim() }
    override suspend fun remove(prefix: String) = withContext(io) { folder.listFiles { f -> f.name.startsWith(prefix) }.orEmpty().forEach { it.delete() } }
    private fun trim() { val files = folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }; var sum = 0L; for (f in files) { sum += f.length(); if (sum > limit) f.delete() } }
}
