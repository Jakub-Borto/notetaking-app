package app.notetaking.data.secrets

import app.notetaking.application.Secrets
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** One small encrypted file per secret. [seal] and [open] use the protection of the operating system. */
class EncryptedFiles(private val folder: File, private val seal: (name: String, plain: ByteArray) -> ByteArray, private val open: (name: String, sealed: ByteArray) -> ByteArray?) : Secrets {
    private fun file(name: String): File { require(name.all { it.isLetterOrDigit() || it == '-' }); return File(folder, "$name.sealed") }

    /** Null also when it was encrypted by another Windows user or another installation: then it has to be entered again. */
    @Synchronized override fun get(name: String): ByteArray? = file(name).takeIf { it.exists() }?.let { open(name, it.readBytes()) }

    @Synchronized override fun set(name: String, value: ByteArray?) {
        val f = file(name); if (value == null) { f.delete(); return }
        folder.mkdirs(); val part = File(folder, "$name.part"); part.writeBytes(seal(name, value)); Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
