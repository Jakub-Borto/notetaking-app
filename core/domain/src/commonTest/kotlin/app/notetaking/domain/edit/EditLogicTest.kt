package app.notetaking.domain.edit

import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.model.RichText
import app.notetaking.domain.shape.ShapeRecognizer
import app.notetaking.domain.shape.ShapeLibrary
import kotlin.math.*
import kotlin.random.Random
import kotlin.test.*

class EditLogicTest {
    // ---- snapping
    @Test fun `OBJ-7 lines snap to every 45 degrees but other angles stay possible`() {
        for (k in 0..7) { val a = k * PI / 4; val (x, y) = Snap.line(0.0, 0.0, 10000 * cos(a + .02), 10000 * sin(a + .02), 400.0); assertEquals(0.0, sin(atan2(y, x) - a), 1e-9); assertEquals(10000.0, hypot(x, y), 1e-6) }
        val free = Snap.line(0.0, 0.0, 9000.0, 3000.0, 400.0); assertEquals(9000.0 to 3000.0, free)
    }

    @Test fun `OBJ-7 boxes snap to edges and centers of what is near and show a guide`() {
        val t = listOf(IntRect(1000, 1000, 3000, 2000))
        val s = Snap.box(1040.0, 5000.0, 2040.0, 5500.0, t, 80.0); assertEquals(-40.0, s.dx); assertEquals(0.0, s.dy); assertEquals(listOf(Guide(true, 1000, 1000, 5500)), s.guides)
        val c = Snap.box(1510.0, 5000.0, 2510.0, 5500.0, t, 80.0); assertEquals(-10.0, c.dx, "The centers line up")
        assertTrue(Snap.box(1200.0, 5000.0, 1300.0, 5500.0, t, 80.0).guides.isEmpty(), "Farther away nothing pulls")
    }

    // ---- quick shapes
    private val rnd = Random(5)
    private fun shaky(points: List<Pair<Double, Double>>, noise: Double): InkPoints { val p = points.map { (x, y) -> (x + rnd.nextDouble(-noise, noise)).roundToInt() to (y + rnd.nextDouble(-noise, noise)).roundToInt() }; return InkPoints(p.map { it.first }.toIntArray(), p.map { it.second }.toIntArray(), IntArray(p.size) { 45 }) }
    private fun along(corners: List<Pair<Double, Double>>, step: Double = 60.0) = corners.zipWithNext().flatMap { (a, b) -> val n = max(1, (hypot(b.first - a.first, b.second - a.second) / step).toInt()); List(n) { a.first + (b.first - a.first) * it / n to a.second + (b.second - a.second) * it / n } } + corners.last()
    private fun turn(p: List<Pair<Double, Double>>, a: Double) = p.map { (x, y) -> x * cos(a) - y * sin(a) + 9000 to x * sin(a) + y * cos(a) + 9000 }

    @Test fun `INK-10 hand-drawn shapes become clean ones, in every size and direction`() {
        val wrong = ArrayList<String>()
        repeat(300) { i ->
            val s = rnd.nextDouble(700.0, 5000.0); val a = rnd.nextDouble(-.12, .12); val gap = rnd.nextDouble(0.0, .06)
            val circle = List(70) { val t = 2 * PI * (1 - gap) * it / 69 + 1; s * cos(t) to s * sin(t) }
            val cases = mapOf(
                "line" to along(listOf(-s to 0.0, s to 0.0)),
                "rectangle" to along(listOf(-s to -s * .5, s to -s * .5, s to s * .5, -s to s * .5, -s to -s * .5 * (1 - 2 * gap))),
                "square" to along(listOf(-s to -s, s to -s, s to s, -s to s, -s to -s * (1 - 2 * gap))),
                "triangle-scalene" to along(listOf(0.0 to -s, s to s, -s to s, 0.0 to -s * (1 - gap))),
                "circle" to circle, "ellipse" to circle.map { (x, y) -> x to y * .55 },
            )
            for ((want, p) in cases) { val got = ShapeRecognizer.recognize(shaky(turn(p, a), s * .012))?.kind; if (got != want) wrong += "$want -> $got (size ${s.toInt()}, round $i)" }
        }
        assertTrue(wrong.size < 1800 * .03, "${wrong.size} of 1800 were not recognized:\n" + wrong.take(15).joinToString("\n"))
    }

