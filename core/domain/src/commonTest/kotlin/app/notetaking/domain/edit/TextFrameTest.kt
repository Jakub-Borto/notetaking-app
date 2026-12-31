package app.notetaking.domain.edit

import app.notetaking.domain.geometry.IntRect
import kotlin.test.*

class TextFrameTest {
    private val box = IntRect(3000, 4000, 9000, 6000); private val page = IntRect(0, 0, 21000, 29700)
    /** A text that needs an area of 6 million: narrower means taller. */
    private fun needed(w: Int) = 6_000_000 / w
    private fun size(sides: String, dx: Int, dy: Int, b: IntRect = box, tall: Int = 0, limit: IntRect? = page) = TextFrame.resize(b, tall, sides, dx, dy, limit, ::needed)

    @Test fun `TXT-5 the sides change the width and the lines break anew`() {
        assertEquals(IntRect(3000, 4000, 11000, 4750), size("e", 2000, 500).box); assertEquals(IntRect(1000, 4000, 9000, 4750), size("w", -2000, 0).box)
        // Narrower, but never too narrow, and as tall as the text needs then.
        assertEquals(IntRect(3000, 4000, 4200, 9000), size("e", -20000, 0).box); assertEquals(IntRect(7800, 4000, 9000, 9000), size("w", 20000, 0).box)
    }

    @Test fun `TXT-5 taller and shorter, but never shorter than the text`() {
        size("s", 700, 1500).let { assertEquals(IntRect(3000, 4000, 9000, 7500), it.box); assertEquals(3500, it.tall) }; size("n", 0, -1500).let { assertEquals(IntRect(3000, 2500, 9000, 6000), it.box); assertEquals(3500, it.tall) }
        // At its smallest it follows the text again.
        size("s", 0, -5000).let { assertEquals(IntRect(3000, 4000, 9000, 5000), it.box); assertEquals(0, it.tall) }; size("n", 0, 5000).let { assertEquals(IntRect(3000, 5000, 9000, 6000), it.box); assertEquals(0, it.tall) }
        // A chosen height stays when only the width changes, until the text needs more.
        assertEquals(3500, size("e", 1000, 0, tall = 3500).box.height); assertEquals(5000, size("e", -20000, 0, tall = 3500).box.height)
    }

    @Test fun `TXT-5 the corners change both, and nothing leaves the page`() {
        assertEquals(IntRect(3000, 4000, 10000, 7000), size("se", 1000, 1000).box); assertEquals(IntRect(2000, 3000, 9000, 6000), size("nw", -1000, -1000).box)
        assertEquals(IntRect(0, 0, 9000, 6000), size("nw", -9000, -9000).box); assertEquals(IntRect(3000, 4000, 21000, 29700), size("se", 90000, 90000).box); assertEquals(IntRect(-6000, 4000, 9000, 4400), size("w", -9000, 0, limit = null).box)
        // What already is outside is not pulled in.
        val out = IntRect(-500, 4000, 6000, 6000); assertEquals(-500, size("w", -300, 0, out).box.x0); assertEquals(-200, size("w", 300, 0, out).box.x0)
    }

    @Test fun `TXT-5 what a press grabs, and the text keeps the inside`() {
        fun at(x: Int, y: Int, w: Int = 6000, h: Int = 2000) = TextFrame.at(x.toDouble(), y.toDouble(), w, h, 400.0)
        assertEquals("e", at(6000, 1000)); assertEquals("w", at(-300, 1000)); assertEquals("n", at(3000, 0)); assertEquals("s", at(3000, 2200)); assertEquals("se", at(6100, 2100)); assertEquals("nw", at(100, 100))
        assertEquals("", at(1500, -200)); assertEquals("", at(1500, 60)); assertNull(at(1500, 400)); assertNull(at(3000, 1000)); assertNull(at(330, 1000), "The first letter")
        // A box with one line has no room for the corners, and its sides are easy to grab.
        assertEquals("e", at(6000, 100, h = 1000)); assertEquals(4, TextFrame.handles(6000, 1000).size); assertEquals(8, TextFrame.handles(6000, 2000).size)
    }

    @Test fun `TXT-5 a part of the box always stays on the page`() {
        assertEquals(100.0 to -200.0, TextFrame.keep(box, page, 100.0, -200.0, false)); assertEquals(-8000.0 to -5200.0, TextFrame.keep(box, page, -50000.0, -50000.0, false)); assertEquals(17000.0 to 24900.0, TextFrame.keep(box, page, 50000.0, 50000.0, false))
        assertEquals(17000.0 to 50000.0, TextFrame.keep(box, page, 50000.0, 50000.0, true), "An endless page grows"); val gone = IntRect(30000, 0, 31000, 1000); assertEquals(0.0, TextFrame.keep(gone, page, 0.0, 0.0, false).first, "It is not moved by just pressing it")
    }

    @Test fun `TXT-5 rounding is no chosen height`() { assertEquals(0, TextFrame.chosen(1092, 1092)); assertEquals(0, TextFrame.chosen(1100, 1092)); assertEquals(0, TextFrame.chosen(900, 1092)); assertEquals(2500, TextFrame.chosen(2500, 1092)) }
}
