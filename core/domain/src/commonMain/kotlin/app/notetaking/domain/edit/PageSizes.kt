package app.notetaking.domain.edit

import app.notetaking.domain.geometry.A4_HEIGHT
import app.notetaking.domain.geometry.A4_WIDTH
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.PageState
import kotlin.math.abs

/** Sizes that pull at an edge while a page is resized: those of A4 and of the other pages of the note (PAGE-13). */
class PageSizes(private val widths: List<Size>, private val heights: List<Size>) {
    class Size(val value: Int, val name: String)
    /** [match]: what the page is equal to now, in words, or null. */
    class Pulled(val rect: IntRect, val match: String?)

    /** [distance]: in units. Farther away nothing pulls, so every other size stays possible. */
    fun pull(page: PageState, sides: String, dx: Int, dy: Int, distance: Double): Pulled {
        val free = Edits.dragged(page, sides, dx, dy)
        fun near(sizes: List<Size>, now: Int) = sizes.minByOrNull { abs(it.value - now) }?.takeIf { abs(it.value - now) <= distance }
        val w = if ('w' in sides || 'e' in sides) near(widths, free.width) else null; val h = if ('n' in sides || 's' in sides) near(heights, free.height) else null
        // Once more through the same limits: an edge never moves into the slide, also not when something pulls.
        val r = Edits.dragged(page.copy(rect = free), sides, w?.let { if ('w' in sides) free.width - it.value else it.value - free.width } ?: 0, h?.let { if ('n' in sides) free.height - it.value else it.value - free.height } ?: 0)
        val words = listOfNotNull(w?.takeIf { it.value == r.width }?.let { "as wide as ${it.name}" }, h?.takeIf { it.value == r.height }?.let { "as high as ${it.name}" })
        return Pulled(r, words.joinToString(", ").ifEmpty { null })
    }

    companion object {
        /** With the same distance A4 wins, then the page closest to this one. */
        fun of(pages: List<PageState>, page: PageState): PageSizes {
            val at = pages.indexOfFirst { it.id == page.id }
            val others = pages.withIndex().filter { it.value.id != page.id }.sortedBy { abs(it.index - at) }
            fun sizes(a4: List<Size>, of: (IntRect) -> Int) = (a4 + others.map { Size(of(it.value.rect), "page ${it.index + 1}") }).distinctBy { it.value }
            return PageSizes(sizes(listOf(Size(A4_WIDTH, "A4"), Size(A4_HEIGHT, "A4 on its side"))) { it.width }, sizes(listOf(Size(A4_HEIGHT, "A4"), Size(A4_WIDTH, "A4 on its side"))) { it.height })
        }
    }
}
