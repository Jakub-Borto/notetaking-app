package app.notetaking.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType

// The part of LaTeX that answers about mathematics, physics and computer science use. What it does not know is shown as it was written.

sealed interface Tex {
    class Row(val items: List<Tex>) : Tex
    enum class Kind { Letter, Upright, Operator, Relation, Punctuation, Big, Name }
    class Symbol(val text: String, val kind: Kind, val bold: Boolean = false) : Tex
    class Fraction(val top: Tex, val bottom: Tex, val line: Boolean = true) : Tex
    class Root(val of: Tex, val index: Tex?) : Tex
    class Script(val base: Tex, val sub: Tex?, val sup: Tex?) : Tex
    class Fence(val left: String, val body: Tex, val right: String) : Tex
    class Grid(val rows: List<List<Tex>>, val left: String, val right: String, val aligned: Boolean) : Tex
    class Accent(val of: Tex, val mark: Mark) : Tex { enum class Mark { Hat, Bar, Vector, Tilde, Dot, Dots, Under } }
    class Space(val em: Float) : Tex
}

object TexParser {
    private val LETTERS = ("alpha α beta β gamma γ delta δ epsilon ϵ varepsilon ε zeta ζ eta η theta θ vartheta ϑ iota ι kappa κ lambda λ mu μ nu ν xi ξ pi π varpi ϖ rho ρ varrho ϱ sigma σ varsigma ς tau τ upsilon υ phi ϕ varphi φ chi χ psi ψ omega ω " +
        "ell ℓ hbar ℏ imath ı jmath ȷ Re ℜ Im ℑ aleph ℵ partial ∂").pairs()
    private val UPRIGHT = ("Gamma Γ Delta Δ Theta Θ Lambda Λ Xi Ξ Pi Π Sigma Σ Upsilon Υ Phi Φ Psi Ψ Omega Ω infty ∞ nabla ∇ forall ∀ exists ∃ nexists ∄ emptyset ∅ varnothing ∅ angle ∠ triangle △ degree ° ldots … dots … cdots ⋯ vdots ⋮ ddots ⋱ prime ′ top ⊤ bot ⊥ neg ¬ lnot ¬ checkmark ✓ square □ blacksquare ■ " +
        "langle ⟨ rangle ⟩ lfloor ⌊ rfloor ⌋ lceil ⌈ rceil ⌉ lbrace { rbrace } vert | Vert ‖ mid | parallel ∥ backslash \\").pairs()
    private val OPERATORS = "times × cdot · div ÷ pm ± mp ∓ ast ∗ star ⋆ circ ∘ bullet • oplus ⊕ ominus ⊖ otimes ⊗ odot ⊙ cup ∪ cap ∩ setminus ∖ wedge ∧ land ∧ vee ∨ lor ∨ dagger † sqcup ⊔ amalg ⨿".pairs()
    private val RELATIONS = ("leq ≤ le ≤ geq ≥ ge ≥ neq ≠ ne ≠ approx ≈ equiv ≡ sim ∼ simeq ≃ cong ≅ propto ∝ ll ≪ gg ≫ in ∈ notin ∉ ni ∋ subset ⊂ subseteq ⊆ supset ⊃ supseteq ⊇ to → rightarrow → leftarrow ← gets ← leftrightarrow ↔ Rightarrow ⇒ implies ⟹ Leftarrow ⇐ iff ⟺ Leftrightarrow ⇔ mapsto ↦ longrightarrow ⟶ uparrow ↑ downarrow ↓ " +
        "perp ⊥ vdash ⊢ models ⊨ therefore ∴ because ∵ prec ≺ succ ≻ coloneqq ≔ doteq ≐").pairs()
    private val BIG = "sum ∑ prod ∏ coprod ∐ int ∫ iint ∬ iiint ∭ oint ∮ bigcup ⋃ bigcap ⋂ bigoplus ⨁ bigotimes ⨂ bigvee ⋁ bigwedge ⋀".pairs()
    private val NAMES = "sin cos tan cot sec csc arcsin arccos arctan sinh cosh tanh log ln lg exp lim limsup liminf max min sup inf det dim ker deg gcd arg Pr hom rank tr argmax argmin".split(' ').toSet()
    private val ACCENTS = mapOf("hat" to Tex.Accent.Mark.Hat, "widehat" to Tex.Accent.Mark.Hat, "bar" to Tex.Accent.Mark.Bar, "overline" to Tex.Accent.Mark.Bar, "vec" to Tex.Accent.Mark.Vector, "overrightarrow" to Tex.Accent.Mark.Vector, "tilde" to Tex.Accent.Mark.Tilde, "widetilde" to Tex.Accent.Mark.Tilde, "dot" to Tex.Accent.Mark.Dot, "ddot" to Tex.Accent.Mark.Dots, "underline" to Tex.Accent.Mark.Under)
    private val SPACES = mapOf("," to .17f, ":" to .22f, ";" to .28f, "!" to -.17f, " " to .3f, "quad" to 1f, "qquad" to 2f, "enspace" to .5f, "thinspace" to .17f)
    private const val DOUBLE = "ℂℍℕℙℚℝℤ"; private const val DOUBLE_FROM = "CHNPQRZ"
    private fun String.pairs() = trim().split(' ').chunked(2).associate { it[0] to it[1] }

