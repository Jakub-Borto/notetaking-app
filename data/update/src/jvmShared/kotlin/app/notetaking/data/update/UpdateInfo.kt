package app.notetaking.data.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** `update.json` of a release. [build] always goes up. [schema] is the format of the database that this version uses. */
@Serializable
data class UpdateInfo(val version: String, val build: Int, val notes: String = "", val schema: Int = 1, val windows: Item? = null, val android: Item? = null) {
    @Serializable data class Item(val file: String, val size: Long, val sha256: String)
    init { require(Regex("\\d+(\\.\\d+){1,3}").matches(version)) { "Not a version: $version" }; for (i in listOfNotNull(windows, android)) require(Regex("[A-Za-z0-9._-]+").matches(i.file)) { "Not a file name: ${i.file}" } }
}

/**
 * The update information is signed with a key that only the owner of the app has (INST-7). It contains the hash of the
 * download, so nobody who gets hold of the releases page or the connection can make the app install something else.
 */
class UpdateVerifier(publicKey: String) {
    private val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getMimeDecoder().decode(publicKey)))
    private val json = Json { ignoreUnknownKeys = true }

    /** Null when it was not signed with the right key. */
    fun read(info: ByteArray, signature: ByteArray): UpdateInfo? {
        val ok = try { Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(info); verify(signature) } } catch (e: java.security.SignatureException) { false }
        return if (ok) json.decodeFromString(UpdateInfo.serializer(), info.decodeToString()) else null
    }

    companion object {
        /** The private half is a GitHub secret and in the owner's `secrets` folder. */
        val OWN by lazy { UpdateVerifier(UPDATE_KEY) }
        fun sha256(f: File): String { val d = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 16); f.inputStream().use { while (true) { val n = it.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } }
    }
}
