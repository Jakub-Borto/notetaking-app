package app.notetaking.domain.edit

import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.TextBox
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The frame of a text box that is open for typing: what is grabbed where, and what size it gets (TXT-5). Everything is
 * in the units of the box itself, also when it is turned. Sides are "n", "e", "s", "w" and two of them for a corner.
 */
object TextFrame {
    /** The same as with the lasso. */
    const val MIN_WIDTH = 1200
    /** From which height or width on there is room for the corners. */
    private const val ROOM = 1500
    /** How far inside the edge still belongs to the frame. The text begins further in. */
    private const val EDGE = 200; private const val LINE = 110

    /** [tall]: the height that the user wants, or 0 when the box is as tall as its text. */
    class Size(val box: IntRect, val tall: Int)

    /** Where the handles are, from the top left corner of the box. */
    fun handles(w: Int, h: Int): List<Triple<String, Int, Int>> =
        listOf(Triple("e", w, h / 2), Triple("w", 0, h / 2), Triple("n", w / 2, 0), Triple("s", w / 2, h)) + if (h < ROOM) emptyList() else listOf(Triple("nw", 0, 0), Triple("ne", w, 0), Triple("se", w, h), Triple("sw", 0, h))

    /** What a press grabs: the sides of a handle, "" for moving the box, or null for the text inside. */
    fun at(x: Double, y: Double, w: Int, h: Int, reach: Double): String? {
        val inside = x >= 0 && y >= 0 && x <= w && y <= h; val depth = min(min(x, w - x), min(y, h - y))
        if (!inside || depth <= EDGE) { val near = handles(w, h).minBy { hypot(it.second - x, it.third - y) }; if (hypot(near.second - x, near.third - y) <= reach) return near.first }
        return if (!inside || depth <= LINE) "" else null
    }

    /** [b]: the box with the height that it is shown with. [limit]: the page, when it is not turned. [needed]: how tall the text is in a box of that width. Text is never cut off. */
    fun resize(b: IntRect, tall: Int, sides: String, dx: Int, dy: Int, limit: IntRect?, needed: (Int) -> Int): Size {
        var x0 = b.x0; var x1 = b.x1
        if ('w' in sides) { x0 = b.x0 + dx; if (limit != null) x0 = max(x0, min(limit.x0, b.x0)); x0 = min(x0, b.x1 - MIN_WIDTH) }
        if ('e' in sides) { x1 = b.x1 + dx; if (limit != null) x1 = min(x1, max(limit.x1, b.x1)); x1 = max(x1, b.x0 + MIN_WIDTH) }
        val text = needed(x1 - x0); var want = tall
        if ('n' in sides) want = b.y1 - (b.y0 + dy).let { if (limit != null) max(it, min(limit.y0, b.y0)) else it }
        if ('s' in sides) want = (b.y1 + dy).let { if (limit != null) min(it, max(limit.y1, b.y1)) else it } - b.y0
        val h = max(text, want)
        return Size(if ('n' in sides) IntRect(x0, b.y1 - h, x1, b.y1) else IntRect(x0, b.y0, x1, b.y0 + h), if (h > text) h else 0)
    }

    /** The height that somebody has chosen for a box that is opened again: more than its text needs. Rounding is no choice. */
    fun chosen(height: Int, needed: Int) = if (height > needed + TextBox.PAD_Y / 4) height else 0

    /** How far a box may be moved so that a part of it always stays on the page, where it can be grabbed again. */
    fun keep(b: IntRect, page: IntRect, dx: Double, dy: Double, bottomless: Boolean): Pair<Double, Double> {
        val mx = min(b.width, 1000); val my = min(b.height, 800)
        val x = dx.coerceIn(min(0.0, page.x0 + mx - b.x1.toDouble()), max(0.0, page.x1 - mx - b.x0.toDouble())); val low = min(0.0, page.y0 + my - b.y1.toDouble())
        return x to if (bottomless) max(dy, low) else dy.coerceIn(low, max(0.0, page.y1 - my - b.y0.toDouble()))
    }
}
