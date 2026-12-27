package app.notetaking.domain.ink

import app.notetaking.domain.Ranges
import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.geometry.distanceToSegment
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Decides which places of a stroke stay. Called with a position on the page and the thickness there. */
fun interface Keep { fun keeps(x: Double, y: Double, width: Double): Boolean }

/**
 * Erased parts are stored as ranges on the original stroke. A place on a stroke is `point number · 65536 + fraction`.
 * Ranges from both devices are simply united, so nothing that was erased can come back (MERGE-3).
 */
object InkCut {
    const val ONE = 65536L

    /**
     * The parts of a stroke that do not pass [keep], cut at the exact crossing points (INK-4, PAGE-5).
     * [step]: the smallest gap that has to be noticed between two points, on the page.
     */
    fun removed(p: InkPoints, m: Affine, step: Double, keep: Keep): Ranges {
        if (p.size == 0) return Ranges.EMPTY
        val scale = m.scale
        fun ok(i: Int, t: Double): Boolean {
            val j = if (i + 1 < p.size) i + 1 else i
            val x = p.x[i] + (p.x[j] - p.x[i]).toDouble() * t; val y = p.y[i] + (p.y[j] - p.y[i]).toDouble() * t
            return keep.keeps(m.x(x, y), m.y(x, y), (p.width[i] + (p.width[j] - p.width[i]) * t) * scale)
        }
        val out = ArrayList<Long>()
        var before = ok(0, 0.0)
        if (!before) out += 0L
        for (i in 0 until p.size - 1) {
            val length = hypot((p.x[i + 1] - p.x[i]).toDouble(), (p.y[i + 1] - p.y[i]).toDouble()) * scale
            val steps = ceil(length / step).toInt().coerceIn(1, 100_000)
            var t0 = 0.0
            for (s in 1..steps) {
                val t1 = s.toDouble() / steps
                val now = ok(i, t1)
                if (now != before) {
                    var lo = t0; var hi = t1
                    repeat(24) { val mid = (lo + hi) / 2; if (ok(i, mid) == before) lo = mid else hi = mid }
                    // Both ends are the first and last place that is gone; what stays ends exactly at the crossing.
                    val at = i * ONE + (((if (before) hi else lo) * ONE).toLong()).coerceIn(0, ONE)
                    out += at
                    before = now
                }
                t0 = t1
            }
        }
        if (!before) out += (p.size - 1) * ONE
        var r = Ranges.EMPTY
        for (k in 0 until out.size / 2) if (out[2 * k + 1] >= out[2 * k]) r = r.plus(out[2 * k], out[2 * k + 1])
        return r
    }

    fun isAllGone(p: InkPoints, removed: Ranges) = pieces(p, removed).isEmpty()

    /** What is left of a stroke. The pieces keep the thickness they had. */
    fun pieces(p: InkPoints, removed: Ranges): List<InkPoints> {
        if (removed.isEmpty || p.size == 0) return if (p.size == 0) emptyList() else listOf(p)
        val end = (p.size - 1) * ONE
        val out = ArrayList<InkPoints>()
        var from = 0L
        fun piece(a: Long, b: Long) {
            // Less than a hundredth of the way between two points is a rounding rest, not ink.
            if (b < a || (b - a < ONE / 100 && end > 0)) return
            val xs = ArrayList<Int>(); val ys = ArrayList<Int>(); val ws = ArrayList<Int>()
            fun put(at: Long) {
                val i = (at / ONE).toInt(); val j = minOf(i + 1, p.size - 1); val t = (at % ONE).toDouble() / ONE
                val x = (p.x[i] + (p.x[j] - p.x[i]) * t).roundToInt(); val y = (p.y[i] + (p.y[j] - p.y[i]) * t).roundToInt()
                if (xs.isNotEmpty() && xs.last() == x && ys.last() == y) return
                xs += x; ys += y; ws += (p.width[i] + (p.width[j] - p.width[i]) * t).roundToInt().coerceAtLeast(1)
            }
            put(a)
            for (i in (a / ONE + 1)..(b / ONE)) if (i * ONE < b) put(i * ONE)
            if (b > a) put(b)
            out += InkPoints(xs.toIntArray(), ys.toIntArray(), ws.toIntArray())
        }
        for ((a, b) in removed.pairs()) { if (a > from) piece(from, a); from = maxOf(from, b) }
        if (from < end) piece(from, end)
        return out
    }

    /** The eraser moved from A to B. It removes the ink that it touches, including the thickness of the line. */
    fun eraser(ax: Double, ay: Double, bx: Double, by: Double, radius: Double) =
        Keep { x, y, w -> distanceToSegment(x, y, ax, ay, bx, by) > radius + w / 2 }

    fun insideOf(r: IntRect) = Keep { x, y, _ -> r.contains(x, y) }
}
