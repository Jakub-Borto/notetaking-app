package app.notetaking.domain.ink

import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.geometry.distanceToSegment
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Decides which places of a stroke stay. Called with a position on the page and the thickness there. */
fun interface Keep { fun keeps(x: Double, y: Double, width: Double): Boolean }

object InkCut {
    /**
     * Keeps the parts of a stroke that pass [keep] and cuts at the exact crossing points (INK-4, PAGE-5).
     * Returns null when nothing was cut. The pieces keep their thickness.
     *
     * [step]: the smallest gap that has to be noticed between two points.
     */
    fun cut(p: InkPoints, m: Affine, step: Double, keep: Keep): List<InkPoints>? {
        if (p.size == 0) return null
        val scale = m.scale
        fun ok(x: Double, y: Double, w: Double) = keep.keeps(m.x(x, y), m.y(x, y), w * scale)

        val pieces = ArrayList<InkPoints>()
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>(); val ws = ArrayList<Int>()
        fun put(x: Double, y: Double, w: Double) {
            val a = x.roundToInt(); val b = y.roundToInt()
            if (xs.isNotEmpty() && xs.last() == a && ys.last() == b) return
            xs += a; ys += b; ws += w.roundToInt().coerceAtLeast(1)
        }
        fun end() { if (xs.isNotEmpty()) pieces += InkPoints(xs.toIntArray(), ys.toIntArray(), ws.toIntArray()); xs.clear(); ys.clear(); ws.clear() }

        var cut = false
        var before = ok(p.x[0].toDouble(), p.y[0].toDouble(), p.width[0].toDouble())
        if (before) put(p.x[0].toDouble(), p.y[0].toDouble(), p.width[0].toDouble()) else cut = true
        for (i in 1 until p.size) {
            val ax = p.x[i - 1].toDouble(); val ay = p.y[i - 1].toDouble(); val aw = p.width[i - 1].toDouble()
            val dx = p.x[i] - ax; val dy = p.y[i] - ay; val dw = p.width[i] - aw
            val steps = ceil(hypot(dx, dy) * scale / step).toInt().coerceIn(1, 100_000)
            var t0 = 0.0
            for (s in 1..steps) {
                val t1 = s.toDouble() / steps
                val now = ok(ax + dx * t1, ay + dy * t1, aw + dw * t1)
                if (now != before) {
                    cut = true
                    var lo = t0; var hi = t1
                    repeat(24) { val mid = (lo + hi) / 2; if (ok(ax + dx * mid, ay + dy * mid, aw + dw * mid) == before) lo = mid else hi = mid }
                    val t = if (before) lo else hi
                    put(ax + dx * t, ay + dy * t, aw + dw * t)
                    if (before) end()
                    before = now
                }
                t0 = t1
            }
            if (before) put(p.x[i].toDouble(), p.y[i].toDouble(), p.width[i].toDouble())
        }
        end()
        return if (cut) pieces else null
    }

    /** The eraser moved from A to B. It removes the ink that it touches, including the thickness of the line. */
    fun eraser(ax: Double, ay: Double, bx: Double, by: Double, radius: Double) =
        Keep { x, y, w -> distanceToSegment(x, y, ax, ay, bx, by) > radius + w / 2 }

    fun insideOf(r: IntRect) = Keep { x, y, _ -> r.contains(x, y) }
}
