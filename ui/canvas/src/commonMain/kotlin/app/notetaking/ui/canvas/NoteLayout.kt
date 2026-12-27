package app.notetaking.ui.canvas

import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.model.Id
import app.notetaking.domain.model.PageState

/** A page and where its content point (0, 0) is in the note, in units. */
class PlacedPage(val page: PageState, val x: Int, val y: Int) {
    val rect get() = IntRect(x + page.rect.x0, y + page.rect.y0, x + page.rect.x1, y + page.rect.y1)
}

/** All pages below each other, centered. */
class NoteLayout(pages: List<PageState>, frozen: PlacedPage? = null) {
    val pages: List<PlacedPage>
    val height: Int
    val width: Int

    init {
        var y = 0
        this.pages = pages.map { p ->
            val r = p.rect
            val placed = PlacedPage(p, -r.x0 - r.width / 2, y - r.y0)
            y += r.height + GAP
            // While an edge is dragged, the opposite edge stays where it is (PAGE-3).
            if (frozen != null && frozen.page.id == p.id) PlacedPage(p, frozen.x, frozen.y) else placed
        }
        height = y - if (pages.isEmpty()) 0 else GAP
        width = pages.maxOfOrNull { it.rect.width } ?: 21000
    }

    fun find(id: Id) = pages.firstOrNull { it.page.id == id }
    /** The page at a place in the note, or null between pages. */
    fun at(x: Double, y: Double) = pages.firstOrNull { it.rect.contains(x, y) }

    companion object { const val GAP = 1200 }
}
