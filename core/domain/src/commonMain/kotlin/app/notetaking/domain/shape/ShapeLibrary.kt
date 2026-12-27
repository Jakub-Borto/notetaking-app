package app.notetaking.domain.shape

import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.model.Shape
import kotlin.math.*

/** One entry of the shapes panel. [lines] are drawn in a box from 0 to 1 and stretched to where the user drags. */
class ShapeKind(
    val key: String, val label: String,
    /** Points the user can drag after placing it, in the box from 0 to 1. */
    val corners: List<Pair<Double, Double>>,
    /** Keeps its proportions while it is being placed, such as a circle. */
    val even: Boolean = false,
    /** Turns the corners into lines. Each line is a list of points. */
    val lines: (List<Pair<Double, Double>>) -> List<List<Pair<Double, Double>>>,
)

class ShapeSet(val title: String, val shapes: List<ShapeKind>)

/** All built-in shapes, as data. A new set is one more entry in [SETS] (OBJ-6). */
object ShapeLibrary {
    private fun polygon(key: String, label: String, vararg p: Double, even: Boolean = false) =
        ShapeKind(key, label, p.toList().chunked(2).map { it[0] to it[1] }, even) { c -> listOf(c + c.first()) }
    private fun regular(key: String, label: String, n: Int, start: Double = -PI / 2) =
        polygon(key, label, *(0 until n).flatMap { listOf(.5 + .5 * cos(start + 2 * PI * it / n), .5 + .5 * sin(start + 2 * PI * it / n)) }.toDoubleArray(), even = true)
    private fun star(key: String, label: String, n: Int, inner: Double) =
        polygon(key, label, *(0 until 2 * n).flatMap { val r = if (it % 2 == 0) .5 else .5 * inner; val a = -PI / 2 + PI * it / n; listOf(.5 + r * cos(a), .5 + r * sin(a)) }.toDoubleArray(), even = true)

    /** An ellipse through the box between two corners, optionally only a part of it. */
    private fun oval(a: Pair<Double, Double>, b: Pair<Double, Double>, from: Double = 0.0, to: Double = 2 * PI) = List(ROUND + 1) {
        val t = from + (to - from) * it / ROUND
        (a.first + b.first) / 2 + (b.first - a.first) / 2 * cos(t) to (a.second + b.second) / 2 + (b.second - a.second) / 2 * sin(t)
    }
    /** The two short lines at the end of an arrow. Their length depends on the arrow, up to a limit. */
    private fun head(a: Pair<Double, Double>, b: Pair<Double, Double>, size: Double = .28): List<Pair<Double, Double>> {
        val dx = b.first - a.first; val dy = b.second - a.second
        val length = hypot(dx, dy).coerceAtLeast(1e-9); val s = min(length * size, 450.0)
        val ux = dx / length; val uy = dy / length
        return listOf(b.first - s * (ux * C + uy * S) to b.second - s * (uy * C - ux * S), b, b.first - s * (ux * C - uy * S) to b.second - s * (uy * C + ux * S))
    }
    private fun arrow(a: Pair<Double, Double>, b: Pair<Double, Double>) = listOf(listOf(a, b), head(a, b))
    private const val ROUND = 96
    private val C = cos(.5); private val S = sin(.5)

