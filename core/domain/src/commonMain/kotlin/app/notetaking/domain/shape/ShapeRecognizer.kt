package app.notetaking.domain.shape

import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.distanceToSegment
import app.notetaking.domain.ink.InkPoints
import kotlin.math.*

/** The clean shape a hand-drawn stroke was meant to be. */
class Recognized(val kind: String, val corners: List<Int>, val transform: Affine = Affine.IDENTITY)

/** Quick shapes (INK-10): line, triangle, rectangle, square, circle and ellipse. Null when it could be anything. */
object ShapeRecognizer {
    private class P(val x: Double, val y: Double)
    private fun P.to(o: P) = hypot(x - o.x, y - o.y)

    fun recognize(ink: InkPoints): Recognized? {
        if (ink.size < 2) return null
        val raw = calm(List(ink.size) { P(ink.x[it].toDouble(), ink.y[it].toDouble()) })
        val length = raw.zipWithNext { a, b -> a.to(b) }.sum()
        if (length < 600) return null
        val p = resample(raw, length, 96)
        val chord = p.first().to(p.last())
        val bend = p.maxOf { distanceToSegment(it.x, it.y, p.first().x, p.first().y, p.last().x, p.last().y) }
        if (chord > length * .93 && bend < chord * .06) return Recognized("line", listOf(p.first(), p.last()).ints())

        val w = p.maxOf { it.x } - p.minOf { it.x }; val h = p.maxOf { it.y } - p.minOf { it.y }; val size = hypot(w, h)
        if (chord > size * .3) return null
        if (min(w, h) < size * .12) return null

        val round = ellipse(p)
        val corners = corners(p, size)
        if (corners.size == 3 && fits(p, corners, size)) return Recognized("triangle-scalene", corners.ints())
        if (corners.size == 4 && fits(p, corners, size)) rectangle(corners)?.let { return it }
        return round
    }

    /** Without the shaking of the hand, which makes a line look longer than it is. Both ends stay. */
    private fun calm(p: List<P>) = List(p.size) { i -> val r = min(4, min(i, p.size - 1 - i)); var x = 0.0; var y = 0.0; for (k in i - r..i + r) { x += p[k].x; y += p[k].y }; P(x / (2 * r + 1), y / (2 * r + 1)) }

    private fun List<P>.ints() = flatMap { listOf(it.x.roundToInt(), it.y.roundToInt()) }

    private fun resample(p: List<P>, length: Double, n: Int): List<P> {
        val out = ArrayList<P>(); out += p[0]; val step = length / (n - 1); var left = step
        for (i in 1 until p.size) {
            var a = p[i - 1]; val b = p[i]; var d = a.to(b)
            while (d >= left && d > 0) { val t = left / d; a = P(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t); out += a; d = a.to(b); left = step }
            left -= d
        }
        while (out.size < n) out += p.last()
        return out.take(n)
    }

    /** The corners of a closed line: the places that stay when everything nearly straight is left out. */
    private fun corners(p: List<P>, size: Double): List<P> {
        // Start at the place farthest from the middle, which is a corner when there are any.
        val cx = p.sumOf { it.x } / p.size; val cy = p.sumOf { it.y } / p.size
        val start = p.indices.maxBy { hypot(p[it].x - cx, p[it].y - cy) }
        val ring = p.drop(start) + p.take(start) + p[start]
        val keep = sortedSetOf(0, ring.size - 1)
        fun split(a: Int, b: Int) {
            if (b - a < 2) return
            val far = (a + 1 until b).maxBy { distanceToSegment(ring[it].x, ring[it].y, ring[a].x, ring[a].y, ring[b].x, ring[b].y) }
            if (distanceToSegment(ring[far].x, ring[far].y, ring[a].x, ring[a].y, ring[b].x, ring[b].y) > size * .085) { keep += far; split(a, far); split(far, b) }
        }
        val opposite = ring.indices.maxBy { ring[it].to(ring[0]) }
        keep += opposite; split(0, opposite); split(opposite, ring.size - 1)
        val found = keep.map { ring[it] }.dropLast(1).toMutableList()
        // Corners that are really one, and points in the middle of a side.
        var i = 0
        while (found.size > 3 && i < found.size) {
            val a = found[(i + found.size - 1) % found.size]; val b = found[i]; val c = found[(i + 1) % found.size]
            if (b.to(c) < size * .12 || distanceToSegment(b.x, b.y, a.x, a.y, c.x, c.y) < size * .06) { found.removeAt(i); i = 0 } else i++
        }
        return found
    }

