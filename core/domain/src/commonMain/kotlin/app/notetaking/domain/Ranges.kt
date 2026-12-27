package app.notetaking.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlinx.serialization.protobuf.ProtoPacked

/**
 * A set of numbers, stored as separate ranges that include both ends: [from0, to0, from1, to1, ...], sorted.
 * Used for received operations (which can have gaps) and for the erased parts of a stroke.
 */
@Serializable
class Ranges(@ProtoNumber(1) @ProtoPacked val ends: LongArray = LongArray(0)) {
    val isEmpty get() = ends.isEmpty()
    val count get() = ends.size / 2

    operator fun contains(v: Long): Boolean {
        var lo = 0; var hi = count - 1
        while (lo <= hi) { val m = (lo + hi) / 2; if (v < ends[2 * m]) hi = m - 1 else if (v > ends[2 * m + 1]) lo = m + 1 else return true }
        return false
    }

    fun plus(from: Long, to: Long): Ranges = union(Ranges(longArrayOf(from, to)))

    fun union(o: Ranges): Ranges {
        if (o.isEmpty) return this
        if (isEmpty) return o
        val all = (pairs() + o.pairs()).sortedBy { it.first }
        val out = ArrayList<Long>()
        for ((a, b) in all) if (out.isNotEmpty() && a <= out.last() + 1) { if (b > out.last()) out[out.size - 1] = b } else { out += a; out += b }
        return Ranges(out.toLongArray())
    }

    /** What is in this set but not in [o]. */
    fun minus(o: Ranges): Ranges {
        val out = ArrayList<Long>()
        for ((a, b) in pairs()) {
            var at = a
            for ((c, d) in o.pairs()) { if (d < at) continue; if (c > b) break; if (c > at) { out += at; out += c - 1 }; at = d + 1 }
            if (at <= b) { out += at; out += b }
        }
        return Ranges(out.toLongArray())
    }

    fun containsAll(o: Ranges) = o.minus(this).isEmpty
    fun pairs(): List<Pair<Long, Long>> = List(count) { ends[2 * it] to ends[2 * it + 1] }
    val size: Long get() = pairs().sumOf { it.second - it.first + 1 }

    override fun equals(other: Any?) = other is Ranges && ends.contentEquals(other.ends)
    override fun hashCode() = ends.contentHashCode()
    override fun toString() = pairs().joinToString(prefix = "[", postfix = "]") { "${it.first}..${it.second}" }

    companion object { val EMPTY = Ranges() }
}
