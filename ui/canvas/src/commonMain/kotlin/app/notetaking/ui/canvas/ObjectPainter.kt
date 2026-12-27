package app.notetaking.ui.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.notetaking.domain.edit.visibleLines
import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.GRID
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.InkOutline
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.ink.PathSink
import app.notetaking.domain.model.*
import app.notetaking.ui.design.Colors
import kotlin.math.*

/** Writes the shared outline into a Compose path. */
class ComposePathSink(val path: Path = Path()) : PathSink {
    init { path.fillType = PathFillType.NonZero }
    fun reset() { path.rewind(); path.fillType = PathFillType.NonZero }
    override fun moveTo(x: Float, y: Float) = path.moveTo(x, y)
    override fun lineTo(x: Float, y: Float) = path.lineTo(x, y)
    override fun close() = path.close()
}

fun Affine.toMatrix() = Matrix().also { m ->
    m[0, 0] = a.toFloat(); m[0, 1] = b.toFloat(); m[1, 0] = c.toFloat(); m[1, 1] = d.toFloat(); m[3, 0] = e.toFloat(); m[3, 1] = f.toFloat()
}

/** Pictures that come from files. They may not be ready yet: then null, and the page is drawn again later. */
interface PictureSource {
    /** About [pixels] wide, or the size that is available. */
    fun image(file: FileRef, pixels: Int): ImageBitmap?
    fun slide(slide: SlideRef, pixelsPerUnit: Double): ImageBitmap?
    /** What to write on a slide that is not here yet (QS-6). */
    fun slideText(slide: SlideRef): String = "Slide ${slide.index + 1}"
    /** What to write in the place of a picture that has not arrived yet. Null while it is only being read. */
    fun imageText(file: FileRef): String? = null

    /** Waits until it is read. Null only when it is not on this device or cannot be read. */
    suspend fun imageNow(file: FileRef, pixels: Int): ImageBitmap? = image(file, pixels)
    suspend fun slideNow(slide: SlideRef, pixelsPerUnit: Double): ImageBitmap? = slide(slide, pixelsPerUnit)

    object None : PictureSource {
        override fun image(file: FileRef, pixels: Int): ImageBitmap? = null
        override fun slide(slide: SlideRef, pixelsPerUnit: Double): ImageBitmap? = null
    }
}

/**
 * For a picture that is drawn once and kept: everything is read before the drawing begins. Tiles are drawn again when
 * something arrives, but a kept picture would have empty boxes in it forever. [missing]: files that are not on this device.
 */
class Loaded private constructor(private val from: PictureSource, private val images: Map<String, ImageBitmap?>, private val slides: Map<String, ImageBitmap?>) : PictureSource {
    val missing: Set<String> get() = (images.entries + slides.entries).filter { it.value == null }.map { it.key }.toSet()
    override fun image(file: FileRef, pixels: Int) = images[file.hash]
    override fun slide(slide: SlideRef, pixelsPerUnit: Double) = slides[slide.file]
    override fun slideText(slide: SlideRef) = from.slideText(slide)
    override fun imageText(file: FileRef) = from.imageText(file)

    companion object {
        /** [scale]: pixels per unit. */
        suspend fun of(from: PictureSource, page: PageState?, objects: List<ObjectState>, area: IntRect, scale: Double): Loaded {
            val images = HashMap<String, ImageBitmap?>(); val sizes = HashMap<FileRef, Int>()
            for (o in objects) { val i = o.content?.image ?: continue; if (o.bounds.touches(area)) sizes[i.file] = max(sizes[i.file] ?: 0, (o.box!!.width * scale * o.transform.scale).toInt()) }
            for ((f, w) in sizes) images[f.hash] = from.imageNow(f, w)
            val s = page?.slide?.takeIf { it.rect.touches(area) }
            return Loaded(from, images, if (s == null) emptyMap() else mapOf(s.file to from.slideNow(s, scale)))
        }
    }
}

/** Draws typed text in content units. */
interface TextPainter {
    /** Only the text, so that the paper behind it stays visible (TXT-1). [boxed]: with a white box around it. */
    fun draw(canvas: Canvas, text: RichText, x: Float, y: Float, width: Float, scale: Float, boxed: Boolean = false)
    /** Height in units for a width in units. */
    fun height(text: RichText, width: Int): Int
}

/** Draws a page or a part of it. Used for tiles, previews and pictures for the clipboard. One instance per thread. */
class ObjectPainter(private val pictures: () -> PictureSource, private val texts: () -> TextPainter?) {
    private val outline = InkOutline(1 shl 13)
    private val sink = ComposePathSink()
    private val paint = Paint().apply { isAntiAlias = true }
    private val imagePaint = Paint().apply { filterQuality = FilterQuality.Medium }

