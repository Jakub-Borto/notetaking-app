package app.notetaking.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.ui.design.*
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.MarkdownParser

/** Text with one look, or a formula. */
class Piece(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val strike: Boolean = false, val link: Boolean = false, val formula: Boolean = false, /** The name of a picture. The text describes it. */ val picture: String? = null)

sealed interface Block {
    class Heading(val level: Int, val text: List<Piece>) : Block
    class Paragraph(val text: List<Piece>) : Block
    class Code(val language: String, val text: String) : Block
    class Formula(val tex: String) : Block
    class Picture(val name: String, val words: String) : Block
    class Quote(val inside: List<Block>) : Block
    /** [first]: null for bullets. [done]: null without a checkbox. */
    class Items(val first: Int?, val items: List<Item>) : Block { class Item(val done: Boolean?, val inside: List<Block>) }
    class Table(val rows: List<List<List<Piece>>>, val align: List<TextAlign>) : Block
    data object Rule : Block
}

/** Reads answers of AI services: Markdown with tables, code and formulas (AI-6). */
object Markdown {
    // Formulas are taken out first, because their signs mean something else in Markdown.
    private const val OPEN = '\uE000'; private const val CLOSE = '\uE001'
    private class Formulas { val list = ArrayList<Pair<String, Boolean>>(); fun keep(tex: String, own: Boolean): String { list += tex.trim() to own; return if (own) "\n\n$OPEN${list.size - 1}$CLOSE\n\n" else "$OPEN${list.size - 1}$CLOSE" } }

    private fun takeOut(s: String, f: Formulas): String {
        val out = StringBuilder(); var i = 0
        fun until(end: String, from: Int, sameParagraph: Boolean): Int { val e = s.indexOf(end, from); if (e < 0) return -1; val blank = s.indexOf("\n\n", from); return if (sameParagraph && blank in from until e) -1 else e }
        while (i < s.length) {
            val c = s[i]
            if (c == '`') { var n = 1; while (i + n < s.length && s[i + n] == '`') n++; val e = until("`".repeat(n), i + n, n < 3); val to = if (e < 0) i + n else e + n; out.append(s, i, to); i = to; continue }
            if (c == '\\' && i + 1 < s.length && s[i + 1] in "([") { val own = s[i + 1] == '['; val e = until(if (own) "\\]" else "\\)", i + 2, !own); if (e > 0) { out.append(f.keep(s.substring(i + 2, e), own)); i = e + 2; continue } }
            if (c == '\\' && i + 1 < s.length) { out.append(c).append(s[i + 1]); i += 2; continue }
            if (s.startsWith("$$", i)) { val e = until("$$", i + 2, false); if (e > 0) { out.append(f.keep(s.substring(i + 2, e), true)); i = e + 2; continue } }
            // A price such as $5 is not a formula.
            if (c == '$' && i + 1 < s.length && !s[i + 1].isWhitespace() && s[i + 1] != '$') { var e = until("$", i + 1, true); while (e > 0 && s[e - 1] == '\\') e = until("$", e + 1, true); if (e > i + 1 && !s[e - 1].isWhitespace() && !(e + 1 < s.length && s[e + 1].isDigit()) && !s.substring(i + 1, e).contains('\n')) { out.append(f.keep(s.substring(i + 1, e), false)); i = e + 1; continue } }
            out.append(c); i++
        }
        return out.toString()
    }

    /** All formulas in a text, to see whether they can be drawn. */
    fun formulas(text: String): List<String> { val f = Formulas(); takeOut(text, f); return f.list.map { it.first } }

    /** [breaks]: the end of a line is one in the text too, as in questions (FILE-3). */
    fun parse(text: String, breaks: Boolean = false): List<Block> {
        val f = Formulas(); val s = takeOut(text.replace("\r\n", "\n"), f); return Reader(s, f, breaks).blocks(MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(s))
    }