    fun parse(s: String): Tex = Reader(s).run { val r = row(null); if (at < s.length) Tex.Row(listOf(r, Tex.Symbol(s.substring(at), Tex.Kind.Name))) else r }

    private class Reader(val s: String) {
        var at = 0; private var depth = 0
        private fun skip() { while (at < s.length && s[at].isWhitespace()) at++ }
        private fun word(): String { val from = at; while (at < s.length && s[at].isLetter() && s[at] < '\u0080') at++; if (at == from && at < s.length) at++; return s.substring(from, at) }
        private fun starts(t: String) = s.startsWith(t, at)

        /** Until one of the [ends], which is not consumed. */
        fun row(ends: List<String>?): Tex {
            val out = ArrayList<Tex>(); if (++depth > 60) { at = s.length; return Tex.Row(out) }
            while (true) {
                skip(); if (at >= s.length || ends != null && ends.any(::starts)) break
                if (s[at] == '}' && ends != null) break
                val c = s[at]
                if (c == '^' || c == '_' || c == '\'') {
                    val base = if (out.isEmpty()) Tex.Row(emptyList()) else out.removeAt(out.size - 1); var sub: Tex? = null; var sup: Tex? = null
                    while (at < s.length && (s[at] == '^' || s[at] == '_' || s[at] == '\'')) { val k = s[at++]; if (k == '\'') { var n = 1; while (at < s.length && s[at] == '\'') { at++; n++ }; val p = Tex.Symbol("′".repeat(n), Tex.Kind.Upright); sup = sup?.let { Tex.Row(listOf(it, p)) } ?: p } else { val a = argument(); if (k == '^') sup = sup?.let { Tex.Row(listOf(it, a)) } ?: a else sub = a }; val keep = at; skip(); if (at < s.length && s[at] !in "^_'") at = keep }
                    out += Tex.Script(base, sub, sup)
                } else out += atom()
            }
            depth--; return if (out.size == 1) out[0] else Tex.Row(out)
        }

        private fun argument(): Tex { skip(); if (at >= s.length) return Tex.Row(emptyList()); return if (s[at] == '{') group() else atom(true) }
        private fun group(): Tex { at++; val r = row(listOf("}")); if (at < s.length) at++; return r }
        private fun raw(): String { skip(); if (at >= s.length) return ""; if (s[at] != '{') return s[at++].toString(); val from = ++at; var d = 1; while (at < s.length) { if (s[at] == '{') d++ else if (s[at] == '}' && --d == 0) break; at++ }; return s.substring(from, at).also { at++ } }

