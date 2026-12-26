package app.notetaking.domain.geometry

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.math.*

/** One unit is 1/100 mm. Content coordinates never change (SPEC section 4). */
const val UNITS_PER_MM = 100
const val GRID = 5 * UNITS_PER_MM
const val A4_WIDTH = 21000
const val A4_HEIGHT = 29700

fun mm(value: Double): Int = (value * UNITS_PER_MM).roundToInt()

@Serializable
data class IntRect(@ProtoNumber(1) val x0: Int, @ProtoNumber(2) val y0: Int, @ProtoNumber(3) val x1: Int, @ProtoNumber(4) val y1: Int) {
    val width get() = x1 - x0
    val height get() = y1 - y0
    val centerX get() = (x0 + x1) / 2
    val centerY get() = (y0 + y1) / 2
    fun contains(x: Double, y: Double) = x >= x0 && x <= x1 && y >= y0 && y <= y1
    fun contains(o: IntRect) = o.x0 >= x0 && o.x1 <= x1 && o.y0 >= y0 && o.y1 <= y1
    fun overlaps(o: IntRect) = o.x0 < x1 && o.x1 > x0 && o.y0 < y1 && o.y1 > y0
    /** Like [overlaps], but boxes without an area (dots, straight lines) and touching edges count too. */
    fun touches(o: IntRect) = o.x0 <= x1 && o.x1 >= x0 && o.y0 <= y1 && o.y1 >= y0
    fun union(o: IntRect) = IntRect(min(x0, o.x0), min(y0, o.y0), max(x1, o.x1), max(y1, o.y1))
    fun grow(by: Int) = IntRect(x0 - by, y0 - by, x1 + by, y1 + by)
}

fun Iterable<IntRect>.unionAll(): IntRect? = reduceOrNull(IntRect::union)

/** x' = a·x + c·y + e, y' = b·x + d·y + f */
@Serializable
data class Affine(
    @ProtoNumber(1) val a: Double, @ProtoNumber(2) val b: Double, @ProtoNumber(3) val c: Double,
    @ProtoNumber(4) val d: Double, @ProtoNumber(5) val e: Double, @ProtoNumber(6) val f: Double,
) {
    fun x(px: Double, py: Double) = a * px + c * py + e
    fun y(px: Double, py: Double) = b * px + d * py + f
    val determinant get() = a * d - b * c
    /** How much thinner or thicker lines get on average. */
    val scale get() = sqrt(abs(determinant))

    /** First this one, then [next]. */
    fun then(next: Affine) = Affine(
        next.a * a + next.c * b, next.b * a + next.d * b,
        next.a * c + next.c * d, next.b * c + next.d * d,
        next.a * e + next.c * f + next.e, next.b * e + next.d * f + next.f,
    )

    fun inverse(): Affine {
        val q = determinant
        require(abs(q) > 1e-12) { "This transform cannot be undone" }
        return Affine(d / q, -b / q, -c / q, a / q, (c * f - d * e) / q, (b * e - a * f) / q)
    }

    fun bounds(r: IntRect): IntRect {
        if (this == IDENTITY) return r
        val xs = doubleArrayOf(x(r.x0.toDouble(), r.y0.toDouble()), x(r.x1.toDouble(), r.y0.toDouble()), x(r.x1.toDouble(), r.y1.toDouble()), x(r.x0.toDouble(), r.y1.toDouble()))
        val ys = doubleArrayOf(y(r.x0.toDouble(), r.y0.toDouble()), y(r.x1.toDouble(), r.y0.toDouble()), y(r.x1.toDouble(), r.y1.toDouble()), y(r.x0.toDouble(), r.y1.toDouble()))
        return IntRect(floor(xs.min()).toInt(), floor(ys.min()).toInt(), ceil(xs.max()).toInt(), ceil(ys.max()).toInt())
    }

    companion object {
        val IDENTITY = Affine(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        fun move(dx: Double, dy: Double) = Affine(1.0, 0.0, 0.0, 1.0, dx, dy)
        fun scale(sx: Double, sy: Double, aroundX: Double, aroundY: Double) = Affine(sx, 0.0, 0.0, sy, aroundX * (1 - sx), aroundY * (1 - sy))
        fun rotate(radians: Double, aroundX: Double, aroundY: Double): Affine {
            val c = cos(radians); val s = sin(radians)
            return Affine(c, s, -s, c, aroundX - c * aroundX + s * aroundY, aroundY - s * aroundX - c * aroundY)
        }
    }
}

/** Distance from a point to the segment between two points. */
fun distanceToSegment(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
    val dx = bx - ax; val dy = by - ay
    val length = dx * dx + dy * dy
    val t = if (length == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / length).coerceIn(0.0, 1.0)
    return hypot(px - ax - t * dx, py - ay - t * dy)
}

/** Even-odd test, used by the lasso. */
fun insidePolygon(px: Double, py: Double, xs: DoubleArray, ys: DoubleArray, count: Int = xs.size): Boolean {
    var inside = false
    var j = count - 1
    for (i in 0 until count) {
        if ((ys[i] > py) != (ys[j] > py) && px < (xs[j] - xs[i]) * (py - ys[i]) / (ys[j] - ys[i]) + xs[i]) inside = !inside
        j = i
    }
    return inside
}
