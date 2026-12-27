package app.notetaking.testkit

import app.notetaking.domain.ink.InkCodec
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.model.*
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Lines that look like small handwriting, with a blue heading. */
fun handwriting(note: Id, page: Id, seed: Int, lines: Int = 10, left: Int = 1600, width: Int = 14000, top: Int = 2200): List<Draft> {
    val rnd = Random(seed); val out = ArrayList<Draft>(); var z = 0L
    for (line in 0 until lines) {
        var x = left; val y = top + line * 1100; val end = left + (width * rnd.nextDouble(.3, 1.0)).toInt()
        while (x < end) {
            val n = rnd.nextInt(12, 60); val h = rnd.nextInt(130, 260); val speed = rnd.nextInt(28, 46)
            val xs = IntArray(n) { x + it * speed }; val ys = IntArray(n) { (y - h * (0.5 + 0.5 * sin(it * PI / 3.2 + rnd.nextDouble(.3)))).toInt() }; val ws = IntArray(n) { 38 + (12 * sin(it * .7)).toInt() }
            out += Draft(note, page, "$page-ink${out.size}", Change.ObjectAdd(z++, Content(ink = Ink(if (line == 0) 0xFF2456D6.toInt() else 0xFF1B2233.toInt(), Bytes(InkCodec.encode(InkPoints(xs, ys, ws))), 0))))
            x += n * speed + rnd.nextInt(180, 420)
        }
    }
    return out
}
