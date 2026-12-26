package app.notetaking.domain.ink

import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect

/**
 * The points of one stroke: position and line thickness, in 1/100 mm.
 * Pressure is never stored, only the thickness that came out of it (INK-2).
 */
class InkPoints(val x: IntArray, val y: IntArray, val width: IntArray) {
    init { require(x.size == y.size && x.size == width.size) { "Point lists differ in length" } }

    val size get() = x.size

    /** The box around the ink, including its thickness. */
    val bounds: IntRect by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (size == 0) return@lazy IntRect(0, 0, 0, 0)
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
        for (i in x.indices) {
            val r = (width[i] + 1) / 2
            if (x[i] - r < x0) x0 = x[i] - r
            if (y[i] - r < y0) y0 = y[i] - r
            if (x[i] + r > x1) x1 = x[i] + r
            if (y[i] + r > y1) y1 = y[i] + r
        }
        IntRect(x0, y0, x1, y1)
    }

    fun transformed(m: Affine): InkPoints {
        if (m == Affine.IDENTITY) return this
        val s = m.scale
        return InkPoints(
            IntArray(size) { kotlin.math.round(m.x(x[it].toDouble(), y[it].toDouble())).toInt() },
            IntArray(size) { kotlin.math.round(m.y(x[it].toDouble(), y[it].toDouble())).toInt() },
            IntArray(size) { maxOf(1, kotlin.math.round(width[it] * s).toInt()) },
        )
    }

    override fun equals(other: Any?) = other is InkPoints && x.contentEquals(other.x) && y.contentEquals(other.y) && width.contentEquals(other.width)
    override fun hashCode() = 31 * (31 * x.contentHashCode() + y.contentHashCode()) + width.contentHashCode()

    companion object {
        fun of(vararg triples: Int) = InkPoints(
            IntArray(triples.size / 3) { triples[it * 3] }, IntArray(triples.size / 3) { triples[it * 3 + 1] }, IntArray(triples.size / 3) { triples[it * 3 + 2] },
        )
    }
}

/** The packed form of [InkPoints]. The format is described in docs/ink-format.md and may only ever be extended. */
object InkCodec {
    const val VERSION = 1

    fun encode(p: InkPoints): ByteArray {
        val out = ByteWriter(p.size * 4 + 16)
        out.byte(VERSION)
        out.unsigned(p.size)
        var x = 0; var y = 0; var w = 0
        for (i in 0 until p.size) {
            out.signed(p.x[i].toLong() - x); out.signed(p.y[i].toLong() - y); out.signed(p.width[i].toLong() - w)
            x = p.x[i]; y = p.y[i]; w = p.width[i]
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): InkPoints {
        val input = ByteReader(bytes)
        val version = input.byte()
        require(version == VERSION) { "Ink format $version is newer than this app understands" }
        val n = input.unsigned()
        require(n >= 0 && n <= bytes.size) { "Damaged ink: $n points in ${bytes.size} bytes" }
        val xs = IntArray(n); val ys = IntArray(n); val ws = IntArray(n)
        var x = 0L; var y = 0L; var w = 0L
        for (i in 0 until n) {
            x += input.signed(); y += input.signed(); w += input.signed()
            xs[i] = x.toInt(); ys[i] = y.toInt(); ws[i] = w.toInt()
        }
        return InkPoints(xs, ys, ws)
    }
}

private class ByteWriter(capacity: Int) {
    private var data = ByteArray(capacity)
    private var size = 0
    fun byte(v: Int) { if (size == data.size) data = data.copyOf(size * 2); data[size++] = v.toByte() }
    fun unsigned(v: Int) = varint(v.toLong() and 0xFFFFFFFFL)
    /** Zigzag: small negative numbers stay small. */
    fun signed(v: Long) = varint((v shl 1) xor (v shr 63))
    private fun varint(value: Long) { var v = value; while (v and 0x7FL.inv() != 0L) { byte(((v and 0x7F) or 0x80).toInt()); v = v ushr 7 }; byte(v.toInt()) }
    fun toByteArray() = data.copyOf(size)
}

private class ByteReader(private val data: ByteArray) {
    private var at = 0
    fun byte(): Int { require(at < data.size) { "Damaged ink: it ends too early" }; return data[at++].toInt() and 0xFF }
    fun unsigned(): Int = varint().toInt()
    fun signed(): Long { val v = varint(); return (v ushr 1) xor -(v and 1) }
    private fun varint(): Long {
        var result = 0L; var shift = 0
        while (true) {
            val b = byte()
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            require(shift < 64) { "Damaged ink: a number is too long" }
        }
    }
}