    private fun fits(p: List<P>, c: List<P>, size: Double): Boolean =
        p.sumOf { q -> c.indices.minOf { i -> val a = c[i]; val b = c[(i + 1) % c.size]; distanceToSegment(q.x, q.y, a.x, a.y, b.x, b.y) } } / p.size < size * .028

    private fun rectangle(c: List<P>): Recognized? {
        for (i in 0..3) { val a = c[(i + 3) % 4]; val b = c[i]; val d = c[(i + 1) % 4]; val cos = ((a.x - b.x) * (d.x - b.x) + (a.y - b.y) * (d.y - b.y)) / (a.to(b) * b.to(d)); if (abs(cos) > .34) return null }
        val cx = c.sumOf { it.x } / 4; val cy = c.sumOf { it.y } / 4
        // The direction of the longer pair of sides, straightened when it is nearly level.
        val first = c[0].to(c[1]) + c[2].to(c[3]); val second = c[1].to(c[2]) + c[3].to(c[0])
        val (a, b) = if (first >= second) c[0] to c[1] else c[1] to c[2]
        var angle = atan2(b.y - a.y, b.x - a.x); var w = max(first, second) / 2; var h = min(first, second) / 2
        val level = round(angle / (PI / 2)) * (PI / 2)
        if (abs(angle - level) < .2) angle = level
        val square = h / w > .84
        if (square) { w = (w + h) / 2; h = w }
        val ux = cos(angle) * w / 2; val uy = sin(angle) * w / 2; val vx = -sin(angle) * h / 2; val vy = cos(angle) * h / 2
        var out = listOf(P(cx - ux - vx, cy - uy - vy), P(cx + ux - vx, cy + uy - vy), P(cx + ux + vx, cy + uy + vy), P(cx - ux + vx, cy - uy + vy))
        val top = out.indices.minBy { out[it].x + out[it].y }; out = out.drop(top) + out.take(top)
        return Recognized(if (square) "square" else "rectangle", out.ints())
    }

    private fun ellipse(p: List<P>): Recognized? {
        val cx = (p.maxOf { it.x } + p.minOf { it.x }) / 2; val cy = (p.maxOf { it.y } + p.minOf { it.y }) / 2
        var xx = 0.0; var yy = 0.0; var xy = 0.0
        for (q in p) { xx += (q.x - cx) * (q.x - cx); yy += (q.y - cy) * (q.y - cy); xy += (q.x - cx) * (q.y - cy) }
        var angle = atan2(2 * xy, xx - yy) / 2
        fun size(a: Double): Pair<Double, Double> { val c = cos(a); val s = sin(a); val u = p.map { (it.x - cx) * c + (it.y - cy) * s }; val v = p.map { -(it.x - cx) * s + (it.y - cy) * c }; return (u.max() - u.min()) / 2 to (v.max() - v.min()) / 2 }
        var (a, b) = size(angle)
        val level = round(angle / (PI / 2)) * (PI / 2)
        if (max(a, b) / min(a, b) < 1.25 || abs(angle - level) < .2) { angle = 0.0; val s = size(0.0); a = s.first; b = s.second }
        val c = cos(angle); val s = sin(angle)
        val error = p.sumOf { q -> val u = ((q.x - cx) * c + (q.y - cy) * s) / a; val v = (-(q.x - cx) * s + (q.y - cy) * c) / b; abs(hypot(u, v) - 1) } / p.size
        if (error > .1) return null
        val circle = min(a, b) / max(a, b) > .85
        if (circle) { a = (a + b) / 2; b = a }
        val box = listOf(cx - a, cy - b, cx + a, cy + b).map { it.roundToInt() }
        return Recognized(if (circle) "circle" else "ellipse", box, if (angle == 0.0) Affine.IDENTITY else Affine.rotate(angle, cx, cy))
    }
}
