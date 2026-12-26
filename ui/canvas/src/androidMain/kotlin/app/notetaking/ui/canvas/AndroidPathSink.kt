package app.notetaking.ui.canvas

import android.graphics.Path
import app.notetaking.domain.ink.PathSink

/** Writes the shared outline into an Android path that is reused. */
class AndroidPathSink(val path: Path = Path()) : PathSink {
    init { path.fillType = Path.FillType.WINDING }
    fun reset() { path.rewind(); path.fillType = Path.FillType.WINDING }
    override fun moveTo(x: Float, y: Float) = path.moveTo(x, y)
    override fun lineTo(x: Float, y: Float) = path.lineTo(x, y)
    override fun close() = path.close()
}
