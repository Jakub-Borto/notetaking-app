package app.notetaking.data.files

import app.notetaking.application.FileStore
import app.notetaking.domain.model.FileRef
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** `files/ab/abcdef…`: the name is the SHA-256 of the content, so a file is stored once and damage is noticed. */
class HashedFiles(private val folder: File, private val io: CoroutineDispatcher) : FileStore {
    private fun place(hash: String): File { require(hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' }) { "Not a file name: $hash" }; return File(File(folder, hash.take(2)), hash) }

    private fun hash(f: File, read: (Long) -> Unit = {}): String {
        val d = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 16); var at = 0L
        f.inputStream().use { while (true) { val n = it.read(b); if (n < 0) break; d.update(b, 0, n); at += n; read(at) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    override suspend fun add(path: String, extension: String, progress: (Float) -> Unit) = withContext(io) {
        val from = File(path); val part = File(folder, "add-${System.nanoTime()}")
        // Copying is one half and reading it again the other.
        val both = 2f * from.length().coerceAtLeast(1); var at = 0L
        part.writeAtomically { out -> from.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; out.write(b, 0, n); at += n; progress(at / both) } } }
        // The hash of the copy, not of the original: that is what will be read later.
        val h = hash(part) { progress((at + it) / both) }; move(part, place(h))
        FileRef(h, place(h).length(), extension.lowercase())
    }

    private fun move(part: File, to: File) { /* One that was damaged meanwhile is replaced. */ if (to.exists() && to.length() != part.length()) { Files.move(part.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING); return }; if (to.exists()) { part.delete(); to.setLastModified(System.currentTimeMillis()) } else { to.parentFile.mkdirs(); Files.move(part.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE) } }

    override fun path(hash: String): String? = place(hash).takeIf { it.exists() }?.path

    override suspend fun accept(path: String, hash: String) = withContext(io) { val f = File(path); if (hash(f) != hash) false else { val part = File(folder, "add-${System.nanoTime()}"); folder.mkdirs(); Files.move(f.toPath(), part.toPath()); move(part, place(hash)); true } }

    override suspend fun check(hash: String) = withContext(io) { place(hash).let { it.exists() && hash(it) == hash } }

    override suspend fun all() = withContext(io) { folder.listFiles { f -> f.isDirectory }.orEmpty().flatMap { it.listFiles().orEmpty().toList() }.filter { it.name.length == 64 }.associate { it.name to it.length() } }
    override suspend fun deleteUnused(used: Set<String>) { val old = System.currentTimeMillis() - 86_400_000; for (h in all().keys - used) withContext(io) { place(h).takeIf { it.lastModified() < old }?.delete() } }
}
