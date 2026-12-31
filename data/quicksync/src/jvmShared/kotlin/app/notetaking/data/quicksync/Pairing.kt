package app.notetaking.data.quicksync

import app.notetaking.application.Secrets
import app.notetaking.application.SecretNames
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.Random
import com.google.zxing.*
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The secret that both devices share after pairing: 24 letters and digits with 120 random bits. It is short enough to
 * be typed, and nobody can guess it. The key itself is made from it with HKDF.
 */
object PairCode {
    // Without letters that look like digits.
    private const val SIGNS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; private const val START = "NOTES1:"
    fun create(): String { val r = Random.randBytes(24); return String(CharArray(24) { SIGNS[r[it].toInt() and 31] }) }
    fun inQr(code: String) = START + code
    fun pretty(code: String) = code.chunked(4).joinToString("-")
    /** Accepts what people type: small letters, spaces, O instead of 0. Null when it is not complete. */
    fun parse(s: String): String? { val t = s.trim().uppercase().removePrefix(START).filter { it.isLetterOrDigit() }.map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }.joinToString(""); return t.takeIf { it.length == 24 && it.all(SIGNS::contains) } }
    fun key(code: String): ByteArray = Hkdf.computeHkdf("HMACSHA256", code.encodeToByteArray(), ByteArray(0), "notetaking pairing 1".encodeToByteArray(), 32)

    fun draw(text: String): List<BooleanArray> { val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0)); return List(m.height) { y -> BooleanArray(m.width) { x -> m[x, y] } } }
    /** The reader misses about one of 2,000 codes, although the photo is good. The same photo turned by a quarter, or with another way to tell dark from light, works then. */
    fun read(width: Int, height: Int, argb: IntArray): String? {
        val photo = RGBLuminanceSource(width, height, argb); val turned by lazy { RGBLuminanceSource(height, width, IntArray(argb.size) { i -> argb[(i % height) * width + width - 1 - i / height] }) }
        return read(HybridBinarizer(photo)) ?: read(GlobalHistogramBinarizer(photo)) ?: read(HybridBinarizer(turned)) ?: read(GlobalHistogramBinarizer(turned))
    }
    private fun read(b: Binarizer): String? = try { QRCodeReader().decode(BinaryBitmap(b), mapOf(DecodeHintType.TRY_HARDER to true)).text } catch (e: ReaderException) { /* There is no code in the picture. The user is told so. */ null }
}

@Serializable class Peer(val id: String, val name: String, val key: ByteArray, val address: String = "")

/** Paired devices, encrypted like the sign-in (SET-2). */
class Peers(private val secrets: Secrets) {
    @Synchronized fun all(): List<Peer> = secrets.get(SecretNames.PAIRING)?.let { Json.decodeFromString(ListSerializer(Peer.serializer()), it.decodeToString()) }.orEmpty()
    @Synchronized fun save(list: List<Peer>) = secrets.set(SecretNames.PAIRING, if (list.isEmpty()) null else Json.encodeToString(ListSerializer(Peer.serializer()), list).encodeToByteArray())
    @Synchronized fun put(p: Peer) = save(all().filter { !it.key.contentEquals(p.key) && it.id != p.id } + p)
    @Synchronized fun remove(id: String) = save(all().filter { it.id != id })
}