        private fun atom(one: Boolean = false): Tex {
            val c = s[at]
            if (c == '{') return group()
            if (c == '\\') { at++; return command() }
            if (c.isDigit() && !one) { val from = at; while (at < s.length && (s[at].isDigit() || (s[at] == '.' || s[at] == ',') && at + 1 < s.length && s[at + 1].isDigit())) at++; return Tex.Symbol(s.substring(from, at), Tex.Kind.Upright) }
            at++
            return when { c.isLetter() -> Tex.Symbol(c.toString(), Tex.Kind.Letter); c == '-' -> Tex.Symbol("−", Tex.Kind.Operator); c in "+*" -> Tex.Symbol(if (c == '*') "∗" else "+", Tex.Kind.Operator); c in "=<>≤≥≠≈→∈" -> Tex.Symbol(c.toString(), Tex.Kind.Relation); c == ':' -> Tex.Symbol(":", Tex.Kind.Relation); c in ",;" -> Tex.Symbol(c.toString(), Tex.Kind.Punctuation); c == '~' -> Tex.Space(.3f); c == '&' -> Tex.Space(0f); else -> Tex.Symbol(c.toString(), Tex.Kind.Upright) }
        }

        private fun fence(): String { skip(); if (at >= s.length) return ""; if (s[at] == '\\') { at++; val w = word(); return when (w) { "{", "lbrace" -> "{"; "}", "rbrace" -> "}"; "|", "Vert", "lVert", "rVert" -> "‖"; "lvert", "rvert", "vert" -> "|"; else -> UPRIGHT[w] ?: "" } }; val c = s[at++]; return if (c == '.') "" else c.toString() }

        private fun command(): Tex {
            if (at >= s.length) return Tex.Symbol("\\", Tex.Kind.Upright)
            val w = word()
            SPACES[w]?.let { return Tex.Space(it) }; LETTERS[w]?.let { return Tex.Symbol(it, Tex.Kind.Letter) }; UPRIGHT[w]?.let { return Tex.Symbol(it, Tex.Kind.Upright) }; OPERATORS[w]?.let { return Tex.Symbol(it, Tex.Kind.Operator) }; RELATIONS[w]?.let { return Tex.Symbol(it, Tex.Kind.Relation) }; BIG[w]?.let { return Tex.Symbol(it, Tex.Kind.Big) }
            if (w in NAMES) return Tex.Symbol(w, Tex.Kind.Name)
            ACCENTS[w]?.let { return Tex.Accent(argument(), it) }
            return when (w) {
                "frac", "dfrac", "tfrac", "cfrac" -> Tex.Fraction(argument(), argument())
                "binom" -> Tex.Fence("(", Tex.Fraction(argument(), argument(), false), ")")
                "sqrt" -> { skip(); val i = if (at < s.length && s[at] == '[') { at++; val r = row(listOf("]")); if (at < s.length) at++; r } else null; Tex.Root(argument(), i) }
                "left" -> { val l = fence(); val body = row(listOf("\\right")); if (starts("\\right")) at += 6; Tex.Fence(l, body, fence()) }
                "big", "Big", "bigg", "Bigg", "bigl", "bigr", "Bigl", "Bigr", "middle" -> Tex.Symbol(fence(), Tex.Kind.Upright)
                "text", "textrm", "mbox", "operatorname", "mathrm", "textsf", "textnormal" -> { val t = raw(); if (w == "mathrm") Tex.Symbol(t, Tex.Kind.Upright) else Tex.Symbol(t, if (w == "operatorname") Tex.Kind.Name else Tex.Kind.Upright) }
                "textbf", "mathbf", "boldsymbol", "bm" -> { val inner = TexParser.parse(raw()); bold(inner) }
                "textit", "mathit" -> Tex.Symbol(raw(), Tex.Kind.Letter)
                "mathbb" -> Tex.Symbol(raw().map { c -> DOUBLE_FROM.indexOf(c).let { if (it >= 0) DOUBLE[it] else c } }.joinToString(""), Tex.Kind.Upright)
                "mathcal", "mathscr", "mathfrak", "displaystyle", "textstyle", "limits", "nolimits" -> if (w.startsWith("math")) argument() else Tex.Row(emptyList())
                "underbrace", "overbrace", "boxed" -> argument()
                "not" -> { val a = argument(); if (a is Tex.Symbol) Tex.Symbol(a.text + "\u0338", a.kind) else a }
                "begin" -> grid(raw())
                "\\" -> Tex.Space(1f)
                "{", "}", "%", "$", "#", "&", "_" -> Tex.Symbol(w, Tex.Kind.Upright)
                "|" -> Tex.Symbol("‖", Tex.Kind.Upright)
                "tag" -> { Tex.Row(listOf(Tex.Space(2f), Tex.Symbol("(${raw()})", Tex.Kind.Upright))) }
                else -> Tex.Symbol("\\$w", Tex.Kind.Upright)
            }
        }
        private fun bold(t: Tex): Tex = when (t) { is Tex.Symbol -> Tex.Symbol(t.text, if (t.kind == Tex.Kind.Letter && t.text[0] < '\u0080') Tex.Kind.Upright else t.kind, true); is Tex.Row -> Tex.Row(t.items.map(::bold)); is Tex.Script -> Tex.Script(bold(t.base), t.sub, t.sup); else -> t }

