package app.notetaking.data.files

import app.notetaking.application.OutFile
import app.notetaking.application.Packer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FilePacker(private val root: File, private val io: CoroutineDispatcher) : Packer {
    override suspend fun folder(name: String) = withContext(io) { File(root, "ai").deleteRecursively(); File(File(root, "ai"), name).apply { mkdirs() }.path }
    override suspend fun size(path: String) = withContext(io) { File(path).walkBottomUp().filter { it.isFile }.sumOf { it.length() } }
    override suspend fun text(path: String, text: String) { withContext(io) { File(path).writeText(text) } }
    override suspend fun copy(from: String, to: String) { withContext(io) { File(from).copyTo(File(to), true) } }
    override suspend fun zip(files: List<OutFile>, target: String) { withContext(io) {
        ZipOutputStream(File(target).outputStream().buffered(1 shl 16)).use { z ->
            // PDFs and recordings are already compressed.
            z.setLevel(Deflater.BEST_SPEED)
            for (f in files) { ensureActive(); z.putNextEntry(ZipEntry(f.name)); File(f.path).inputStream().use { it.copyTo(z, 1 shl 16) }; z.closeEntry() }
        }
    } }
}
