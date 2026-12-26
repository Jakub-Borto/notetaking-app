package app.notetaking.domain.ink

import java.lang.management.ManagementFactory
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class NoAllocationTest {
    private object Nothing : PathSink {
        override fun moveTo(x: Float, y: Float) {}
        override fun lineTo(x: Float, y: Float) {}
        override fun close() {}
    }

    @Test fun `INK-1 drawing a stroke creates no objects while the pen is down`() {
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val buffer = StrokeBuffer(); val outline = InkOutline(1 shl 16)
        fun stroke() {
            buffer.clear()
            for (i in 0 until 5000) {
                buffer.add(i * 12f, 2000 * sin(i * .05f), Pressure.width(50, .3f, .5f))
                val n = buffer.size
                if (n > 2) outline.build(buffer.x, buffer.y, buffer.width, n, maxOf(0, n - 32), n, Nothing)
            }
        }
        repeat(20) { stroke() } // warm up
        val me = Thread.currentThread().id
        val before = threads.getThreadAllocatedBytes(me)
        repeat(10) { stroke() }
        val perPoint = (threads.getThreadAllocatedBytes(me) - before) / 50_000.0
        assertTrue(perPoint < 0.5, "$perPoint bytes per point were created while drawing")
    }
}
