package app.notetaking.domain.ink

import kotlin.math.*

/** Receives the outline as closed polygons that all turn the same way. Fill them with the non-zero rule. */
interface PathSink {
    fun moveTo(x: Float, y: Float)
    fun lineTo(x: Float, y: Float)
    fun close()
}

/**
 * The one function that turns points into the shape of the ink. The tablet, the laptop and the PDF export
 * all use it, so ink looks the same everywhere (INK-7).
 *
 * It keeps its buffers, so drawing creates no objects. An instance belongs to one thread.
 */
class InkOutline(capacity: Int = 4096) {
    private var sx = FloatArray(capacity)
    private var sy = FloatArray(capacity)
    private var sr = FloatArray(capacity)
    private var n = 0
    /** Points of the right side of the current run, written backwards at the end. */
    private var bx = FloatArray(capacity)
    private var by = FloatArray(capacity)

    /** [tolerance]: how far the drawn shape may be from the ideal curve, in units. */
    fun build(p: InkPoints, sink: PathSink, tolerance: Float = DEFAULT_TOLERANCE) = build(p.x, p.y, p.width, p.size, 0, p.size, sink, tolerance)

    /**
     * Draws the part of a stroke that belongs to the points [from] until [to], out of [count] points.
     * Parts next to each other fit together exactly, so a long stroke can be drawn piece by piece.
     *
     * The curve goes through the middle between neighbouring points and is pulled towards each point (quadratic B-spline).
     */
    fun build(x: IntArray, y: IntArray, w: IntArray, count: Int, from: Int, to: Int, sink: PathSink, tolerance: Float = DEFAULT_TOLERANCE) {
        n = 0
        if (from >= to) return
        var ax: Float; var ay: Float; var ar: Float
        if (from == 0) { ax = x[0].toFloat(); ay = y[0].toFloat(); ar = w[0] / 2f }
        else { ax = (x[from - 1] + x[from]) / 2f; ay = (y[from - 1] + y[from]) / 2f; ar = (w[from - 1] + w[from]) / 4f }
        sample(ax, ay, ar, true)
        var i = from
        while (i < to) {
            // Seen from far away, neighbouring points fall together. Leaving some out changes nothing that is visible.
            var j = i + 1
            if (tolerance > SKIP_FROM) while (j < to - 1 && abs(x[j] - x[i]) + abs(y[j] - y[i]) < tolerance) j++
            val last = j >= count
            val ex = if (last) x[i].toFloat() else (x[i] + x[j]) / 2f
            val ey = if (last) y[i].toFloat() else (y[i] + y[j]) / 2f
            val er = if (last) w[i] / 2f else (w[i] + w[j]) / 4f
            curve(ax, ay, ar, x[i].toFloat(), y[i].toFloat(), w[i] / 2f, ex, ey, er, tolerance)
            ax = ex; ay = ey; ar = er; i = j
        }
        sample(ax, ay, ar, true)
        finish(sink, tolerance)
    }

    /** Straight lines between the points, with round corners as wide as the line. For shapes. */
    fun buildStraight(p: InkPoints, sink: PathSink, tolerance: Float = DEFAULT_TOLERANCE) {
        n = 0
        for (i in 0 until p.size) sample(p.x[i].toFloat(), p.y[i].toFloat(), p.width[i] / 2f, true)
        finish(sink, tolerance)
    }

    private fun curve(ax: Float, ay: Float, ar: Float, cx: Float, cy: Float, cr: Float, ex: Float, ey: Float, er: Float, tolerance: Float) {
        val bend = hypot(ax - 2 * cx + ex, ay - 2 * cy + ey) / 4
        val steps = ceil(sqrt(bend / tolerance)).toInt().coerceIn(1, 24)
        for (i in 1..steps) {
            val t = i.toFloat() / steps; val u = 1 - t
            val p = u * u; val q = 2 * u * t; val s = t * t
            sample(p * ax + q * cx + s * ex, p * ay + q * cy + s * ey, p * ar + q * cr + s * er, false)
        }
    }

