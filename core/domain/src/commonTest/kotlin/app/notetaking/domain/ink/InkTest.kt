package app.notetaking.domain.ink

import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect
import kotlin.math.*
import kotlin.random.Random
import kotlin.test.*

/** Draws the outline into a coarse picture, with the non-zero rule. */
class Raster(val r: IntRect, val cell: Int) : PathSink {
    val w = r.width / cell; val h = r.height / cell
    private val edges = ArrayList<FloatArray>()
    private var sx = 0f; private var sy = 0f; private var x = 0f; private var y = 0f
    override fun moveTo(x: Float, y: Float) { sx = x; sy = y; this.x = x; this.y = y }
    override fun lineTo(x: Float, y: Float) { edges += floatArrayOf(this.x, this.y, x, y); this.x = x; this.y = y }
    override fun close() = lineTo(sx, sy)
    fun winding(px: Float, py: Float): Int {
        var n = 0
        for ((ax, ay, bx, by) in edges) {
            if ((ay <= py) == (by <= py)) continue
            if (ax + (py - ay) / (by - ay) * (bx - ax) > px) n += if (by > ay) 1 else -1
        }
        return n
    }
    fun filled(px: Float, py: Float) = winding(px, py) != 0
}

class InkTest {
    /** The remaining pieces, or null when nothing was cut. */
    private fun cut(p: InkPoints, m: Affine, step: Double, keep: Keep) = InkCut.removed(p, m, step, keep).takeIf { !it.isEmpty }?.let { InkCut.pieces(p, it) }

    private fun random(rnd: Random, n: Int): InkPoints {
        var x = rnd.nextInt(20000); var y = rnd.nextInt(29000)
        return InkPoints(IntArray(n) { x += rnd.nextInt(-120, 121); x }, IntArray(n) { y += rnd.nextInt(-120, 121); y }, IntArray(n) { rnd.nextInt(10, 200) })
    }

    @Test fun `INK-2 the packed format returns exactly the same points`() {
        val rnd = Random(1)
        repeat(500) { val p = random(rnd, rnd.nextInt(0, 300)); assertEquals(p, InkCodec.decode(InkCodec.encode(p))) }
        val extreme = InkPoints.of(Int.MIN_VALUE, Int.MAX_VALUE, 1, Int.MAX_VALUE, Int.MIN_VALUE, Int.MAX_VALUE)
        assertEquals(extreme, InkCodec.decode(InkCodec.encode(extreme)))
    }

