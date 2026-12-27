package app.notetaking.data.quicksync

import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.Random
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

fun tag(key: ByteArray, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); parts.forEach { update(ByteBuffer.allocate(4).putInt(it.size).array()); update(it) }; doFinal() }
fun same(a: ByteArray, b: ByteArray) = MessageDigest.isEqual(a, b)

/**
 * An encrypted connection between two paired devices, made of standard parts of Google's Tink library.
 *
 * Both sides prove that they know the pairing key, and each sends 32 random bytes. HKDF makes two new keys from all of
 * it, one per direction, so that every connection has its own. Messages are AES-256-GCM with their number as bound
 * data: a message that is repeated, left out, swapped or sent back is refused and ends the connection.
 */
class SecureChannel private constructor(private val socket: Socket, private val input: DataInputStream, private val output: DataOutputStream, sendKey: ByteArray, receiveKey: ByteArray) {
    private val sealer = AesGcmJce(sendKey); private val opener = AesGcmJce(receiveKey); private var sent = 0L; private var received = 0L
    val address: String get() = socket.inetAddress.hostAddress.orEmpty()

    /** Only from one thread. */
    fun send(message: ByteArray) { val b = sealer.encrypt(message, number(sent++)); output.writeInt(b.size); output.write(b); output.flush() }
    /** Only from one thread. Throws an IOException at the end or when something is wrong with a message. */
    fun receive(): ByteArray { val n = input.readInt(); if (n !in 1..MAX) throw IOException("Wrong message length"); val b = ByteArray(n); input.readFully(b); return try { opener.decrypt(b, number(received++)) } catch (e: GeneralSecurityException) { throw IOException("A message was changed on the way", e) } }
    private fun number(n: Long) = ByteBuffer.allocate(8).putLong(n).array()
    fun close() { try { socket.close() } catch (e: IOException) { /* It is closed either way. */ System.err.println("Closing the connection: $e") } }

    companion object {
        const val MAX = 16_000_000; private val HELLO = "NQS1".encodeToByteArray(); private const val SILENCE_MS = 12_000; private const val GREETING_MS = 3000
        private fun prepare(s: Socket) { s.tcpNoDelay = true; s.soTimeout = GREETING_MS }
        private fun keys(key: ByteArray, a: ByteArray, b: ByteArray) = Hkdf.computeHkdf("HMACSHA256", key, a + b, "notetaking session 1".encodeToByteArray(), 64).let { it.copyOf(32) to it.copyOfRange(32, 64) }

        /** The laptop's side. Null when the other one does not know the key. */
        fun connect(s: Socket, key: ByteArray): SecureChannel? {
            prepare(s); val i = DataInputStream(s.getInputStream().buffered()); val o = DataOutputStream(s.getOutputStream().buffered(1 shl 16)); val mine = Random.randBytes(32)
            o.write(HELLO); o.write(mine); o.write(tag(key, "laptop".encodeToByteArray(), mine)); o.flush()
            val theirs = ByteArray(32); val proof = ByteArray(32); try { i.readFully(theirs); i.readFully(proof) } catch (e: java.io.EOFException) { return null }
            if (!same(proof, tag(key, "tablet".encodeToByteArray(), mine, theirs))) return null
            s.soTimeout = SILENCE_MS; val (up, down) = keys(key, mine, theirs); return SecureChannel(s, i, o, up, down)
        }

        /** The tablet's side. It answers nothing at all to somebody who does not know one of the [keys]. */
        fun accept(s: Socket, peers: List<Peer>): Pair<SecureChannel, Peer>? {
            prepare(s); val i = DataInputStream(s.getInputStream().buffered()); val head = ByteArray(4); val theirs = ByteArray(32); val proof = ByteArray(32)
            i.readFully(head); if (!head.contentEquals(HELLO)) return null; i.readFully(theirs); i.readFully(proof)
            val p = peers.firstOrNull { same(proof, tag(it.key, "laptop".encodeToByteArray(), theirs)) } ?: return null
            val mine = Random.randBytes(32); val o = DataOutputStream(s.getOutputStream().buffered(1 shl 16)); o.write(mine); o.write(tag(p.key, "tablet".encodeToByteArray(), theirs, mine)); o.flush()
            s.soTimeout = SILENCE_MS; val (up, down) = keys(p.key, theirs, mine); return SecureChannel(s, i, o, down, up) to p
        }
    }
}
