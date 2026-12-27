package app.notetaking.domain.shape

import app.notetaking.domain.geometry.Affine
import kotlin.math.*

/**
 * A quick shape that is still held by the pen (INK-10). The end of a line follows the pen. Of every other shape the
 * corner next to the pen follows, and the opposite corner stays where it is. Squares keep their proportions. A circle
 * always goes from the pen to the point on its opposite side, which stays.
 * [px], [py]: where the pen was when it took hold of the shape.
 */
class HeldShape(private val start: Recognized, px: Double, py: Double) {
    class Moved(val shape: Recognized, /** Whether the place that was asked for counted, for the guides. */ val usedX: Boolean, val usedY: Boolean)

    val isLine = start.kind == "line"
    private val isCircle = start.kind == "circle"
    private val even = start.kind == "square"
    private val round = start.kind == "circle" || start.kind == "ellipse"
    private val points = start.corners.chunked(2).map { (x, y) -> x.toDouble() to y.toDouble() }

    // The shape is stretched along its own sides. Round shapes have that direction in their transform already.
    private val turn = if (round) start.transform else if (start.kind == "rectangle" || start.kind == "square") Affine.rotate(tilt(atan2(points[1].second - points[0].second, points[1].first - points[0].first)), 0.0, 0.0) else Affine.IDENTITY
    private val back = turn.inverse()
    /** Edges can only line up with other things when they are level. */
    val isLevel = abs(turn.b) < 1e-9 && abs(turn.c) < 1e-9
    private val own = if (round) points else points.map { (x, y) -> back.x(x, y) to back.y(x, y) }
    private val x0 = own.minOf { it.first }; private val x1 = own.maxOf { it.first }; private val y0 = own.minOf { it.second }; private val y1 = own.maxOf { it.second }
    private val holdX = back.x(px, py); private val holdY = back.y(px, py)
    private val right = holdX >= (x0 + x1) / 2; private val low = holdY >= (y0 + y1) / 2

    // For a circle: from its middle to the pen, as long as its radius.
    private val outX: Double; private val outY: Double
    init {
        val dx = holdX - (x0 + x1) / 2; val dy = holdY - (y0 + y1) / 2; val far = hypot(dx, dy); val r = (x1 - x0) / 2
        outX = if (far < 1) r else dx / far * r; outY = if (far < 1) 0.0 else dy / far * r
    }

    /** Where the corner that follows the pen would be, before snapping. For a line: the pen itself. For a circle: the point next to the pen. */
    fun corner(x: Double, y: Double): Pair<Double, Double> {
        if (isLine) return x to y
        if (isCircle) return (x0 + x1) / 2 + outX + x - holdX to (y0 + y1) / 2 + outY + y - holdY
        val cx = (if (right) x1 else x0) + back.x(x, y) - holdX; val cy = (if (low) y1 else y0) + back.y(x, y) - holdY
        return turn.x(cx, cy) to turn.y(cx, cy)
    }

    /** The shape with its corner at (or as near as possible to) that place. */
    fun at(x: Double, y: Double): Moved {
        if (isLine) {
            val (sx, sy) = points[0]
            if (hypot(x - sx, y - sy) < SMALLEST) return Moved(start, false, false)
            return Moved(Recognized("line", listOf(start.corners[0], start.corners[1], x.roundToInt(), y.roundToInt())), true, true)
        }
        if (isCircle) {
            val ax = (x0 + x1) / 2 - outX; val ay = (y0 + y1) / 2 - outY; val d = hypot(x - ax, y - ay); if (d < SMALLEST) return Moved(start, false, false)
            val cx = (ax + x) / 2; val cy = (ay + y) / 2; val left = (cx - d / 2).roundToInt(); val top = (cy - d / 2).roundToInt(); val size = d.roundToInt()
            return Moved(Recognized("circle", listOf(left, top, left + size, top + size)), true, true)
        }
        val fixedX = if (right) x0 else x1; val fixedY = if (low) y0 else y1; val w = x1 - x0; val h = y1 - y0
        var kx = (if (right) back.x(x, y) - fixedX else fixedX - back.x(x, y)) / w; var ky = (if (low) back.y(x, y) - fixedY else fixedY - back.y(x, y)) / h
        var useX = true; var useY = true
        if (even) { useX = abs(kx - 1) > abs(ky - 1); useY = !useX; val k = if (useX) kx else ky; kx = k; ky = k }
        if (kx * w < SMALLEST || even && kx * h < SMALLEST) { kx = if (even) SMALLEST / min(w, h) else SMALLEST / w; useX = false }
        if (ky * h < SMALLEST || even && ky * w < SMALLEST) { ky = if (even) SMALLEST / min(w, h) else SMALLEST / h; useY = false }
        val out = own.flatMap { (a, b) ->
            val nx = fixedX + (a - fixedX) * kx; val ny = fixedY + (b - fixedY) * ky
            (if (round) listOf(nx, ny) else listOf(turn.x(nx, ny), turn.y(nx, ny))).map { it.roundToInt() }
        }
        return Moved(Recognized(start.kind, out, start.transform), useX, useY)
    }

    /** Which side is the first one does not matter, only how far the sides are from level. */
    private fun tilt(angle: Double) = angle - round(angle / (PI / 2)) * (PI / 2)

    private companion object { /** Two millimeters. Smaller shapes could not be seen or taken hold of. */ const val SMALLEST = 200.0 }
}