    @Test fun `INK-2 version 1 of the ink format stays readable`() {
        // From docs/ink-format.md. This text must never change.
        assertEquals("0103e807d00f5a0a0b0213000b", InkCodec.encode(InkPoints.of(500, 1000, 45, 505, 994, 46, 495, 994, 40)).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') })
    }

    @Test fun `ERR-8 damaged ink gives a clear error and never hangs`() {
        val good = InkCodec.encode(random(Random(3), 40))
        for (cut in good.indices) assertFailsWith<IllegalArgumentException> { InkCodec.decode(good.copyOf(cut)) }
    }

    @Test fun `INK-4 erasing the middle of a line leaves two pieces with unchanged thickness`() {
        val line = InkPoints(IntArray(101) { it * 100 }, IntArray(101) { 1000 }, IntArray(101) { 40 })
        val pieces = assertNotNull(cut(line, Affine.IDENTITY, 50.0, InkCut.eraser(5000.0, 900.0, 5000.0, 1100.0, 300.0)))
        assertEquals(2, pieces.size)
        assertEquals(0, pieces[0].x.first()); assertEquals(4680, pieces[0].x.last(), "The cut is exactly where the eraser touches the ink")
        assertEquals(5320, pieces[1].x.first()); assertEquals(10000, pieces[1].x.last())
        assertTrue(pieces.all { p -> p.width.all { it == 40 } })
    }

    @Test fun `INK-4 the eraser also finds a long line between two distant points`() {
        val line = InkPoints.of(0, 0, 40, 100_000, 0, 40)
        assertEquals(2, cut(line, Affine.IDENTITY, 100.0, InkCut.eraser(50_000.0, 0.0, 50_000.0, 0.0, 200.0))!!.size)
        assertNull(cut(line, Affine.IDENTITY, 100.0, InkCut.eraser(50_000.0, 500.0, 50_000.0, 500.0, 200.0)), "Ink that is not touched stays as it is")
    }

    @Test fun `INK-4 erasing works on a stroke that was moved and scaled`() {
        val m = Affine.scale(2.0, 2.0, 0.0, 0.0).then(Affine.move(1000.0, 500.0))
        val pieces = cut(InkPoints.of(0, 0, 40, 1000, 0, 40), m, 50.0, InkCut.eraser(2000.0, 500.0, 2000.0, 500.0, 160.0))!!
        assertEquals(listOf(400, 600), listOf(pieces[0].x.last(), pieces[1].x.first()))
    }

    @Test fun `MERGE-3 parts erased on both devices are all gone, in any order`() {
        val line = InkPoints(IntArray(101) { it * 100 }, IntArray(101) { 0 }, IntArray(101) { 40 })
        fun gone(x: Double) = InkCut.removed(line, Affine.IDENTITY, 50.0, InkCut.eraser(x, 0.0, x, 0.0, 280.0))
        val tablet = gone(3000.0); val laptop = gone(7000.0)
        assertEquals(tablet.union(laptop), laptop.union(tablet))
        assertEquals(listOf(0 to 2700, 3300 to 6700, 7300 to 10000), InkCut.pieces(line, tablet.union(laptop)).map { it.x.first() to it.x.last() })
        val everything = InkCut.removed(line, Affine.IDENTITY, 50.0) { _, _, _ -> false }
        assertTrue(InkCut.isAllGone(line, everything)); assertTrue(InkCut.isAllGone(InkPoints.of(5, 5, 9), InkCut.removed(InkPoints.of(5, 5, 9), Affine.IDENTITY, 9.0) { _, _, _ -> false }))
    }

    @Test fun `PAGE-5 ink is cut exactly at the page edge`() {
        val zigzag = InkPoints.of(-1000, 100, 30, 1000, 100, 30, 1000, 200, 30, -1000, 200, 30)
        val pieces = cut(zigzag, Affine.IDENTITY, 25.0, InkCut.insideOf(IntRect(0, 0, 500, 500)))!!
        assertEquals(2, pieces.size)
        for (p in pieces) { assertEquals(setOf(0, 500), setOf(p.x.first(), p.x.last())); assertTrue(p.x.all { it in 0..500 }) }
    }

    @Test fun `INK-7 the outline covers the whole stroke without holes, also in tight loops`() {
        val rnd = Random(7)
        repeat(60) { round ->
            val p = when (round % 3) {
                0 -> InkPoints(IntArray(80) { (2000 + 60 * cos(it * .5) + it * 6).toInt() }, IntArray(80) { (2000 + 60 * sin(it * .5)).toInt() }, IntArray(80) { 60 })
                1 -> random(rnd, 60)
                else -> InkPoints.of(0, 0, 80, 1000, 0, 80, 0, 10, 80, 1000, 20, 30)
            }
            val picture = Raster(p.bounds, 10)
            InkOutline().build(p, picture)
            // The middle of every curve piece must be covered, and so must places well inside the thickness.
            for (i in 1 until p.size - 1) {
                val x = (p.x[i - 1] + 6 * p.x[i] + p.x[i + 1]) / 8f; val y = (p.y[i - 1] + 6 * p.y[i] + p.y[i + 1]) / 8f
                val r = min(p.width[i], min(p.width[i - 1], p.width[i + 1])) * 0.4f
                for (a in 0..7) { val t = a * PI.toFloat() / 4; assertTrue(picture.filled(x + r * cos(t), y + r * sin(t)), "Hole in round $round at point $i") }
            }
        }
    }

    @Test fun `INK-7 the outline has the stored thickness`() {
        val picture = Raster(IntRect(0, 0, 10, 10), 1)
        InkOutline().build(InkPoints(IntArray(50) { it * 40 }, IntArray(50) { 0 }, IntArray(50) { 100 }), picture)
        for (x in 100..1800 step 100) { assertTrue(picture.filled(x + .5f, 49f) && picture.filled(x + .5f, -49f)); assertFalse(picture.filled(x + .5f, 51f) || picture.filled(x + .5f, -51f)) }
    }

    @Test fun `INK-2 more pressure gives a thicker line and sensitivity 0 an even one`() {
        val widths = (1..10).map { Pressure.width(50, it / 10f, 1f) }
        assertEquals(widths.sorted(), widths); assertTrue(widths.last() > widths.first() * 2)
        assertEquals(setOf(50f), (1..10).map { Pressure.width(50, it / 10f, 0f) }.toSet())
    }
}