        private fun grid(name: String): Tex {
            val plain = name.removeSuffix("*"); if (plain == "array" || plain == "tabular") raw()
            val rows = ArrayList<ArrayList<Tex>>().apply { add(ArrayList()) }; val end = "\\end"
            while (at < s.length) {
                skip(); while (starts("\\hline")) { at += 6; skip() }
                rows.last() += row(listOf("&", "\\\\", end))
                if (starts("&")) at++ else if (starts("\\\\")) { at += 2; if (at < s.length && s[at] == '[') { while (at < s.length && s[at] != ']') at++; at++ }; rows += ArrayList<Tex>() } else { if (starts(end)) { at += 4; raw() }; break }
            }
            if (rows.size > 1 && rows.last().all { it is Tex.Row && it.items.isEmpty() }) rows.removeAt(rows.size - 1)
            val (l, r) = when (plain) { "pmatrix" -> "(" to ")"; "bmatrix" -> "[" to "]"; "Bmatrix" -> "{" to "}"; "vmatrix" -> "|" to "|"; "Vmatrix" -> "‖" to "‖"; "cases" -> "{" to ""; else -> "" to "" }
            return Tex.Grid(rows, l, r, plain in setOf("align", "aligned", "cases", "split", "eqnarray", "gather", "gathered"))
        }
    }
}

/** A measured formula. The baseline is [up] below its top. */
class TexBox(val width: Float, val up: Float, val down: Float, val draw: DrawScope.(x: Float, baseline: Float) -> Unit) { val height get() = up + down }

/** Turns a formula into boxes with fixed places. [size]: letter height in pixels. */
class TexLayout(private val measurer: TextMeasurer, private val color: Color) {
    private val empty = TexBox(0f, 0f, 0f) { _, _ -> }

    private fun text(t: String, size: Float, italic: Boolean = false, bold: Boolean = false): TexBox {
        val r = measurer.measure(t, TextStyle(color, TextUnit(size / measurer.density(), TextUnitType.Sp), if (bold) FontWeight.Bold else FontWeight.Normal, if (italic) FontStyle.Italic else FontStyle.Normal, fontFamily = FontFamily.Serif), softWrap = false, maxLines = 1)
        val base = r.firstBaseline; val up = minOf(base, size * .78f)
        return TexBox(r.size.width.toFloat(), up, size * .24f) { x, y -> drawText(r, topLeft = Offset(x, y - base)) }
    }
    private fun TextMeasurer.density() = measure("x", TextStyle(fontSize = TextUnit(100f, TextUnitType.Sp))).layoutInput.density.let { it.density * it.fontScale }

    fun box(t: Tex, size: Float, big: Boolean = true): TexBox = when (t) {
        is Tex.Row -> row(t.items, size, big)
        is Tex.Space -> TexBox(t.em * size, 0f, 0f) { _, _ -> }
        is Tex.Symbol -> when (t.kind) { Tex.Kind.Letter -> text(t.text, size, true, t.bold); Tex.Kind.Big -> large(t.text, size, big); else -> text(t.text, size, false, t.bold) }
        is Tex.Fraction -> fraction(t, size, big)
        is Tex.Root -> root(t, size, big)
        is Tex.Script -> script(t, size, big)
        is Tex.Fence -> { val b = box(t.body, size, big); fenced(t.left, b, t.right, size) }
        is Tex.Grid -> grid(t, size)
        is Tex.Accent -> accent(t, size, big)
    }

