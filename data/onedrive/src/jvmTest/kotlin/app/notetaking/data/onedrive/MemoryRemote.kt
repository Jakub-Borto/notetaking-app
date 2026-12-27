package app.notetaking.data.onedrive

import java.io.File
import java.util.TreeMap

/** OneDrive in memory, for thousands of runs. [fail] is asked before and after everything. */
class MemoryRemote(val files: TreeMap<String, ByteArray> = TreeMap(), var fail: () -> Boolean = { false }) : Remote {
    private fun <T> step(block: () -> T): T = synchronized(files) { if (fail()) throw RemoteProblem.Offline(); val r = block(); if (fail()) throw RemoteProblem.Offline(); r }
    override suspend fun list(folder: String) = step { files.keys.filter { it.startsWith("$folder/") }.map { it.removePrefix("$folder/") }.groupBy { it.substringBefore('/') }.map { (n, l) -> RemoteFile(n, files["$folder/$n"]?.size?.toLong() ?: 0, l.any { '/' in it }) } }
    override suspend fun read(path: String) = step { files[path] }
    override suspend fun write(path: String, bytes: ByteArray, replace: Boolean) = step { if (replace || path !in files) { files[path] = bytes; true } else false }
    override suspend fun upload(path: String, file: String, progress: (Long) -> Unit) { write(path, File(file).readBytes()) }
    override suspend fun download(path: String, file: String, progress: (Long) -> Unit) = read(path)?.let { File(file).apply { parentFile?.mkdirs() }.writeBytes(it); true } ?: false
    override suspend fun delete(path: String) { step { files.remove(path) } }
}