    private fun sample(x: Float, y: Float, r: Float, keep: Boolean) {
        if (n > 0 && abs(x - sx[n - 1]) + abs(y - sy[n - 1]) < MIN_STEP) {
            // Two points at the same place: keep the thicker one, so that a dot never vanishes.
            if (keep) sr[n - 1] = max(sr[n - 1], r)
            return
        }
        if (n == sx.size) { sx = sx.copyOf(n * 2); sy = sy.copyOf(n * 2); sr = sr.copyOf(n * 2); bx = bx.copyOf(n * 2); by = by.copyOf(n * 2) }
        sx[n] = x; sy[n] = y; sr[n] = r; n++
    }

    private fun finish(sink: PathSink, tolerance: Float) {
        if (n == 0) return
        circle(sx[0], sy[0], sr[0], sink, tolerance)
        if (n == 1) return
        circle(sx[n - 1], sy[n - 1], sr[n - 1], sink, tolerance)

        var back = 0
        var dx = sx[1] - sx[0]; var dy = sy[1] - sy[0]
        var length = hypot(dx, dy); dx /= length; dy /= length
        sink.moveTo(sx[0] + dy * sr[0], sy[0] - dx * sr[0])
        bx[0] = sx[0] - dy * sr[0]; by[0] = sy[0] + dx * sr[0]; back = 1
        for (i in 1 until n - 1) {
            var ex = sx[i + 1] - sx[i]; var ey = sy[i + 1] - sy[i]
            val next = hypot(ex, ey); ex /= next; ey /= next
            val r = sr[i]
            // The direction in the middle of the turn, long enough to reach both edges.
            var hx = dx + ex; var hy = dy + ey
            val dot = 1 + dx * ex + dy * ey
            // tan(half the angle) · r is how far the inner edge moves along the line. Past the end it would fold over.
            val fold = if (dot <= 0.35f) Float.MAX_VALUE else r * abs(dx * ey - dy * ex) / dot
            if (fold > min(length, next)) {
                sink.lineTo(sx[i] + dy * r, sy[i] - dx * r)
                sink.lineTo(sx[i] - dy * r, sy[i] + dx * r)
                closeRun(back, sink)
                circle(sx[i], sy[i], r, sink, tolerance)
                sink.moveTo(sx[i] + ey * r, sy[i] - ex * r)
                bx[0] = sx[i] - ey * r; by[0] = sy[i] + ex * r; back = 1
            } else {
                hx *= r / dot; hy *= r / dot
                sink.lineTo(sx[i] + hy, sy[i] - hx)
                bx[back] = sx[i] - hy; by[back] = sy[i] + hx; back++
            }
            dx = ex; dy = ey; length = next
        }
        val e = n - 1
        sink.lineTo(sx[e] + dy * sr[e], sy[e] - dx * sr[e])
        sink.lineTo(sx[e] - dy * sr[e], sy[e] + dx * sr[e])
        closeRun(back, sink)
    }

    private fun closeRun(back: Int, sink: PathSink) {
        for (i in back - 1 downTo 0) sink.lineTo(bx[i], by[i])
        sink.close()
    }

    private fun circle(x: Float, y: Float, r: Float, sink: PathSink, tolerance: Float) {
        if (r <= 0f) return
        val corners = if (tolerance >= r) 6 else (PI / acos(1 - tolerance / r)).toInt().coerceIn(6, 48) + 1
        // Turns the same way as the runs, so overlaps never cancel each other out.
        for (i in 0 until corners) {
            val a = 2 * PI.toFloat() * i / corners
            val cx = x + r * cos(a); val cy = y + r * sin(a)
            if (i == 0) sink.moveTo(cx, cy) else sink.lineTo(cx, cy)
        }
        sink.close()
    }

    companion object {
        /** 0.01 mm: far below what anyone can see, also when zoomed in. */
        const val DEFAULT_TOLERANCE = 1f
        private const val MIN_STEP = 0.5f
        private const val SKIP_FROM = 4f
    }
}
