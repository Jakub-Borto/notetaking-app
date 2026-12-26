package app.notetaking.data.files

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Writes to a temporary name in the same folder, flushes it to the disk and then renames it.
 * A crash leaves either the old file or the complete new one, never half a file.
 */
fun File.writeAtomically(write: (OutputStream) -> Unit) {
    parentFile?.mkdirs()
    val part = File(parentFile, "$name.part")
    try {
        FileOutputStream(part).use { out ->
            val buffered = out.buffered(1 shl 16)
            write(buffered)
            buffered.flush()
            out.fd.sync()
        }
        Files.move(part.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (e: Throwable) {
        part.delete()
        throw e
    }
}

fun File.writeAtomically(bytes: ByteArray) = writeAtomically { it.write(bytes) }
