package app.notetaking.data.onedrive

import app.notetaking.domain.Ranges
import app.notetaking.domain.model.Op
import app.notetaking.domain.model.OpBatch
import app.notetaking.domain.model.Seen
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The content of an operation file: `NOTE`, a format number, the SHA-256 of what follows, then compressed operations.
 * A file that was cut off or damaged on the way is recognized and never half applied.
 */
object OpFiles {
    private val START = "NOTE".encodeToByteArray() + 1

    fun pack(ops: List<Op>): ByteArray {
        val body = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(ProtoBuf.encodeToByteArray(OpBatch.serializer(), OpBatch(ops))) } }.toByteArray()
        return START + sha(body) + body
    }

    /** Null when the file is damaged. */
    fun unpack(b: ByteArray): List<Op>? {
        if (b.size < START.size + 32 || !b.copyOf(4).contentEquals(START.copyOf(4))) return null
        require(b[4] <= START[4]) { "These changes were made by a newer version of the app. Please update this device." }
        val body = b.copyOfRange(START.size + 32, b.size)
        if (!sha(body).contentEquals(b.copyOfRange(START.size, START.size + 32))) return null
        return ProtoBuf.decodeFromByteArray(OpBatch.serializer(), GZIPInputStream(body.inputStream()).use { it.readBytes() }).ops
    }
    fun sha(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    /** Numbers have a fixed length, so that names sort like numbers. */
    fun name(from: Long, to: Long) = "%012d-%012d.bin".format(from, to)
    fun range(name: String): Pair<Long, Long>? { val m = Regex("""(\d+)-(\d+)\.bin""").matchEntire(name) ?: return null; return m.groupValues[1].toLong() to m.groupValues[2].toLong() }
}

/** `v1/devices/<device>.json` */
@Serializable data class DeviceInfo(val id: String, val name: String, val app: String, val seen: Map<String, List<Long>>, val syncedMs: Long, val removed: Boolean = false)
/** `v1/snapshots/<time>-<device>.json`, next to the parts with the operations. */
@Serializable data class SnapshotInfo(val seen: Map<String, List<Long>>, val parts: List<Part>) { @Serializable data class Part(val name: String, val sha: String) }

fun Seen.toMap(): Map<String, List<Long>> = devices.mapValues { it.value.ends.toList() }
fun seenOf(m: Map<String, List<Long>>) = Seen(m.mapValues { Ranges(it.value.toLongArray()) })
fun Seen.containsAll(o: Seen) = o.devices.all { (d, r) -> (devices[d] ?: Ranges.EMPTY).containsAll(r) }
