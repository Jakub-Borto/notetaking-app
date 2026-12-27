package app.notetaking.ui.canvas

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import app.notetaking.domain.model.RichText
import app.notetaking.domain.model.TextBox

/**
 * Typed text on the pages. It is laid out in page units, not in pixels, so lines break at the same places at every
 * zoom, on both devices and in PDFs. The font is part of the app.
 */
class ComposeTexts(private val resolver: FontFamily.Resolver, private val family: FontFamily) : TextPainter {
    private class Tools(val measurer: TextMeasurer) { val paint = Paint().apply { isAntiAlias = true } }
    private val tools = ThreadLocal<Tools>()
    private fun tools() = tools.get() ?: Tools(TextMeasurer(resolver, Density(1f), LayoutDirection.Ltr, 32)).also(tools::set)

    fun style(t: RichText) = TextStyle(color = Color(t.color), fontSize = t.size.sp, lineHeight = (t.size * 1.4f).sp, fontFamily = family, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    fun annotated(t: RichText) = AnnotatedString(t.text, t.spans.filter { it.to <= t.text.length && it.from < it.to }.map { s ->
        AnnotatedString.Range(SpanStyle(if (s.color != 0) Color(s.color) else Color.Unspecified, if (s.size != 0) s.size.sp else androidx.compose.ui.unit.TextUnit.Unspecified, if (s.bold) FontWeight.Bold else null, if (s.italic) FontStyle.Italic else null), s.from, s.to)
    })

    fun layout(t: RichText, width: Int): TextLayoutResult = tools().measurer.measure(annotated(t), style(t), constraints = Constraints(maxWidth = maxOf(200, width - 2 * TextBox.PAD_X)))
    override fun height(text: RichText, width: Int) = layout(text, width).size.height + 2 * TextBox.PAD_Y

    /** The text in pieces with one look each, at the same places as on the screen, for the PDF. */
    fun runs(t: RichText, box: app.notetaking.domain.geometry.IntRect): List<app.notetaking.application.PdfTextRun> {
        val l = layout(t, box.width); val out = ArrayList<app.notetaking.application.PdfTextRun>(); val cuts = (t.spans.flatMap { listOf(it.from, it.to) } + 0 + t.text.length).toSortedSet().toList()
        for (line in 0 until l.lineCount) for ((a, b) in cuts.zipWithNext()) {
            val from = maxOf(a, l.getLineStart(line)); val to = minOf(b, l.getLineEnd(line, visibleEnd = true)); if (from >= to) continue
            val look = t.spans.firstOrNull { from >= it.from && from < it.to }
            out += app.notetaking.application.PdfTextRun(t.text.substring(from, to), box.x0 + TextBox.PAD_X + l.getHorizontalPosition(from, true), box.y0 + TextBox.PAD_Y + l.getLineBaseline(line), (look?.size?.takeIf { it != 0 } ?: t.size).toFloat(), look?.bold == true, look?.italic == true, look?.color?.takeIf { it != 0 } ?: t.color)
        }
        return out
    }

    override fun draw(canvas: Canvas, text: RichText, x: Float, y: Float, width: Float, scale: Float, boxed: Boolean) {
        val l = layout(text, width.toInt())
        if (boxed) frame(canvas, x, y, width, l.size.height + 2f * TextBox.PAD_Y, tools().paint)
        canvas.save(); canvas.translate(x + TextBox.PAD_X, y + TextBox.PAD_Y); androidx.compose.ui.text.TextPainter.paint(canvas, l); canvas.restore()
    }

    companion object {
        val BORDER = Color(0xFFB9C4D6)
        /** The white box with a thin border: around the text that is being typed, and around two versions of a text. */
        fun frame(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, p: Paint) {
            p.style = PaintingStyle.Fill; p.color = Color.White; canvas.drawRoundRect(x, y, x + w, y + h, 140f, 140f, p)
            p.style = PaintingStyle.Stroke; p.strokeWidth = 24f; p.color = BORDER; canvas.drawRoundRect(x, y, x + w, y + h, 140f, 140f, p); p.style = PaintingStyle.Fill
        }
    }
}