    val SETS = listOf(
        ShapeSet("Basic and triangles", listOf(
            ShapeKind("line", "Line", listOf(0.0 to 1.0, 1.0 to 0.0)) { listOf(it) },
            polygon("rectangle", "Rectangle", 0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0),
            polygon("square", "Square", 0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0, even = true),
            ShapeKind("ellipse", "Ellipse", listOf(0.0 to 0.0, 1.0 to 1.0)) { (a, b) -> listOf(oval(a, b)) },
            ShapeKind("circle", "Circle", listOf(0.0 to 0.0, 1.0 to 1.0), even = true) { (a, b) -> listOf(oval(a, b)) },
            polygon("triangle", "Triangle with equal sides", .5, 0.0, 1.0, .866, 0.0, .866, even = true),
            polygon("triangle-right", "Right-angled triangle", 0.0, 0.0, 1.0, 1.0, 0.0, 1.0),
            polygon("triangle-right-2", "Right-angled triangle, mirrored", 1.0, 0.0, 1.0, 1.0, 0.0, 1.0),
            polygon("triangle-isosceles", "Triangle with two equal sides", .5, 0.0, 1.0, 1.0, 0.0, 1.0),
            polygon("triangle-tall", "Tall triangle", .5, 0.0, .8, 1.0, .2, 1.0),
            polygon("triangle-obtuse", "Obtuse triangle", 1.0, 0.0, .62, 1.0, 0.0, 1.0),
            polygon("triangle-scalene", "Triangle with different sides", .28, 0.0, 1.0, 1.0, 0.0, 1.0),
            polygon("triangle-down", "Triangle pointing down", 0.0, 0.0, 1.0, 0.0, .5, 1.0),
        )),
        ShapeSet("Polygons, stars, arrows", listOf(
            polygon("diamond", "Diamond", .5, 0.0, 1.0, .5, .5, 1.0, 0.0, .5),
            polygon("parallelogram", "Parallelogram", .25, 0.0, 1.0, 0.0, .75, 1.0, 0.0, 1.0),
            polygon("trapezoid", "Trapezoid", .22, 0.0, .78, 0.0, 1.0, 1.0, 0.0, 1.0),
            regular("pentagon", "Pentagon", 5), regular("hexagon", "Hexagon", 6, 0.0), regular("octagon", "Octagon", 8, PI / 8),
            star("star-5", "Star", 5, .4), star("star-6", "Star with 6 points", 6, .58),
            ShapeKind("arrow", "Arrow", listOf(0.0 to .5, 1.0 to .5)) { (a, b) -> arrow(a, b) },
            ShapeKind("arrow-both", "Arrow in both directions", listOf(0.0 to .5, 1.0 to .5)) { (a, b) -> listOf(listOf(a, b), head(a, b), head(b, a)) },
            polygon("arrow-block", "Block arrow", 0.0, .3, .6, .3, .6, 0.0, 1.0, .5, .6, 1.0, .6, .7, 0.0, .7),
        )),
        ShapeSet("Axes and solids", listOf(
            ShapeKind("axes", "Axes", listOf(0.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0)) { (y, o, x) -> arrow(o, y) + arrow(o, x) },
            ShapeKind("axes-cross", "Axes with four quadrants", listOf(0.0 to 0.0, 1.0 to 1.0)) { (a, b) ->
                val mx = (a.first + b.first) / 2; val my = (a.second + b.second) / 2
                arrow(mx to b.second, mx to a.second) + arrow(a.first to my, b.first to my)
            },
            ShapeKind("axes-3d", "Axes in 3D", listOf(.4 to 0.0, .4 to .6, 1.0 to .6, 0.0 to 1.0)) { (z, o, y, x) -> arrow(o, z) + arrow(o, y) + arrow(o, x) },
            ShapeKind("cube", "Cube", listOf(0.0 to .3, .7 to 1.0, 1.0 to 0.0), even = true) { (a, b, c) ->
                val dx = c.first - b.first; val dy = c.second - a.second
                val p = listOf(a, b.first to a.second, b, a.first to b.second)
                fun back(q: Pair<Double, Double>) = q.first + dx to q.second + dy
                listOf(p + p.first(), listOf(p[0], back(p[0]), back(p[1]), p[1]), listOf(back(p[1]), back(p[2]), p[2]))
            },
            ShapeKind("cylinder", "Cylinder", listOf(0.0 to 0.0, 1.0 to 1.0)) { (a, b) ->
                val h = (b.second - a.second) * .12
                listOf(oval(a, b.first to a.second + 2 * h), listOf(a.first to a.second + h, a.first to b.second - h) + oval(b.first to b.second - 2 * h, a.first to b.second, 0.0, PI) + listOf(b.first to b.second - h, b.first to a.second + h))
            },
            ShapeKind("cone", "Cone", listOf(0.0 to 0.0, 1.0 to 1.0)) { (a, b) ->
                val h = (b.second - a.second) * .12; val top = (a.first + b.first) / 2 to a.second
                listOf(oval(a.first to b.second - 2 * h, b), listOf(a.first to b.second - h, top, b.first to b.second - h))
            },
            ShapeKind("sphere", "Sphere", listOf(0.0 to 0.0, 1.0 to 1.0), even = true) { (a, b) ->
                val h = (b.second - a.second) * .13; val m = (a.second + b.second) / 2
                listOf(oval(a, b), oval(a.first to m - h, b.first to m + h))
            },
            ShapeKind("pyramid", "Pyramid", listOf(.5 to 0.0, 0.0 to .82, .6 to 1.0, 1.0 to .7)) { (t, a, b, c) -> listOf(listOf(t, a, b, c, t), listOf(t, b)) },
        )),
    )

    private val byKey = SETS.flatMap { it.shapes }.associateBy { it.key }
    fun kind(key: String): ShapeKind? = byKey[key]

    /** Corners for a shape that is dragged from one point to another. */
    fun place(kind: ShapeKind, x0: Int, y0: Int, x1: Int, y1: Int): List<Int> {
        if (kind.key in STRAIGHT) return listOf(x0, y0, x1, y1)
        var w = (x1 - x0).toDouble(); var h = (y1 - y0).toDouble()
        if (kind.even) { val s = max(abs(w), abs(h)); w = if (w < 0) -s else s; h = if (h < 0) -s else s }
        return kind.corners.flatMap { (x, y) -> listOf((x0 + x * w).roundToInt(), (y0 + y * h).roundToInt()) }
    }
    val STRAIGHT = setOf("line", "arrow", "arrow-both")

    /** The lines of a placed shape, with an even thickness. */
    fun lines(s: Shape): List<InkPoints> {
        val c = s.corners.chunked(2).map { it[0].toDouble() to it[1].toDouble() }
        // Shapes made by a newer version are shown as a plain outline instead of disappearing.
        val k = kind(s.kind)?.takeIf { it.corners.size == c.size }
        val lines = k?.lines?.invoke(c) ?: listOf(if (c.size > 1) c + c.first() else c)
        return lines.map { l -> InkPoints(IntArray(l.size) { l[it].first.roundToInt() }, IntArray(l.size) { l[it].second.roundToInt() }, IntArray(l.size) { s.width }) }
    }
}