    private class Reader(val s: String, val f: Formulas, val breaks: Boolean) {
        private fun ASTNode.text() = getTextInNode(s).toString()

        fun blocks(n: ASTNode): List<Block> = n.children.flatMap(::block)
        private fun block(n: ASTNode): List<Block> = when (n.type) {
            MarkdownElementTypes.ATX_1, MarkdownElementTypes.SETEXT_1 -> heading(1, n); MarkdownElementTypes.ATX_2, MarkdownElementTypes.SETEXT_2 -> heading(2, n); MarkdownElementTypes.ATX_3 -> heading(3, n); MarkdownElementTypes.ATX_4, MarkdownElementTypes.ATX_5, MarkdownElementTypes.ATX_6 -> heading(4, n)
            MarkdownElementTypes.PARAGRAPH -> paragraph(pieces(n))
            MarkdownElementTypes.CODE_FENCE -> listOf(Block.Code(n.children.firstOrNull { it.type == MarkdownTokenTypes.FENCE_LANG }?.text().orEmpty().trim(), fence(n)))
            MarkdownElementTypes.CODE_BLOCK -> listOf(Block.Code("", n.text().trimIndent().trimEnd()))
            MarkdownElementTypes.BLOCK_QUOTE -> listOf(Block.Quote(blocks(n)))
            MarkdownElementTypes.UNORDERED_LIST, MarkdownElementTypes.ORDERED_LIST -> {
                val items = n.children.filter { it.type == MarkdownElementTypes.LIST_ITEM }
                val first = if (n.type == MarkdownElementTypes.ORDERED_LIST) items.firstOrNull()?.children?.firstOrNull { it.type == MarkdownTokenTypes.LIST_NUMBER }?.text()?.trim()?.trimEnd('.', ')')?.toIntOrNull() ?: 1 else null
                listOf(Block.Items(first, items.map { i -> Block.Items.Item(i.children.firstOrNull { it.type == GFMTokenTypes.CHECK_BOX }?.text()?.contains('x', true), blocks(i)) }))
            }
            GFMElementTypes.TABLE -> listOf(table(n))
            MarkdownTokenTypes.HORIZONTAL_RULE -> listOf(Block.Rule)
            MarkdownElementTypes.HTML_BLOCK -> paragraph(listOf(Piece(n.text())))
            MarkdownElementTypes.LINK_DEFINITION -> paragraph(listOf(Piece(n.text())))
            else -> if (n.children.isNotEmpty()) blocks(n) else emptyList()
        }
        private fun heading(level: Int, n: ASTNode) = listOf(Block.Heading(level, trim(n.children.filter { it.type == MarkdownTokenTypes.ATX_CONTENT || it.type == MarkdownTokenTypes.SETEXT_CONTENT }.flatMap(::pieces))))

        /** A formula of its own can be in the middle of a paragraph, for example in a list. */
        private fun paragraph(p: List<Piece>): List<Block> {
            val out = ArrayList<Block>(); var now = ArrayList<Piece>()
            fun end() { val t = trim(now); if (t.isNotEmpty()) out += Block.Paragraph(t); now = ArrayList() }
            for (x in p) if (x.formula && x.strike) { end(); out += Block.Formula(x.text) } else if (x.picture != null) { end(); out += Block.Picture(x.picture, x.text) } else now += x
            end(); return out
        }
        private fun trim(p: List<Piece>): List<Piece> { val l = p.toMutableList(); while (l.isNotEmpty() && !l[0].formula && !l[0].code && l[0].text.isBlank()) l.removeAt(0); while (l.isNotEmpty() && !l.last().formula && !l.last().code && l.last().text.isBlank()) l.removeAt(l.size - 1); if (l.isNotEmpty() && !l[0].formula && !l[0].code) l[0] = l[0].with(l[0].text.trimStart()); return l }
        private fun Piece.with(t: String) = Piece(t, bold, italic, code, strike, link, formula)