    /** The middle line of an equation, where fractions and brackets are centered. */
    private fun axis(size: Float) = size * .26f

    private fun large(t: String, size: Float, big: Boolean): TexBox { val s = size * if (big) 1.55f else 1.15f; val b = text(t, s); val shift = (b.up - b.down) / 2 - axis(size); return TexBox(b.width, b.up - shift, b.down + shift) { x, y -> b.draw(this, x, y + shift) } }

    private fun row(items: List<Tex>, size: Float, big: Boolean): TexBox {
        var x = 0f; var up = 0f; var down = 0f; val placed = ArrayList<Pair<Float, TexBox>>(); var before: Tex.Kind? = null
        fun kind(t: Tex): Tex.Kind? = when (t) { is Tex.Symbol -> t.kind; is Tex.Script -> kind(t.base); else -> null }
        items.forEachIndexed { i, t ->
            val k = kind(t); val b = box(t, size, big)
            // A minus at the start or after another sign belongs to the number.
            val unary = k == Tex.Kind.Operator && (i == 0 || before == Tex.Kind.Operator || before == Tex.Kind.Relation || before == Tex.Kind.Punctuation)
            val space = when { k == Tex.Kind.Operator && !unary -> .22f; k == Tex.Kind.Relation -> .28f; else -> 0f } * size
            if (k == Tex.Kind.Name && i > 0) x += size * .16f
            x += space; placed += x to b; x += b.width + space
            if (k == Tex.Kind.Name || k == Tex.Kind.Punctuation || k == Tex.Kind.Big) x += size * .16f
            up = maxOf(up, b.up); down = maxOf(down, b.down); before = k
        }
        return TexBox(x, up, down) { ox, y -> for ((at, b) in placed) b.draw(this, ox + at, y) }
    }

    private fun fraction(t: Tex.Fraction, size: Float, big: Boolean): TexBox {
        val s = if (big) size * .92f else size * .74f; val a = box(t.top, s, false); val b = box(t.bottom, s, false); val gap = size * .14f; val line = maxOf(1f, size * .055f); val w = maxOf(a.width, b.width) + size * .2f; val ax = axis(size)
        return TexBox(w + size * .1f, ax + gap + a.height, b.height + gap - ax) { x, y ->
            a.draw(this, x + (w - a.width) / 2, y - ax - gap - a.down); b.draw(this, x + (w - b.width) / 2, y - ax + gap + b.up)
            if (t.line) drawLine(color, Offset(x, y - ax), Offset(x + w, y - ax), line)
        }
    }

