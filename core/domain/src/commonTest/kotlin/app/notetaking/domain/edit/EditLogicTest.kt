package app.notetaking.domain.edit

import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.model.RichText
import app.notetaking.domain.model.*
import app.notetaking.domain.shape.HeldShape
import app.notetaking.domain.shape.Recognized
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

    @Test fun `OBJ-7 INK-10 a line that is drawn gets a straight angle, however long it is, and stays next to the pen`() {
        for (length in listOf(300.0, 5000.0, 40000.0)) for (k in 0..7) for (off in listOf(-.06, -.01, .01, .06)) {
            val a = k * PI / 4; val x = 1000 + length * cos(a + off); val y = 2000 + length * sin(a + off); val (sx, sy) = Snap.drawn(1000.0, 2000.0, x, y)
            assertEquals(0.0, sin(atan2(sy - 2000, sx - 1000) - a), 1e-9, "$k, $off"); assertTrue(cos(atan2(sy - 2000, sx - 1000) - a) > 0, "The same way"); assertTrue(hypot(sx - x, sy - y) <= length * .0601)
        }
        for (off in listOf(.08, .3, PI / 8)) { val x = 9000 * cos(off); val y = 9000 * sin(off); assertEquals(x to y, Snap.drawn(0.0, 0.0, x, y), "Other angles stay possible") }; assertEquals(5.0 to 5.0, Snap.drawn(5.0, 5.0, 5.0, 5.0))
    }

    @Test fun `OBJ-7 what is scrolled away only counts where nothing in view is close, each direction on its own`() {
        val seen = IntRect(4000, 9000, 9000, 9500); val far = IntRect(4060, -90000, 7060, -80000); val row = IntRect(50000, 10050, 60000, 10900); fun box(x: Double, t: Targets) = Snap.box(x, 10000.0, x + 3000, 10700.0, t, 80.0)
        assertEquals(4000.0, 4055 + box(4055.0, Targets(listOf(seen), away = Targets(listOf(far)))).dx, "Not to 4060, although that is closer"); assertEquals(4060.0, 4055 + box(4055.0, Targets(listOf(seen, far))).dx, "If both can be seen, the closer one")
        val s = box(4120.0, Targets(listOf(seen), away = Targets(listOf(far, row)))); assertEquals(-60.0, s.dx); assertEquals(50.0, s.dy); assertEquals(2, s.guides.size); assertEquals(-60.0, box(4120.0, Targets(emptyList(), away = Targets(emptyList(), listOf(far)))).dx, "Also on the page before")
        val both = box(4030.0, Targets(listOf(seen), away = Targets(listOf(row)))); assertEquals(-30.0, both.dx); assertEquals(50.0, both.dy)
    }

    @Test fun `OBJ-10 a duplicate lies next to the original, on the page and never exactly on something the same`() {
        val page = IntRect(0, 0, 21000, 29700); val none = { _: Int, _: Int -> false }
        assertEquals(500 to 500, Edits.beside(IntRect(3000, 3000, 6000, 5000), page, false, none)); assertEquals(-500 to 500, Edits.beside(IntRect(17000, 3000, 20800, 5000), page, false, none)); assertEquals(500 to -500, Edits.beside(IntRect(3000, 27000, 6000, 29500), page, false, none)); assertEquals(500 to 500, Edits.beside(IntRect(3000, 27000, 6000, 29500), page, true, none), "An endless page grows")
        assertEquals(-500 to -500, Edits.beside(IntRect(17000, 27000, 20800, 29500), page, false, none)); assertEquals(1000 to 1000, Edits.beside(IntRect(3000, 3000, 6000, 5000), page, false) { x, y -> abs(x) == 500 && abs(y) == 500 }); assertEquals(500 to 500, Edits.beside(page, page, false, none), "As large as the page")
    }

    @Test fun `OBJ-7 boxes snap to edges and centers of what is near and show a guide`() {
        val t = Targets(listOf(IntRect(1000, 1000, 3000, 2000)))
        val s = Snap.box(1040.0, 5000.0, 2040.0, 5500.0, t, 80.0); assertEquals(-40.0, s.dx); assertEquals(0.0, s.dy); assertEquals(listOf(Guide(true, 1000, 1000, 5500)), s.guides)
        val c = Snap.box(1510.0, 5000.0, 2510.0, 5500.0, t, 80.0); assertEquals(-10.0, c.dx, "The centers line up")
        assertTrue(Snap.box(1200.0, 5000.0, 1300.0, 5500.0, t, 80.0).guides.isEmpty(), "Farther away nothing pulls")
    }

    @Test fun `OBJ-7 things on the page before and after pull only to the left, middle and right`() {
        val t = Targets(listOf(IntRect(0, 0, 21000, 29700)), listOf(IntRect(4000, -9000, 8000, -8000)))
        val s = Snap.box(4050.0, 5000.0, 9000.0, 6000.0, t, 80.0); assertEquals(-50.0, s.dx); assertEquals(listOf(Guide(true, 4000, -9000, 6000)), s.guides, "The guide reaches over to the other page")
        assertEquals(0.0, Snap.box(100.0, -9040.0, 900.0, -8500.0, t, 80.0, doubleArrayOf()).dy, "Heights on another page do not count")
        // With the same distance, the page itself wins.
        assertEquals(listOf(Guide(true, 0, 0, 29700)), Snap.point(20.0, 700.0, Targets(listOf(IntRect(0, 0, 21000, 29700)), listOf(IntRect(0, -9000, 8000, -8000))), 80.0).guides)
    }

    @Test fun `OBJ-7 the end of a line can meet another thing and be level at the same time`() {
        val t = Targets(listOf(IntRect(9000, 2000, 12000, 3000)))
        val s = Snap.end(1000.0, 8000.0, 9050.0, 8090.0, t, 80.0); assertEquals(-50.0, s.dx); assertEquals(-90.0, s.dy); assertEquals(1, s.guides.size)
        val free = Snap.end(1000.0, 8000.0, 9050.0, 8900.0, t, 80.0); assertEquals(0.0, free.dy, "Farther from level it only meets the other thing"); val alone = Snap.end(1000.0, 8000.0, 7000.0, 8090.0, t, 80.0); assertEquals(8000.0, 8090.0 + alone.dy, 1e-6); assertTrue(alone.guides.isEmpty())
    }

    @Test fun `PAGE-13 page sizes pull only when they are near, and never into the slide`() {
        fun page(id: Id, r: IntRect, slide: SlideRef? = null) = PageState(id, "n").apply(Op(OpId("d", 1), 1, "g", "n", id, 10, Change.encode(Change.PageCreate("a", PageType.Custom, r, slide)), page = id)).withRect(emptyList())
        val me = page("a", IntRect(0, 0, 21000, 29700)); val all = listOf(me, page("b", IntRect(-500, 0, 15500, 9000)), page("c", IntRect(0, 0, 16000, 9000))); val s = PageSizes.of(all, me)
        s.pull(me, "e", -5050, 0, 80.0).let { assertEquals(16000, it.rect.width); assertEquals("as wide as page 2", it.match) }; s.pull(me, "e", -5200, 0, 80.0).let { assertEquals(15800, it.rect.width); assertNull(it.match) }
        s.pull(me, "w", 4950, 3000, 80.0).let { assertEquals(IntRect(5000, 0, 21000, 29700), it.rect, "The edge that is dragged moves, the other one stays") }
        s.pull(me, "se", 8650, -20650, 80.0).let { assertEquals(29700 to 9000, it.rect.width to it.rect.height); assertEquals("as wide as A4 on its side, as high as page 2", it.match) }
        s.pull(me, "nw", 30, -30, 80.0).let { assertEquals(me.rect, it.rect, "Back to where it was") }
        val slide = page("a", IntRect(0, 0, 21000, 29700), SlideRef("f", 0, 16050, 5000)); PageSizes.of(all, slide).pull(slide, "e", -9000, 0, 80.0).let { assertEquals(16050, it.rect.width); assertNull(it.match) }
    }

    // ---- quick shapes

    private fun Pair<Double, Double>.into(h: HeldShape) = h.at(first, second)
    @Test fun `INK-10 the end of a held line follows the pen, and its start stays`() {
        val h = HeldShape(Recognized("line", listOf(1000, 1000, 5000, 1000)), 5000.0, 1000.0)
        assertEquals(listOf(1000, 1000, 2500, 7000), h.corner(2500.0, 7000.0).into(h).corners); assertEquals(listOf(1000, 1000, 5000, 1000), h.at(1010.0, 1010.0).corners, "It never shrinks to a dot")
    }

    @Test fun `INK-10 held shapes grow at the corner next to the pen, and the opposite corner stays`() {
        val box = HeldShape(Recognized("rectangle", listOf(1000, 1000, 5000, 1000, 5000, 3000, 1000, 3000)), 1100.0, 1050.0)
        assertEquals(listOf(500, 0, 5000, 0, 5000, 3000, 500, 3000), box.corner(600.0, 50.0).into(box).corners, "Top left follows")
        assertTrue(box.corner(20000.0, 20000.0).into(box).corners.let { it[0] < it[2] && it[1] < it[5] }, "It never turns inside out")
        val circle = HeldShape(Recognized("circle", listOf(1000, 1000, 3000, 3000)), 3000.0, 2000.0); fun far(c: List<Int>, x: Double, y: Double) = hypot((c[0] + c[2]) / 2.0 - x, (c[1] + c[3]) / 2.0 - y) - (c[2] - c[0]) / 2.0
        assertEquals(listOf(1000, 0, 5000, 4000), circle.corner(5000.0, 2000.0).into(circle).corners, "Pulled to the right, it only grows to the right")
        for ((x, y) in listOf(5000.0 to 2600.0, 2500.0 to 9000.0, -3000.0 to 100.0)) { val c = circle.corner(x, y).into(circle).corners; assertEquals(c[2] - c[0], c[3] - c[1], "Still a circle"); assertEquals(0.0, far(c, x, y), 2.0, "The pen stays on it"); assertEquals(0.0, far(c, 1000.0, 2000.0), 2.0, "So does the opposite side") }
        val square = HeldShape(Recognized("square", listOf(1000, 1000, 3000, 1000, 3000, 3000, 1000, 3000)), 3000.0, 2900.0); val big = square.corner(5000.0, 3000.0).into(square); assertEquals(listOf(1000, 1000, 5000, 1000, 5000, 5000, 1000, 5000), big.corners)
        val ellipse = HeldShape(Recognized("ellipse", listOf(1000, 1000, 5000, 3000)), 5000.0, 2100.0); assertEquals(listOf(1000, 1000, 6000, 4000), ellipse.corner(6000.0, 3100.0).into(ellipse).corners)
        val triangle = HeldShape(Recognized("triangle-scalene", listOf(3000, 1000, 5000, 3000, 1000, 3000)), 4900.0, 2900.0); assertEquals(listOf(4000, 1000, 7000, 4000, 1000, 4000), triangle.corner(6900.0, 3900.0).into(triangle).corners)
    }

    @Test fun `INK-10 a tilted shape stays tilted and keeps its right angles while it is held`() {
        val a = .5; fun p(x: Double, y: Double) = listOf((9000 + x * cos(a) - y * sin(a)).roundToInt(), (9000 + x * sin(a) + y * cos(a)).roundToInt())
        val c = p(-2000.0, -1000.0) + p(2000.0, -1000.0) + p(2000.0, 1000.0) + p(-2000.0, 1000.0); val h = HeldShape(Recognized("rectangle", c), c[4].toDouble(), c[5].toDouble())
        val out = h.corner(c[4] + 900.0, c[5] + 700.0).into(h).corners.map { it.toDouble() }; assertEquals(c[0].toDouble(), out[0], 2.0); assertEquals(c[1].toDouble(), out[1], 2.0); assertEquals(c[4] + 900.0, out[4], 2.0); assertEquals(c[5] + 700.0, out[5], 2.0)
        assertEquals(0.0, ((out[2] - out[0]) * (out[4] - out[2]) + (out[3] - out[1]) * (out[5] - out[3])) / 1e6, .02, "Still a right angle")
        val round = Recognized("ellipse", listOf(7000, 8000, 11000, 10000), app.notetaking.domain.geometry.Affine.rotate(a, 9000.0, 9000.0)); val e = HeldShape(round, 10800.0, 10000.0); val m = e.corner(11800.0, 11000.0).into(e)
        assertEquals(round.transform, m.transform); assertEquals(listOf(7000, 8000), m.corners.take(2)); assertTrue(m.corners[2] > 11500)
    }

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

    /** Types into a text like a person: letters, "\n" for Enter, "<" for Backspace, ">" for Tab and "^" for Shift+Tab. "|" in the result is the cursor. */
    private fun type(keys: String, start: String = "|"): String {
        var e = Edited(RichText(start.replace("|", "")), start.indexOf('|'))
        for (k in keys) e = when (k) {
            '>' -> Lists.tab(e.text, e.from, e.to, false, Look()); '^' -> Lists.tab(e.text, e.from, e.to, true, Look())
            '<' -> Lists.typed(e.text, e.text.text.removeRange(e.from - 1, e.from), e.from - 1, Look())
            else -> Lists.typed(e.text, e.text.text.substring(0, e.from) + k + e.text.text.substring(e.from), e.from + 1, Look())
        }
        return e.text.text.substring(0, e.from) + "|" + e.text.text.substring(e.from)
    }

    @Test fun `TXT-4 Enter makes the next item, and an empty item ends the list`() {
        assertEquals("• one\n• two\n|", type("- one\ntwo\n\n")); assertEquals("• one|", type("* one")); assertEquals("1. a\n2. b\n3. |", type("1. a\nb\n")); assertEquals("a) x\nb) y|", type("a) x\ny"))
        assertEquals("• a\n• |b", type("\n", "• a|b"), "In the middle the rest becomes the next item"); assertEquals("ordinary\nlines|", type("ordinary\nlines")); assertEquals("5. e\n6. f|", type("5. e\nf"), "A list can begin anywhere")
    }

    @Test fun `TXT-4 Tab goes one level deeper with another marker, Shift+Tab goes back`() {
        assertEquals("• a\n\t◦ b\n\t\t› c\n\t◦ d\n• e|", type("- a\n>b\n>c\n^d\n^e")); assertEquals("1. a\n\ta. b\n\tb. c\n\t\ti. d\n\t\tii. e\n2. f|", type("1. a\n>b\nc\n>d\ne\n^^f"))
        assertEquals("a) a\n\t1) b\n\t2) c\nb) d|", type("a) a\n>b\nc\n^d")); assertEquals("• a\n\t◦ b\n• |", type("- a\n>b\n\n"), "Enter in an empty item goes back one level first")
        assertEquals("→ a\n\t→ b|", type("\n>b", "→ a|")); assertEquals("\tfirst\n\tsecond|", type(">first\nsecond"), "Without a list the line is indented"); assertEquals("name\tvalue|", type("name>value"), "In the middle of a line it is a gap"); assertEquals("\t".repeat(6) + "x|", type(">".repeat(12) + "x"))
    }

    @Test fun `TXT-4 Backspace takes the marker away, and numbers always count through`() {
        assertEquals("• a\n|", type("- a\n<")); assertEquals("• a\n• |", type("- a\n><"))
        assertEquals("1. a\n2. new|\n3. b\n4. c", type("\nnew", "1. a|\n2. b\n3. c"))
        val e = Lists.typed(RichText("1. a\n2. b\n3. c"), "2. b\n3. c", 0, Look()); assertEquals("1. b\n2. c", e.text.text, "Without its first item the list begins with 1 again")
        assertEquals("1. a\n2. b\ntext\n1. c", Lists.toggle(RichText("1. a\n2. b\ntext\nc"), 15, 15, ListKind.Numbers).text.text, "Another list counts for itself"); assertEquals("i. as a word|", type("i. as a word"))
    }

    @Test fun `TXT-4 a selection becomes a list, changes its kind and becomes text again, and keeps its formatting`() {
        val t = TextEdits.style(RichText("one\ntwo\nthree"), 4, 7) { it.copy(bold = true) }; val n = Lists.toggle(t, 0, t.text.length, ListKind.Numbers); assertEquals("1. one\n2. two\n3. three", n.text.text); fun bold(x: RichText) = x.spans.filter { it.bold }.joinToString("") { x.text.substring(it.from, it.to) }
        assertTrue("two" in bold(n.text) && "one" !in bold(n.text) && "three" !in bold(n.text)); val a = Lists.toggle(n.text, n.from, n.to, ListKind.Letters); assertEquals("a) one\nb) two\nc) three", a.text.text); val b = Lists.indent(a.text, 9, 9, 1); assertEquals("a) one\n\t1) two\nb) three", b.text.text)
        val off = Lists.toggle(a.text, a.from, a.to, ListKind.Letters); assertEquals("one\ntwo\nthree", off.text.text); assertEquals("two", bold(off.text)); assertEquals(ListKind.Letters, Lists.kindAt(a.text.text, 9)); assertNull(Lists.kindAt("x", 0))
    }

    @Test fun `TXT-4 no way of typing breaks a list or loses letters`() {
        val rnd = Random(3); repeat(400) { val keys = List(60) { "abc \n\n>>^<-1.)*".random(rnd) }.joinToString(""); var e = Edited(RichText(), 0);
            for (k in keys) { e = when (k) { '>' -> Lists.tab(e.text, e.from, e.to, false, Look()); '^' -> Lists.tab(e.text, e.from, e.to, true, Look()); '<' -> if (e.from == 0) e else Lists.typed(e.text, e.text.text.removeRange(e.from - 1, e.from), e.from - 1, Look()); else -> Lists.typed(e.text, e.text.text.substring(0, e.from) + k + e.text.text.substring(e.from), e.from + 1, Look(k == 'a')) }
                assertTrue(e.from in 0..e.text.text.length && e.to in e.from..e.text.text.length, "$keys: $e"); assertTrue(e.text.spans.all { it.from < it.to && it.to <= e.text.text.length }); if (rnd.nextInt(6) == 0) e = Edited(e.text, rnd.nextInt(e.text.text.length + 1)) } }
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