        private fun fence(n: ASTNode): String { val out = StringBuilder(); var on = false; for (c in n.children) when (c.type) { MarkdownTokenTypes.CODE_FENCE_CONTENT -> { out.append(back(c.text())); on = true }; MarkdownTokenTypes.EOL -> if (on || out.isNotEmpty() || c !== n.children.firstOrNull { it.type == MarkdownTokenTypes.EOL }) out.append('\n'); else -> Unit }; return out.toString().trimEnd('\n') }
        private fun back(t: String) = Regex("$OPEN(\\d+)$CLOSE").replace(t) { f.list[it.groupValues[1].toInt()].first }

        private fun table(n: ASTNode): Block {
            val rows = n.children.filter { it.type == GFMElementTypes.HEADER || it.type == GFMElementTypes.ROW }.map { r -> r.children.filter { it.type == GFMTokenTypes.CELL }.map { trim(pieces(it)).let { p -> if (p.isNotEmpty() && !p.last().formula && !p.last().code) p.dropLast(1) + p.last().with(p.last().text.trimEnd()) else p } } }
            val marks = n.children.firstOrNull { it.type == GFMTokenTypes.TABLE_SEPARATOR }?.text().orEmpty().trim().trim('|').split('|').map { it.trim() }
            return Block.Table(rows, marks.map { if (it.startsWith(':') && it.endsWith(':')) TextAlign.Center else if (it.endsWith(':')) TextAlign.End else TextAlign.Start })
        }

        private fun pieces(n: ASTNode, bold: Boolean = false, italic: Boolean = false, strike: Boolean = false, link: Boolean = false): List<Piece> {
            val out = ArrayList<Piece>()
            fun add(t: String) {
                var at = 0
                for (m in Regex("$OPEN(\\d+)$CLOSE").findAll(t)) { if (m.range.first > at) out += Piece(t.substring(at, m.range.first), bold, italic, false, strike, link); val (tex, own) = f.list[m.groupValues[1].toInt()]; out += Piece(tex, strike = own, formula = true); at = m.range.last + 1 }
                if (at < t.length) out += Piece(t.substring(at), bold, italic, false, strike, link)
            }
            fun go(c: ASTNode) { when (c.type) {
                MarkdownElementTypes.STRONG -> out += pieces(c, true, italic, strike, link); MarkdownElementTypes.EMPH -> out += pieces(c, bold, true, strike, link); GFMElementTypes.STRIKETHROUGH -> out += pieces(c, bold, italic, true, link)
                MarkdownElementTypes.CODE_SPAN -> out += Piece(back(c.text().trim('`')).let { if (it.length > 2 && it.startsWith(' ') && it.endsWith(' ')) it.substring(1, it.length - 1) else it }, bold, italic, code = true)
                MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK -> { val t = c.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }; if (t == null) add(c.text()) else out += pieces(t, bold, italic, strike, true).let { l -> l.filterIndexed { i, p -> !(i == 0 && p.text == "[" || i == l.size - 1 && p.text == "]") } } }
                MarkdownElementTypes.AUTOLINK, GFMTokenTypes.GFM_AUTOLINK -> out += Piece(c.text().trim('<', '>'), bold, italic, false, strike, true)
                MarkdownElementTypes.IMAGE -> { val t = back(c.text()); val at = t.lastIndexOf("]("); if (at < 2) add(c.text()) else out += Piece(t.substring(2, at), picture = t.substring(at + 2).removeSuffix(")").trim().removePrefix("<").substringBefore('>').substringBefore(" \"").trim()) }
                MarkdownTokenTypes.EOL -> add(if (breaks) "\n" else " "); MarkdownTokenTypes.HARD_LINE_BREAK -> add("\n"); MarkdownTokenTypes.BLOCK_QUOTE -> Unit
                MarkdownTokenTypes.HTML_TAG -> add(if (c.text().lowercase().startsWith("<br")) "\n" else c.text())
                MarkdownTokenTypes.EMPH -> if (n.type != MarkdownElementTypes.STRONG && n.type != MarkdownElementTypes.EMPH) add(c.text())
                GFMTokenTypes.TILDE -> if (n.type != GFMElementTypes.STRIKETHROUGH) add(c.text())
                else -> if (c.children.isEmpty()) add(ESCAPED.replace(c.text(), "$1")) else c.children.forEach(::go)
            } }
            if (n.children.isEmpty()) add(ESCAPED.replace(n.text(), "$1")) else n.children.forEach(::go)
            // The parser gives every word and space alone.
            val whole = ArrayList<Piece>(); for (p in out) { val l = whole.lastOrNull(); if (l != null && p.picture == null && l.picture == null && !p.formula && !l.formula && !p.code && !l.code && l.bold == p.bold && l.italic == p.italic && l.strike == p.strike && l.link == p.link) whole[whole.size - 1] = l.with(l.text + p.text) else whole += p }
            return whole
        }
        private companion object { val ESCAPED = Regex("""\\([\\`*_{}\[\]()#+\-.!|~>$])""") }
    }
}