    @Test fun `INK-10 handwriting does not become a shape`() {
        var shapes = 0
        repeat(200) { val n = rnd.nextInt(3, 7); val p = List(60) { val t = it / 60.0; t * 2500 + 9000 to 9000 + 300 * sin(t * PI * 2 * n) }; if (ShapeRecognizer.recognize(shaky(p, 8.0)) != null) shapes++ }
        assertEquals(0, shapes); assertNull(ShapeRecognizer.recognize(InkPoints.of(0, 0, 40, 100, 0, 40)), "A dot or a tiny dash stays as it is")
    }

    @Test fun `OBJ-4 OBJ-6 every shape can be placed in every direction`() {
        assertTrue(ShapeLibrary.SETS.flatMap { it.shapes }.count { "triangle" in it.key } >= 7, "Many kinds of triangles")
        for (k in ShapeLibrary.SETS.flatMap { it.shapes }) for ((dx, dy) in listOf(3000 to 2000, -3000 to 2000, 3000 to -2000, -3000 to -2000)) {
            val lines = ShapeLibrary.lines(app.notetaking.domain.model.Shape(k.key, ShapeLibrary.place(k, 5000, 5000, 5000 + dx, 5000 + dy), 1, 40)); assertTrue(lines.isNotEmpty(), k.key)
            val b = lines.map { it.bounds }.reduce(IntRect::union); assertTrue(b.width in 100..3500 && b.height <= 3500 || k.key in ShapeLibrary.STRAIGHT, "${k.key}: $b")
        }
        assertEquals(ShapeLibrary.SETS.flatMap { it.shapes }.size, ShapeLibrary.SETS.flatMap { it.shapes }.map { it.key }.toSet().size)
    }

    // ---- text
    @Test fun `TXT-1 formatting stays with its letters while typing`() {
        var t = RichText("Hello world"); t = TextEdits.style(t, 6, 11) { it.copy(bold = true) }
        t = TextEdits.typed(t, "Hello big world", Look()); assertEquals("world", t.text.substring(t.spans.single().from, t.spans.single().to))
        t = TextEdits.typed(t, "Hello big world!", TextEdits.lookAt(t, t.text.length)); assertEquals("world!", t.text.substring(t.spans.single().from, t.spans.single().to))
        t = TextEdits.typed(t, "big", Look()); assertTrue(t.spans.isEmpty())
        val rnd = Random(1); repeat(500) { val s = List(rnd.nextInt(12)) { "ab \n"[rnd.nextInt(4)] }.joinToString(""); t = TextEdits.typed(t, s, Look(rnd.nextBoolean())); assertEquals(s, t.text); assertTrue(t.spans.all { it.from < it.to && it.to <= s.length }) }
    }

    @Test fun `TXT-1 lists continue with Enter and end with an empty item`() {
        assertEquals("• one\n• " to 8, TextEdits.afterEnter("• one\n", 6)); assertEquals("1. a\n2. " to 8, TextEdits.afterEnter("1. a\n", 5)); assertEquals("• one\n" to 6, TextEdits.afterEnter("• one\n• \n", 9))
        assertEquals("1. a\n2. b", TextEdits.toggleList("a\nb", 0, 3, true).first); assertEquals("a\nb", TextEdits.toggleList("• a\n• b", 0, 7, false).first); assertEquals("x\n• a", TextEdits.toggleList("x\na", 2, 3, false).first)
    }

    // ---- looking things up
    @Test fun `PERF-3 the table of squares finds the same as looking at everything`() {
        val rnd = Random(8); val all = ArrayList<app.notetaking.domain.model.ObjectState>()
        val maker = app.notetaking.domain.model.OpMaker("d", app.notetaking.domain.model.HybridClock({ 1 }), 1)
        repeat(600) { i -> val x = rnd.nextInt(-20000, 20000); val y = rnd.nextInt(-20000, 20000); val c = app.notetaking.domain.model.Content(ink = app.notetaking.domain.model.Ink(1, app.notetaking.domain.model.Bytes(app.notetaking.domain.ink.InkCodec.encode(InkPoints.of(x, y, 30, x + rnd.nextInt(-9000, 9000), y + rnd.nextInt(-900, 900), 30))), 0))
            all += app.notetaking.domain.model.ObjectState("o$i").apply(maker.make(listOf(app.notetaking.domain.model.Draft("n", "p", "o$i", app.notetaking.domain.model.Change.ObjectAdd(i.toLong(), c))), "g")[0]) }
        val index = PageObjects(all)
        repeat(300) { val x = rnd.nextInt(-22000, 22000); val y = rnd.nextInt(-22000, 22000); val r = IntRect(x, y, x + rnd.nextInt(1, 6000), y + rnd.nextInt(1, 6000)); assertEquals(all.filter { it.bounds.touches(r) }.map { it.id }, index.near(r).map { it.id }) }
    }
}
