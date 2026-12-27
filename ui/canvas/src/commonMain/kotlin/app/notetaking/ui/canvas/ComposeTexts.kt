package app.notetaking.ui.canvas

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextIndent
import app.notetaking.domain.edit.ListKind
import app.notetaking.domain.edit.Lists
import app.notetaking.domain.model.RichText
import app.notetaking.domain.model.TextBox

/**
 * Typed text on the pages. It is laid out in page units, not in pixels, so lines break at the same places at every
 * zoom, on both devices and in PDFs. The font is part of the app.
 */
class ComposeTexts(private val resolver: FontFamily.Resolver, private val family: FontFamily) : TextPainter {
    private class Tools(val measurer: TextMeasurer) { val paint = Paint().apply { isAntiAlias = true }; val widths = HashMap<Pair<AnnotatedString, Int>, Float>() }
    private val tools = ThreadLocal<Tools>()
    private fun tools() = tools.get() ?: Tools(TextMeasurer(resolver, Density(1f), LayoutDirection.Ltr, 32)).also(tools::set)

    fun style(t: RichText) = TextStyle(color = Color(t.color), fontSize = t.size.sp, lineHeight = (t.size * 1.4f).sp, fontFamily = family, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    fun annotated(t: RichText) = AnnotatedString(t.text, t.spans.filter { it.to <= t.text.length && it.from < it.to }.map { s ->
        AnnotatedString.Range(SpanStyle(if (s.color != 0) Color(s.color) else Color.Unspecified, if (s.size != 0) s.size.sp else androidx.compose.ui.unit.TextUnit.Unspecified, if (s.bold) FontWeight.Bold else null, if (s.italic) FontStyle.Italic else null), s.from, s.to)
    })

    private fun widthOf(s: AnnotatedString, t: RichText): Float { val k = tools(); if (k.widths.size > 500) k.widths.clear(); return k.widths.getOrPut(s to t.size) { k.measurer.measure(s, style(t), softWrap = false).size.width.toFloat() } }

    /**
     * The text as it is laid out (TXT-4): levels have a fixed width, and the further lines of an item begin below its
     * first word. Every letter stays at its place in the text, only tabs and line ends are shown as wide or ordinary
     * spaces. One more space at the end makes room for the cursor in a last, empty line.
     */
    fun shown(t: RichText, width: Int): AnnotatedString {
        val plain = annotated(t); val lines = t.text.split('\n'); val starts = lines.map(Lists::startOf)
        if ('\t' !in t.text && starts.all { it.kind == null }) return plain
        val room = maxOf(200, width - 2 * TextBox.PAD_X); val space = widthOf(AnnotatedString("i i"), t) - widthOf(AnnotatedString("ii"), t)
        val deepest = maxOf(1, starts.maxOf { it.level }); val step = minOf(t.size * 1.6f, room * .5f / deepest)
        val spans = ArrayList(plain.spanStyles); val paragraphs = ArrayList<AnnotatedString.Range<ParagraphStyle>>(); var at = 0
        /** Makes the space at [i] that wide. */
        fun wide(i: Int, w: Float) { spans += AnnotatedString.Range(SpanStyle(fontSize = t.size.sp, letterSpacing = (w - space).coerceAtLeast(0f).sp), i, i + 1) }
        for ((line, s) in lines.zip(starts)) {
            // The levels are a real indent, because Android leaves out half of a wide space at the start of a line. Their tabs are ordinary spaces and part of it.
            if (s.level > 0) spans += AnnotatedString.Range(SpanStyle(fontSize = t.size.sp, fontWeight = FontWeight.Normal), at, at + s.level)
            for (i in s.level until line.length) if (line[i] == '\t') wide(at + i, t.size * 2f)
            var rest = s.level * step
            if (s.kind != null) {
                // The font has no empty bullet, and one from another font would change the height of the line. So the full one is drawn as an outline.
                val empty = line[s.level] == Lists.EMPTY_BULLET; if (empty) spans += AnnotatedString.Range(SpanStyle(drawStyle = Stroke(t.size * HOLLOW_LINE)), at + s.level, at + s.level + 1)
                val sign = widthOf(if (empty) AnnotatedString("•") else plain.subSequence(at + s.level, at + s.length - 1), t); val column = maxOf(t.size * (if (s.kind == ListKind.Bullets) .95f else 1.4f), sign + space)
                wide(at + s.length - 1, column - sign); rest += column
            }
            paragraphs += AnnotatedString.Range(ParagraphStyle(textIndent = TextIndent(firstLine = (s.level * (step - space)).coerceAtLeast(0f).sp, restLine = minOf(rest, room * .7f).sp)), at, at + line.length + 1)
            at += line.length + 1
        }
        val letters = StringBuilder(t.text.replace('\t', ' ').replace('\n', ' ')).append(' '); for (i in emptyBullets(t.text)) letters[i] = '•'
        return AnnotatedString(letters.toString(), spans, paragraphs)
    }

    fun layout(t: RichText, width: Int): TextLayoutResult = tools().measurer.measure(shown(t, width), style(t), constraints = Constraints(maxWidth = maxOf(200, width - 2 * TextBox.PAD_X)))
    override fun height(text: RichText, width: Int) = layout(text, width).size.height + 2 * TextBox.PAD_Y

    /** The text in pieces with one look each, at the same places as on the screen, for the PDF. */
    fun runs(t: RichText, box: app.notetaking.domain.geometry.IntRect): List<app.notetaking.application.PdfTextRun> {
        val l = layout(t, box.width); val out = ArrayList<app.notetaking.application.PdfTextRun>(); val empty = emptyBullets(t.text).toSet(); val cuts = (t.spans.flatMap { listOf(it.from, it.to) } + t.text.indices.filter { t.text[it] == '\t' || t.text[it] == '\n' }.flatMap { listOf(it, it + 1) } + markerEnds(t.text) + 0 + t.text.length).toSortedSet().toList()
        for (line in 0 until l.lineCount) for ((a, b) in cuts.zipWithNext()) {
            val from = maxOf(a, l.getLineStart(line)); val to = minOf(b, l.getLineEnd(line, visibleEnd = true)); if (from >= to || t.text.substring(from, to).isBlank()) continue
            val look = t.spans.firstOrNull { from >= it.from && from < it.to }
            out += app.notetaking.application.PdfTextRun(if (from in empty) "•" else t.text.substring(from, to), box.x0 + TextBox.PAD_X + l.getHorizontalPosition(from, true), box.y0 + TextBox.PAD_Y + l.getLineBaseline(line), (look?.size?.takeIf { it != 0 } ?: t.size).toFloat(), look?.bold == true, look?.italic == true, look?.color?.takeIf { it != 0 } ?: t.color, if (from in empty) t.size * HOLLOW_LINE else 0f)
        }
        return out
    }

    private fun emptyBullets(text: String): List<Int> { var at = 0; return text.split('\n').mapNotNull { l -> val s = Lists.startOf(l); val i = at + s.level; at += l.length + 1; i.takeIf { s.kind != null && l[s.level] == Lists.EMPTY_BULLET } } }
    /** What follows a marker begins at its own place. */
    private fun markerEnds(text: String): List<Int> { var at = 0; return text.split('\n').map { l -> (at + Lists.startOf(l).length).also { at += l.length + 1 } } }

    override fun draw(canvas: Canvas, text: RichText, x: Float, y: Float, width: Float, scale: Float, boxed: Boolean) {
        val l = layout(text, width.toInt())
        if (boxed) frame(canvas, x, y, width, l.size.height + 2f * TextBox.PAD_Y, tools().paint)
        canvas.save(); canvas.translate(x + TextBox.PAD_X, y + TextBox.PAD_Y); androidx.compose.ui.text.TextPainter.paint(canvas, l); canvas.restore()
    }

    companion object {
        val BORDER = Color(0xFFB9C4D6)
        /** How thick the outline of an empty bullet is, compared to the letters. */
        private const val HOLLOW_LINE = .055f
        /** The white box with a thin border: around the text that is being typed, and around two versions of a text. */
        fun frame(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, p: Paint) {
            p.style = PaintingStyle.Fill; p.color = Color.White; canvas.drawRoundRect(x, y, x + w, y + h, 140f, 140f, p)
            p.style = PaintingStyle.Stroke; p.strokeWidth = 24f; p.color = BORDER; canvas.drawRoundRect(x, y, x + w, y + h, 140f, 140f, p); p.style = PaintingStyle.Fill
        }
    }
}