@Composable
fun MarkdownView(text: String, modifier: Modifier = Modifier, breaks: Boolean = false, size: TextUnit = 16.sp, weight: FontWeight = FontWeight.Normal, gap: Int = 14) { val blocks = remember(text) { Markdown.parse(text, breaks) }; CompositionLocalProvider(LocalLook provides (size to weight)) { Blocks(blocks, modifier, gap) } }

/** Letters of ordinary paragraphs. */
private val LocalLook = compositionLocalOf { 16.sp to FontWeight.Normal }
/** Shows a picture that a text names. Without it, only its words are shown. */
val LocalTextPictures = compositionLocalOf<(@Composable (name: String, words: String) -> Unit)?> { null }

@Composable
private fun Blocks(blocks: List<Block>, modifier: Modifier = Modifier, gap: Int = 14) = Column(modifier, Arrangement.spacedBy(gap.dp)) { for (b in blocks) BlockView(b) }

@Composable
private fun BlockView(b: Block) { when (b) {
    is Block.Heading -> Inline(b.text, when (b.level) { 1 -> 24.sp; 2 -> 21.sp; 3 -> 18.sp; else -> 16.sp }, FontWeight.Bold, Modifier.padding(top = 6.dp))
    is Block.Paragraph -> LocalLook.current.let { (size, weight) -> Inline(b.text, size, weight) }
    is Block.Picture -> LocalTextPictures.current.let { show -> if (show != null) show(b.name, b.words) else Quiet(b.words, maxLines = 5) }
    is Block.Code -> Box(Modifier.fillMaxWidth().background(Colors.Desk, RoundedCornerShape(10.dp)).horizontalScroll(rememberScrollState()).padding(14.dp)) { BasicText(b.text, style = textStyle(14.5.sp, lineHeight = 21.sp).copy(fontFamily = FontFamily.Monospace), softWrap = false) }
    is Block.Formula -> Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Alignment.Center) { FormulaView(b.tex, 19.sp, true) }
    is Block.Quote -> Blocks(b.inside, Modifier.fillMaxWidth().drawBehind { drawRect(Colors.Line, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) }.padding(start = 16.dp))
    is Block.Items -> Column(verticalArrangement = Arrangement.spacedBy(7.dp)) { b.items.forEachIndexed { i, x -> Row {
        if (x.done != null) Box(Modifier.width(30.dp).padding(top = 3.dp)) { Icon(if (x.done) Icons.CircleCheck else Icons.Square, 18.dp, if (x.done) Colors.Ok else Colors.Quiet) } else LocalLook.current.first.let { size -> val line = (size.value * 25 / 16).sp
            // A dot of its own, in the middle of the first line: the one of the font is hardly visible.
            if (b.first != null) Label("${b.first + i}.", Modifier.widthIn(min = 26.dp).padding(end = 8.dp), size, color = Colors.Quiet, lineHeight = line)
            else Box(Modifier.width(26.dp).height(with(androidx.compose.ui.platform.LocalDensity.current) { line.toDp() }), Alignment.CenterStart) { Box(Modifier.padding(start = 4.dp).size(6.dp).background(Colors.Quiet, androidx.compose.foundation.shape.CircleShape)) } }
        Blocks(x.inside, Modifier.weight(1f), 7)
    } } }
    is Block.Table -> TableView(b)
    Block.Rule -> Line()
} }

