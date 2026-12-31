package app.notetaking.domain.study

import app.notetaking.domain.model.ScoredPoint
import kotlin.math.floor

/** The app calculates the score itself, so that the same marks always give the same score (GRADE-6). */
object Scoring {
    /** [marks]: 2 full, 1 partly, 0 none. From 0 to 10. */
    fun of(points: List<ScoredPoint>, marks: List<Int>): Int {
        val all = points.sumOf { it.score }; if (all <= 0) return 0
        // The tiny addition is for halves like 0.1 + 0.2, which a computer cannot write exactly.
        return floor(points.zip(marks).sumOf { (p, m) -> p.score * m / 2 } / all * 10 + 0.5 + 1e-9).toInt().coerceIn(0, 10)
    }
}
