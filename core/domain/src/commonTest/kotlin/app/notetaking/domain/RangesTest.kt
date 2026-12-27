package app.notetaking.domain

import kotlin.random.Random
import kotlin.test.*

class RangesTest {
    @Test fun `ranges behave like a set of numbers`() {
        val rnd = Random(2)
        repeat(400) {
            fun some() = (0 until rnd.nextInt(6)).fold(Ranges.EMPTY to setOf<Long>()) { (r, s), _ -> val a = rnd.nextLong(40); val b = a + rnd.nextLong(8); r.plus(a, b) to s + (a..b) }
            val (a, sa) = some(); val (b, sb) = some()
            for (v in -1L..50L) {
                assertEquals(v in sa, v in a); assertEquals(v in sa || v in sb, v in a.union(b)); assertEquals(v in sa && v !in sb, v in a.minus(b))
            }
            assertEquals(a.union(b), b.union(a)); assertEquals(sa.size.toLong(), a.size); assertEquals(sa.containsAll(sb), a.containsAll(b))
            a.union(b).pairs().zipWithNext { x, y -> assertTrue(x.second + 1 < y.first, "Neighbours must be joined") }
        }
    }
}
