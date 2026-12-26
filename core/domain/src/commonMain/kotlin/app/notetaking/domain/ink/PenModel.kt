package app.notetaking.domain.ink

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.math.pow

@Serializable
data class PenSettings(
    @ProtoNumber(1) val id: String,
    @ProtoNumber(2) val name: String,
    /** ARGB */
    @ProtoNumber(3) val color: Int,
    /** Thickness at normal pressure, in 1/100 mm. */
    @ProtoNumber(4) val width: Int,
)

val DEFAULT_PENS = listOf(
    PenSettings("black", "Black pen", 0xFF1B2233.toInt(), 45),
    PenSettings("blue", "Blue pen", 0xFF2456D6.toInt(), 55),
    PenSettings("red", "Red pen", 0xFFD0342C.toInt(), 80),
)

object Pressure {
    /**
     * Turns pressure (0..1) into a thickness. [sensitivity] 0 gives an even line, 1 the strongest difference.
     * Normal writing pressure on an S Pen is around 0.35 and gives exactly the thickness of the pen.
     */
    fun width(base: Int, pressure: Float, sensitivity: Float): Float {
        val p = pressure.coerceIn(0.02f, 1f)
        val factor = (p / 0.35f).pow(0.75f * sensitivity)
        return (base * factor).coerceIn(base * 0.25f, base * 2.6f)
    }
}

/**
 * Collects the points of the stroke that is being drawn. All memory is reserved up front:
 * adding a point creates no objects (CLAUDE.md, "No new objects while the pen is down").
 */
class StrokeBuffer(private val capacity: Int = 60_000) {
    val x = IntArray(capacity)
    val y = IntArray(capacity)
    val width = IntArray(capacity)

    /** Points before this index never change again, so another thread may draw them. */
    @kotlin.concurrent.Volatile var size = 0
        private set
    private var smooth = 0f

    fun clear() { size = 0 }

    /** Returns false when the point was too close to the previous one to matter. */
    fun add(px: Float, py: Float, w: Float): Boolean {
        val n = size
        if (n == capacity) return false
        val nx = roundToInt(px); val ny = roundToInt(py)
        if (n > 0) {
            val dx = nx - x[n - 1]; val dy = ny - y[n - 1]
            // Closer than 0.08 mm is the shaking of the hand and the noise of the screen.
            if (dx * dx + dy * dy < MIN_DISTANCE * MIN_DISTANCE) return false
        }
        // Pressure arrives in steps. A light average keeps the edge of the line smooth.
        smooth = if (n == 0) w else smooth * 0.6f + w * 0.4f
        x[n] = nx; y[n] = ny; width[n] = maxOf(1, roundToInt(smooth))
        size = n + 1
        return true
    }

    fun toPoints(): InkPoints { val n = size; return InkPoints(x.copyOf(n), y.copyOf(n), width.copyOf(n)) }

    private fun roundToInt(v: Float) = kotlin.math.floor(v + 0.5f).toInt()

    private companion object { const val MIN_DISTANCE = 8 }
}
