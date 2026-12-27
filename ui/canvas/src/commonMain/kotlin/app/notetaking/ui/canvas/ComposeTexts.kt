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

    override fun draw(canvas: Canvas, text: RichText, x: Float, y: Float, width: Float, scale: Float) {
        val l = layout(text, width.toInt()); val h = l.size.height + 2f * TextBox.PAD_Y
        frame(canvas, x, y, width, h, tools().paint)
        canvas.save(); canvas.translate(x + TextBox.PAD_X, y + TextBox.PAD_Y); androidx.compose.ui.text.TextPainter.paint(canvas, l); canvas.restore()
    }

    companion object {
        val BORDER = Color(0xFFB9C4D6)
        /** The white box of the prototype with its thin border. */
        fun frame(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, p: Paint) {
            p.style = PaintingStyle.Fill; p.color = Color.White; canvas.drawRoundRect(x, y, x + w, y + h, 140f, 140f, p)
            p.style = PaintingStyle.Stroke; p.strokeWidth = 24f; p.color = BORDER; canvas.drawRoundRect(x, y, x + w, y + h, 140f, 140f, p); p.style = PaintingStyle.Fill
        }
    }
}
