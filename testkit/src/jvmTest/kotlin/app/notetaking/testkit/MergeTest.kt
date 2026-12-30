package app.notetaking.testkit

import app.notetaking.domain.model.NodeType
import app.notetaking.domain.model.Op
import java.util.stream.IntStream
import kotlin.random.Random
import kotlin.test.*

/** Runs the same check with many different random seeds on all processor cores. */
fun manyTimes(count: Int, check: (Random) -> Unit) {
    val total = count * System.getProperty("stress", "1").toInt()
    val failed = java.util.concurrent.ConcurrentSkipListMap<Int, Throwable>()
    IntStream.range(System.getenv("SEED")?.toInt() ?: 0, System.getenv("SEED")?.let { it.toInt() + 1 } ?: total).parallel().forEach { seed -> try { check(Random(seed)) } catch (e: Throwable) { failed[seed] = e } }
    if (failed.isNotEmpty()) { val (seed, e) = failed.entries.minBy { it.value.message?.length ?: 0 }; throw AssertionError("${failed.size} of $total runs failed, for example seed $seed: ${e.message}", e) }
}

/** Gives [to] some of what it misses: in random order, with repetitions and with gaps. */
fun exchangeSome(from: List<SimDevice>, to: SimDevice, rnd: Random) {
    val ops = from.flatMap { it.made }.shuffled(rnd).filter { rnd.nextInt(3) > 0 }
    ops.chunked(rnd.nextInt(1, 30)).forEach { to.receive(it) }
    if (ops.isNotEmpty()) to.receive(ops.shuffled(rnd).take(5))
}

/** Until nobody has anything new. Bringing back purged items can need more than one round. */
fun exchangeAll(devices: List<SimDevice>, rnd: Random) {
    repeat(12) {
        var quiet = true
        for (d in devices.shuffled(rnd)) for (o in devices) if (o !== d) { val m: List<Op> = d.missing(o).shuffled(rnd); if (m.isNotEmpty()) { quiet = false; d.receive(m) } }
        if (quiet) return
    }
    fail("The devices never stopped sending")
}

class MergeTest {
    private fun assertSame(devices: List<SimDevice>) = devices.zipWithNext { a, b ->
        val x = a.picture().lines() + a.studyPicture().lines(); val y = b.picture().lines() + b.studyPicture().lines()
        if (x != y) { val i = (0..maxOf(x.size, y.size)).first { x.getOrNull(it) != y.getOrNull(it) }; fail("${a.name} and ${b.name} differ in line $i:\n${x.getOrNull(i)}\n${y.getOrNull(i)}") }
    }

    private fun run(rnd: Random, count: Int, steps: Int, skew: List<Long>) {
        var now = 1_800_000_000_000
        val devices = List(count) { i -> SimDevice("d$i", { now + skew[i] }) }
        val users = devices.map { RandomUser(it, rnd) }
        repeat(steps) {
            now += rnd.nextLong(3000)
            users[rnd.nextInt(count)].run { if (rnd.nextInt(3) == 0) outside() else inside() }
            if (rnd.nextInt(8) == 0) { val to = devices[rnd.nextInt(count)]; exchangeSome(devices - to, to, rnd) }
        }
        exchangeAll(devices, rnd)
        try { assertSame(devices) } catch (e: AssertionError) {
            val id = System.getenv("TRACE") ?: throw e
            throw AssertionError(e.message + "\n" + devices.flatMap { it.made }.sortedBy { it.stamp }.filter { it.target in id.split(",") }.joinToString("\n") { it.toString().take(300) }, e)
        }
    }

    @Test fun `MERGE-1 MERGE-2 MERGE-7 two devices always end up identical`() = manyTimes(7000) { run(it, 2, it.nextInt(5, 70), listOf(0, 0)) }

    @Test fun `MERGE-1 three devices always end up identical`() = manyTimes(3000) { run(it, 3, it.nextInt(5, 70), listOf(0, 0, 0)) }

    @Test fun `MERGE-1 wrong clocks change nothing about it`() = manyTimes(2000) { run(it, 2, it.nextInt(5, 70), listOf(86_400_000L, -365 * 86_400_000L)) }

    @Test fun `INK-8 INK-9 undo and redo always return to exactly the same state`() = manyTimes(150) { rnd ->
        val d = SimDevice("d", { 1_800_000_000_000 }); val user = RandomUser(d, rnd)
        while (d.nodes().none { it.type == NodeType.Note }) user.outside()
        val note = d.nodes().first { it.type == NodeType.Note }.id
        d.undo.clear()
        val states = ArrayList<String>().apply { add(d.notePicture(note)) }
        while ((d.undo[note]?.size ?: 0) < 40) { val n = d.undo[note]?.size ?: 0; user.inside(note); d.redo.clear(); val now = d.undo[note]?.size ?: 0; if (now > n) states += d.notePicture(note) else while (states.size > now + 1) states.removeLast() }
        var at = states.size - 1
        repeat(200) {
            if (rnd.nextBoolean()) { if (at > 0) { assertTrue(d.undo(note)); at-- } } else if (at < states.size - 1) { assertTrue(d.redo(note)); at++ }
            assertEquals(states[at], d.notePicture(note), "After step $it")
        }
    }
}