    /** [canvas] is already moved and scaled to content units. [scale]: pixels per unit. */
    fun background(canvas: Canvas, area: IntRect, page: PageState?, scale: Double, grid: Boolean = true) {
        paint.color = Colors.Page
        canvas.drawRect(Rect(area.x0.toFloat(), area.y0.toFloat(), area.x1.toFloat(), area.y1.toFloat()), paint)
        // A whiteboard can be seen from far away: then only every fifth line is left, and so on.
        var step = GRID; if (page?.isBoard == true) while (step * scale < 12) step *= 5
        val gap = step * scale
        if (grid && gap >= 5) {
            // Lines sit exactly on pixels, otherwise some would look thicker than others.
            val thick = max(1.0, round(22 * scale)) / scale
            paint.color = Colors.Grid
            paint.isAntiAlias = false
            for (i in area.x0.floorDiv(step)..area.x1.floorDiv(step) + 1) { val x = (round(i * gap) / scale).toFloat(); canvas.drawRect(x, area.y0.toFloat(), (x + thick).toFloat(), area.y1.toFloat(), paint) }
            for (i in area.y0.floorDiv(step)..area.y1.floorDiv(step) + 1) { val y = (round(i * gap) / scale).toFloat(); canvas.drawRect(area.x0.toFloat(), y, area.x1.toFloat(), (y + thick).toFloat(), paint) }
            paint.isAntiAlias = true
        }
        val slide = page?.slide ?: return
        if (!slide.rect.touches(area)) return
        val picture = pictures().slide(slide, scale)
        if (picture != null) canvas.drawImageRect(picture, IntOffset.Zero, IntSize(picture.width, picture.height), 0f, 0f, slide.width.toFloat(), slide.height.toFloat())
        else {
            paint.color = Color(0xFFEAF0FB); canvas.drawRect(0f, 0f, slide.width.toFloat(), slide.height.toFloat(), paint)
            texts()?.let { t -> val text = RichText(pictures().slideText(slide), size = 700, color = 0xFF2F4470.toInt()); t.draw(canvas, text, slide.width * .1f, slide.height / 2f - 500, slide.width * .8f, scale.toFloat()) }
        }
    }

    private fun Canvas.drawImageRect(image: ImageBitmap, from: IntOffset, size: IntSize, x: Float, y: Float, w: Float, h: Float) {
        save(); translate(x, y); scale(w / size.width, h / size.height)
        drawImageRect(image, from, size, IntOffset.Zero, size, imagePaint)
        restore()
    }

    fun draw(canvas: Canvas, o: ObjectState, scale: Double, tolerance: Float) {
        val content = o.content ?: return
        val moved = o.transform != Affine.IDENTITY
        if (moved) { canvas.save(); canvas.concat(o.transform.toMatrix()) }
        val zoom = scale * o.transform.scale
        when {
            content.ink != null -> { paint.color = Color(content.ink!!.color); lines(canvas, o.visibleLines(), true, tolerance) }
            content.shape != null -> { paint.color = Color(o.shape!!.color); lines(canvas, o.visibleLines(), false, tolerance) }
            content.image != null -> {
                val r = o.box!!
                val picture = pictures().image(content.image!!.file, (r.width * zoom).toInt())
                if (picture != null) canvas.drawImageRect(picture, IntOffset.Zero, IntSize(picture.width, picture.height), r.x0.toFloat(), r.y0.toFloat(), r.width.toFloat(), r.height.toFloat())
                else {
                    paint.color = Color(0xFFE4E9F2); canvas.drawRect(r.x0.toFloat(), r.y0.toFloat(), r.x1.toFloat(), r.y1.toFloat(), paint)
                    val size = minOf(r.width / 14, r.height / 4, 450)
                    if (size > 60) pictures().imageText(content.image!!.file)?.let { texts()?.draw(canvas, RichText(it, size = size, color = 0xFF2F4470.toInt()), r.x0.toFloat(), r.centerY - size * 1.4f, r.width.toFloat(), zoom.toFloat()) }
                }
            }
            content.text != null -> texts()?.let { t -> val all = o.textBoxes(t); for ((r, text) in all) t.draw(canvas, text, r.x0.toFloat(), r.y0.toFloat(), r.width.toFloat(), zoom.toFloat(), boxed = all.size > 1) }
        }
        if (moved) canvas.restore()
    }

    private fun lines(canvas: Canvas, lines: List<InkPoints>, smooth: Boolean, tolerance: Float) {
        for (l in lines) stroke(canvas, l, smooth, tolerance)
    }

    private fun stroke(canvas: Canvas, l: InkPoints, smooth: Boolean, tolerance: Float) {
        sink.reset()
        if (smooth) outline.build(l, sink, tolerance) else outline.buildStraight(l, sink, tolerance)
        canvas.drawPath(sink.path, paint)
    }
}

/** Where each version of a text box is. Two versions stand next to each other until one is chosen (MERGE-5). */
fun ObjectState.textBoxes(t: TextPainter?): List<Pair<IntRect, RichText>> {
    val b = box ?: return emptyList()
    var x = b.x0
    return text.sorted.map { v -> val r = IntRect(x, b.y0, x + b.width, b.y0 + (t?.height(v.value, b.width) ?: b.height)); x += b.width + ObjectState.VERSION_GAP; r to v.value }
}
