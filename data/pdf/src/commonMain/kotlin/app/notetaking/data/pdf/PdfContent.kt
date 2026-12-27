package app.notetaking.data.pdf

import app.notetaking.application.PdfItem
import app.notetaking.application.PdfPage
import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.GRID
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.InkOutline
import app.notetaking.domain.ink.PathSink
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** 1/100 mm in PDF points. */
const val POINTS = 72.0 / 2540.0

/** An original page and the box in points where it draws itself, with y pointing up. */
class PdfSlide(val name: String, val x: Float, val y: Float, val width: Float, val height: Float)

/** What the PDF library of each device has to provide. Names are those of the resources of the current page. */
interface PdfParts {
    /** An original PDF page as a building block. */
    fun slide(path: String, index: Int): PdfSlide
    fun picture(path: String): String
    /** Splits a text into parts that one font can show: name of the font and the encoded letters. */
    fun encode(text: String, bold: Boolean, italic: Boolean): List<Pair<String, ByteArray>>
    /** Width of encoded letters at size 1. */
    fun widthOf(font: String, letters: ByteArray): Float
}

/** Writes the drawing commands of a page. The same on both devices, so the files are the same too. */
class PdfContent(private val parts: PdfParts) {
    private val out = StringBuilder(1 shl 16)
    private val outline = InkOutline(1 shl 13)

    /** Eight decimals: the factor from units to points is small, and four would make an A4 page 0.3 mm too small. */
    private fun n(v: Double): String {
        val r = (v * 1e8).roundToLong(); if (r == 0L) return "0"
        val a = abs(r); val f = (a % 100_000_000).toString().padStart(8, '0').trimEnd('0')
        return (if (r < 0) "-" else "") + a / 100_000_000 + if (f.isEmpty()) "" else ".$f"
    }
    private fun matrix(m: Affine) { out.append(n(m.a)).append(' ').append(n(m.b)).append(' ').append(n(m.c)).append(' ').append(n(m.d)).append(' ').append(n(m.e)).append(' ').append(n(m.f)).append(" cm\n") }
    private fun color(argb: Int, op: String) { for (s in intArrayOf(16, 8, 0)) out.append(n((argb shr s and 0xFF) / 255.0)).append(' '); out.append(op).append('\n') }

    /** Whole units are 0.01 mm, which is finer than any printer. */
    private val sink = object : PathSink {
        private fun point(x: Float, y: Float) { out.append(x.roundToInt()).append(' ').append(y.roundToInt()) }
        override fun moveTo(x: Float, y: Float) { point(x, y); out.append(" m\n") }
        override fun lineTo(x: Float, y: Float) { point(x, y); out.append(" l\n") }
        override fun close() { out.append("h\n") }
    }

    fun page(p: PdfPage): ByteArray {
        out.setLength(0)
        val r = p.rect
        // From here on everything is in page units with y pointing down, like in the app.
        out.append("q\n"); val k = POINTS * p.shrink; matrix(Affine(k, 0.0, 0.0, -k, -r.x0 * k, r.y1 * k))
        out.append("${r.x0} ${r.y0} ${r.width} ${r.height} re W n\n")
        if (p.grid) grid(r)
        val s = p.slide
        if (s != null && p.slidePath != null) {
            val o = parts.slide(p.slidePath!!, s.index); val kx = s.width / o.width.toDouble(); val ky = s.height / o.height.toDouble()
            out.append("q\n"); matrix(Affine(kx, 0.0, 0.0, -ky, -o.x * kx, s.height + o.y * ky)); out.append("/${o.name} Do\nQ\n")
        }
        for (i in p.items) { out.append("q\n"); if (i.transform != Affine.IDENTITY) matrix(i.transform); item(i); out.append("Q\n") }
        out.append("Q\n")
        return out.toString().encodeToByteArray()
    }

    private fun grid(r: IntRect) {
        color(0xDCE4EE, "RG"); out.append("20 w\n")
        var x = r.x0.floorDiv(GRID) * GRID; while (x <= r.x1) { out.append("$x ${r.y0} m $x ${r.y1} l\n"); x += GRID }
        var y = r.y0.floorDiv(GRID) * GRID; while (y <= r.y1) { out.append("${r.x0} $y m ${r.x1} $y l\n"); y += GRID }
        out.append("S\n")
    }

    private fun item(i: PdfItem) = when (i) {
        is PdfItem.Lines -> { color(i.color, "rg"); for (l in i.lines) { if (i.smooth) outline.build(l, sink, 1.5f) else outline.buildStraight(l, sink, 1.5f); out.append("f\n") } }
        is PdfItem.Picture -> { val name = parts.picture(i.path); val r = i.rect; matrix(Affine(r.width.toDouble(), 0.0, 0.0, -r.height.toDouble(), r.x0.toDouble(), r.y1.toDouble())); out.append("/$name Do\n"); Unit }
        is PdfItem.Text -> {
            val b = i.box
            if (i.border != 0) { color(0xFFFFFF, "rg"); color(i.border, "RG"); out.append("24 w\n"); roundRect(b, 140); out.append("B\n") }
            for (t in i.runs) {
                color(t.color, "rg"); var x = t.x.toDouble()
                if (t.outline > 0) { color(t.color, "RG"); out.append(n(t.outline.toDouble())).append(" w 1 Tr\n") }
                for ((font, bytes) in parts.encode(t.text, t.bold, t.italic)) {
                    out.append("BT\n/$font ").append(n(t.size.toDouble())).append(" Tf\n1 0 0 -1 ").append(n(x)).append(' ').append(n(t.baseline.toDouble())).append(" Tm\n<")
                    for (k in bytes) { val v = k.toInt() and 0xFF; out.append(HEX[v shr 4]).append(HEX[v and 15]) }
                    out.append("> Tj\nET\n")
                    x += parts.widthOf(font, bytes) * t.size
                }
                if (t.outline > 0) out.append("0 Tr\n")
            }
        }
    }

    private fun roundRect(b: IntRect, r: Int) {
        val k = (r * 0.45).roundToInt()
        out.append("${b.x0 + r} ${b.y0} m ${b.x1 - r} ${b.y0} l ${b.x1 - k} ${b.y0} ${b.x1} ${b.y0 + k} ${b.x1} ${b.y0 + r} c ${b.x1} ${b.y1 - r} l ${b.x1} ${b.y1 - k} ${b.x1 - k} ${b.y1} ${b.x1 - r} ${b.y1} c ${b.x0 + r} ${b.y1} l ${b.x0 + k} ${b.y1} ${b.x0} ${b.y1 - k} ${b.x0} ${b.y1 - r} c ${b.x0} ${b.y0 + r} l ${b.x0} ${b.y0 + k} ${b.x0 + k} ${b.y0} ${b.x0 + r} ${b.y0} c h\n")
    }

    private companion object { const val HEX = "0123456789ABCDEF" }
}