/** Columns are as wide as they need to be. A table that is too wide can be moved sideways. */
@Composable
private fun TableView(t: Block.Table) {
    val columns = t.rows.maxOfOrNull { it.size } ?: return; val line = Colors.Line
    Box(Modifier.horizontalScroll(rememberScrollState())) {
        androidx.compose.ui.layout.Layout({ for (r in 0 until t.rows.size) for (c in 0 until columns) Box(Modifier.background(if (r == 0) Colors.Card else androidx.compose.ui.graphics.Color.Transparent).border(.5.dp, line).padding(12.dp, 8.dp)) { Inline(t.rows[r].getOrNull(c).orEmpty(), 15.sp, if (r == 0) FontWeight.Bold else FontWeight.Normal, Modifier.fillMaxWidth(), align = t.align.getOrElse(c) { TextAlign.Start }) } }) { cells, _ ->
            val max = 340.dp.roundToPx(); val widths = IntArray(columns) { c -> cells.filterIndexed { i, _ -> i % columns == c }.maxOf { it.maxIntrinsicWidth(Int.MAX_VALUE) }.coerceIn(56.dp.roundToPx(), max) }
            val heights = IntArray(t.rows.size) { r -> (0 until columns).maxOf { c -> cells[r * columns + c].minIntrinsicHeight(widths[c]) } }
            val placed = cells.mapIndexed { i, m -> m.measure(androidx.compose.ui.unit.Constraints.fixed(widths[i % columns], heights[i / columns])) }
            layout(widths.sum(), heights.sum()) { var y = 0; for (r in t.rows.indices) { var x = 0; for (c in 0 until columns) { placed[r * columns + c].place(x, y); x += widths[c] }; y += heights[r] } }
        }
    }
}

@Composable
private fun Inline(p: List<Piece>, size: TextUnit, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    val density = LocalDensity.current; val formulas = HashMap<String, InlineTextContent>(); val ready = Formulas.isReady
    if (!ready && p.any { it.formula }) LaunchedEffect(Unit) { Formulas.prepare() }
    val text = buildAnnotatedString {
        for (x in p) if (x.formula) {
            val id = "f${formulas.size}"; val c = remember(x.text, size, density, ready) { if (ready) inlineFormula(x.text, size * 1.05f, density) else null }
            if (c != null) { formulas[id] = c; appendInlineContent(id, x.text) } else withStyle(SpanStyle(Colors.Quiet, fontFamily = FontFamily.Monospace)) { append(x.text) }
        } else withStyle(SpanStyle(fontWeight = if (x.bold) FontWeight.Bold else null, fontStyle = if (x.italic) FontStyle.Italic else null, fontFamily = if (x.code) FontFamily.Monospace else null, background = if (x.code) Colors.Desk else androidx.compose.ui.graphics.Color.Unspecified, color = if (x.link) Colors.Highlight else androidx.compose.ui.graphics.Color.Unspecified, textDecoration = if (x.strike) TextDecoration.LineThrough else null)) { append(x.text) }
    }
    BasicText(text, modifier, textStyle(size, weight, lineHeight = if (formulas.isEmpty()) (size.value * 1.56f).sp else TextUnit.Unspecified).copy(textAlign = align), inlineContent = formulas)
}
