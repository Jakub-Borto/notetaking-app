package app.notetaking.domain.edit

import app.notetaking.domain.geometry.IntRect
import kotlin.math.*

/** A thin line that shows what something is aligned with (OBJ-7). */
data class Guide(val vertical: Boolean, val at: Int, val from: Int, val to: Int)

/**
 * What things can line up with. [beside] is on the pages before and after: only its left, middle and right count there.
 * [away]: the same for what is scrolled out of view. It only counts where nothing on the screen is close enough.
 */
class Targets(val here: List<IntRect>, val beside: List<IntRect> = emptyList(), val away: Targets? = null)

class Snapped(val dx: Double, val dy: Double, val guides: List<Guide>)

/**
 * Pulls things to 45-degree angles and to the edges and centers of what is near. It only works within a small
 * [distance], so every other place and angle stays possible.
 */
object Snap {
    /** Moves a box so that one of its edges or its center lines up. [xs], [ys]: which of its own places may snap. */
    fun box(x0: Double, y0: Double, x1: Double, y1: Double, targets: Targets, distance: Double, xs: DoubleArray = doubleArrayOf(x0, (x0 + x1) / 2, x1), ys: DoubleArray = doubleArrayOf(y0, (y0 + y1) / 2, y1)): Snapped {
        var bestX = Double.NaN; var atX = 0; var bestY = Double.NaN; var atY = 0; var forX: IntRect? = null; var forY: IntRect? = null
        /** Each direction on its own: what is found on the screen is not looked for anywhere else. */
        fun look(l: Targets, forColumn: Boolean, forRow: Boolean) {
            fun column(t: IntRect) { for (own in xs) for (at in intArrayOf(t.x0, t.centerX, t.x1)) { val d = at - own; if (abs(d) <= distance && (bestX.isNaN() || abs(d) < abs(bestX))) { bestX = d; atX = at; forX = t } } }
            for (t in l.here) {
                if (forColumn) column(t)
                if (forRow) for (own in ys) for (at in intArrayOf(t.y0, t.centerY, t.y1)) { val d = at - own; if (abs(d) <= distance && (bestY.isNaN() || abs(d) < abs(bestY))) { bestY = d; atY = at; forY = t } }
            }
            // Afterwards: with the same distance, what is on this page wins.
            if (forColumn) for (t in l.beside) column(t)
        }
        look(targets, true, true); targets.away?.let { look(it, bestX.isNaN(), bestY.isNaN()) }
        val dx = if (bestX.isNaN()) 0.0 else bestX; val dy = if (bestY.isNaN()) 0.0 else bestY
        return Snapped(dx, dy, listOfNotNull(
            forX?.let { Guide(true, atX, min(it.y0, floor(y0 + dy).toInt()), max(it.y1, ceil(y1 + dy).toInt())) },
            forY?.let { Guide(false, atY, min(it.x0, floor(x0 + dx).toInt()), max(it.x1, ceil(x1 + dx).toInt())) },
        ))
    }

    fun point(x: Double, y: Double, targets: Targets, distance: Double) = box(x, y, x, y, targets, distance, doubleArrayOf(x), doubleArrayOf(y))

    /** The end of a line: to other things first, and to straight angles, both when possible. */
    fun end(x0: Double, y0: Double, x: Double, y: Double, targets: Targets, distance: Double): Snapped {
        val s = point(x, y, targets, distance); val wide = distance * 1.5
        if (s.guides.isEmpty()) { val (lx, ly) = line(x0, y0, x, y, wide); return Snapped(lx - x, ly - y, s.guides) }
        // One direction is taken. In the other one the line can still become level or upright.
        val dx = if (s.guides.none { it.vertical } && abs(x - x0) <= wide && abs(y + s.dy - y0) > 4 * wide) x0 - x else s.dx
        val dy = if (s.guides.all { it.vertical } && abs(y - y0) <= wide && abs(x + s.dx - x0) > 4 * wide) y0 - y else s.dy
        return Snapped(dx, dy, s.guides)
    }

    /** The end of a line that starts at (x0, y0), turned to the next multiple of 45 degrees when it is close. */
    fun line(x0: Double, y0: Double, x: Double, y: Double, distance: Double): Pair<Double, Double> {
        val length = hypot(x - x0, y - y0); if (length == 0.0) return x to y
        val angle = atan2(y - y0, x - x0); val step = PI / 4; val nearest = round(angle / step) * step
        // Close means close on the screen, but never more than a few degrees.
        if (abs(sin(angle - nearest)) * length > distance || abs(angle - nearest) > 0.09) return x to y
        return x0 + length * cos(nearest) to y0 + length * sin(nearest)
    }

    /** The end of a line that is being drawn: level, upright or diagonal when it is only a few degrees off, however long it is. It stays next to the pen, and nothing else pulls. */
    fun drawn(x0: Double, y0: Double, x: Double, y: Double): Pair<Double, Double> {
        val a = atan2(y - y0, x - x0); val to = angle(a); if (to == a) return x to y
        val length = hypot(x - x0, y - y0) * cos(a - to); return x0 + length * cos(to) to y0 + length * sin(to)
    }

    fun angle(radians: Double): Double { val step = PI / 4; val nearest = round(radians / step) * step; return if (abs(radians - nearest) < 0.07) nearest else radians }
}