    private fun root(t: Tex.Root, size: Float, big: Boolean): TexBox {
        val b = box(t.of, size, big); val i = t.index?.let { box(it, size * .55f, false) }; val gap = size * .16f; val left = size * .62f; val extra = maxOf(0f, (i?.width ?: 0f) - size * .28f); val line = maxOf(1f, size * .055f)
        return TexBox(extra + left + b.width + size * .1f, b.up + gap + line, b.down) { x0, y ->
            val x = x0 + extra; val top = y - b.up - gap; val bottom = y + b.down
            drawPath(Path().apply { moveTo(x + size * .06f, y - size * .2f); lineTo(x + size * .18f, y - size * .27f); lineTo(x + size * .34f, bottom); lineTo(x + left - size * .06f, top); lineTo(x + left + b.width + size * .06f, top) }, color, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
            b.draw(this, x + left, y); i?.draw(this, x0, y - size * .36f)
        }
    }

    private fun script(t: Tex.Script, size: Float, big: Boolean): TexBox {
        val base = box(t.base, size, big); val s = size * .7f; val sub = t.sub?.let { box(it, s, false) } ?: empty; val sup = t.sup?.let { box(it, s, false) } ?: empty
        val symbol = t.base as? Tex.Symbol
        // Limits of sums stand above and below, those of integrals at the side.
        if (big && symbol != null && (symbol.kind == Tex.Kind.Big && symbol.text !in "∫∬∭∮" || symbol.text in setOf("lim", "max", "min", "sup", "inf", "limsup", "liminf", "argmax", "argmin"))) {
            val w = maxOf(base.width, sub.width, sup.width); val gap = size * .1f
            return TexBox(w, base.up + if (t.sup != null) gap + sup.height else 0f, base.down + if (t.sub != null) gap + sub.height else 0f) { x, y -> base.draw(this, x + (w - base.width) / 2, y); sup.draw(this, x + (w - sup.width) / 2, y - base.up - gap - sup.down); sub.draw(this, x + (w - sub.width) / 2, y + base.down + gap + sub.up) }
        }
        val tall = base.height > size * 1.4f; val rise = if (tall) base.up - sup.up * .55f else size * .38f; val drop = if (tall) base.down - sub.down * .2f else size * .2f
        return TexBox(base.width + maxOf(sub.width, sup.width) + size * .06f, maxOf(base.up, if (t.sup != null) rise + sup.up else 0f), maxOf(base.down, if (t.sub != null) drop + sub.down else 0f)) { x, y -> base.draw(this, x, y); if (t.sup != null) sup.draw(this, x + base.width + size * .04f, y - rise); if (t.sub != null) sub.draw(this, x + base.width + size * .02f, y + drop) }
    }

    private fun fenced(left: String, b: TexBox, right: String, size: Float): TexBox {
        val ax = axis(size); val half = maxOf(b.up - ax, b.down + ax, size * .5f) + size * .06f; val w = size * .34f; val l = if (left.isEmpty()) 0f else w; val r = if (right.isEmpty()) 0f else w
        return TexBox(l + b.width + r, half + ax, half - ax) { x, y -> bracket(left, x, y - ax, half, size); b.draw(this, x + l, y); bracket(right, x + l + b.width, y - ax, half, size) }
    }
    /** Brackets are drawn, so that they get as high as their content. */
    private fun DrawScope.bracket(c: String, x: Float, mid: Float, half: Float, size: Float) {
        if (c.isEmpty()) return
        val a = x + size * .1f; val b = x + size * .25f; val t = mid - half; val e = mid + half; val s = Stroke(maxOf(1.2f, size * .06f), cap = StrokeCap.Round, join = StrokeJoin.Round); val m = (a + b) / 2; val p = Path()
        when (c) {
            "(" -> { p.moveTo(b, t); p.quadraticTo(a - (b - a), mid, b, e) }; ")" -> { p.moveTo(a, t); p.quadraticTo(b + (b - a), mid, a, e) }
            "[" -> { p.moveTo(b, t); p.lineTo(a, t); p.lineTo(a, e); p.lineTo(b, e) }; "]" -> { p.moveTo(a, t); p.lineTo(b, t); p.lineTo(b, e); p.lineTo(a, e) }
            "⌊" -> { p.moveTo(a, t); p.lineTo(a, e); p.lineTo(b, e) }; "⌋" -> { p.moveTo(b, t); p.lineTo(b, e); p.lineTo(a, e) }; "⌈" -> { p.moveTo(b, t); p.lineTo(a, t); p.lineTo(a, e) }; "⌉" -> { p.moveTo(a, t); p.lineTo(b, t); p.lineTo(b, e) }
            "{" -> { p.moveTo(b, t); p.quadraticTo(m, t, m, t + half * .3f); p.lineTo(m, mid - half * .2f); p.quadraticTo(m, mid, a, mid); p.quadraticTo(m, mid, m, mid + half * .2f); p.lineTo(m, e - half * .3f); p.quadraticTo(m, e, b, e) }
            "}" -> { p.moveTo(a, t); p.quadraticTo(m, t, m, t + half * .3f); p.lineTo(m, mid - half * .2f); p.quadraticTo(m, mid, b, mid); p.quadraticTo(m, mid, m, mid + half * .2f); p.lineTo(m, e - half * .3f); p.quadraticTo(m, e, a, e) }
            "⟨", "<" -> { p.moveTo(b, t); p.lineTo(a, mid); p.lineTo(b, e) }; "⟩", ">" -> { p.moveTo(a, t); p.lineTo(b, mid); p.lineTo(a, e) }
            "‖" -> { p.moveTo(a, t); p.lineTo(a, e); p.moveTo(b, t); p.lineTo(b, e) }; "/" -> { p.moveTo(b, t); p.lineTo(a, e) }
            else -> { p.moveTo(m, t); p.lineTo(m, e) }
        }
        drawPath(p, color, style = s)
    }

    private fun grid(t: Tex.Grid, size: Float): TexBox {
        val cells = t.rows.map { r -> r.map { box(it, size, t.aligned) } }; val columns = cells.maxOfOrNull { it.size } ?: 0; if (columns == 0) return empty
        val widths = List(columns) { c -> cells.maxOf { it.getOrNull(c)?.width ?: 0f } }; val gap = if (t.left == "{") size else if (t.aligned) size * .2f else size * .8f; val line = size * .32f
        val ups = cells.map { r -> maxOf(size * .7f, r.maxOfOrNull { it.up } ?: 0f) }; val downs = cells.map { r -> maxOf(size * .22f, r.maxOfOrNull { it.down } ?: 0f) }
        val height = ups.sum() + downs.sum() + line * (cells.size - 1); val width = widths.sum() + gap * (columns - 1); val ax = axis(size)
        val side = if (t.left.isEmpty()) 0f else size * .14f
        val b = TexBox(width + side * 2, height / 2 + ax, height / 2 - ax) { x0, y ->
            val x = x0 + side; var top = y - ax - height / 2
            for ((i, r) in cells.withIndex()) { var cx = x; for ((c, cell) in r.withIndex()) { val free = widths[c] - cell.width; val left = t.left == "{" || t.aligned && c % 2 == 1; cell.draw(this, cx + if (left) 0f else if (t.aligned) free else free / 2, top + ups[i]); cx += widths[c] + gap }; top += ups[i] + downs[i] + line }
        }
        return fenced(t.left, b, t.right, size)
    }

    private fun accent(t: Tex.Accent, size: Float, big: Boolean): TexBox {
        val b = box(t.of, size, big); val s = Stroke(maxOf(1f, size * .055f), cap = StrokeCap.Round, join = StrokeJoin.Round); val h = size * .2f
        // Small letters do not fill their line.
        val low = (t.of as? Tex.Symbol)?.let { it.text.length == 1 && it.text[0] in "acemnorsuvwxzαγεικμνοπρστυωϵ" } == true; val top = if (low) size * .5f else b.up
        if (t.mark == Tex.Accent.Mark.Under) return TexBox(b.width, b.up, b.down + h * .5f) { x, y -> b.draw(this, x, y); drawLine(color, Offset(x, y + b.down), Offset(x + b.width, y + b.down), s.width) }
        return TexBox(b.width, maxOf(b.up, top + h * 1.3f), b.down) { x, y ->
            b.draw(this, x, y); val m = x + b.width / 2 + size * .05f; val w = maxOf(b.width / 2 - size * .02f, size * .16f); val l = y - top - h * .35f; val p = Path()
            when (t.mark) {
                Tex.Accent.Mark.Bar -> { p.moveTo(m - w, l); p.lineTo(m + w, l) }; Tex.Accent.Mark.Hat -> { val c = minOf(w, size * .3f); p.moveTo(m - c, l); p.lineTo(m, l - h * .7f); p.lineTo(m + c, l) }
                Tex.Accent.Mark.Vector -> { p.moveTo(m - w, l); p.lineTo(m + w, l); p.moveTo(m + w - h * .5f, l - h * .4f); p.lineTo(m + w, l); p.lineTo(m + w - h * .5f, l + h * .4f) }
                Tex.Accent.Mark.Tilde -> { val c = minOf(w, size * .3f); p.moveTo(m - c, l); p.quadraticTo(m - c / 2, l - h * .8f, m, l - h * .3f); p.quadraticTo(m + c / 2, l + h * .1f, m + c, l - h * .6f) }
                Tex.Accent.Mark.Dot -> drawCircle(color, size * .05f, Offset(m, l - h * .2f)); Tex.Accent.Mark.Dots -> { drawCircle(color, size * .05f, Offset(m - size * .12f, l - h * .2f)); drawCircle(color, size * .05f, Offset(m + size * .12f, l - h * .2f)) }
                Tex.Accent.Mark.Under -> Unit
            }
            if (!p.isEmpty) drawPath(p, color, style = s)
        }
    }
}
