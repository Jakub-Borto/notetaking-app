package app.notetaking.application

import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.model.SlideRef

/** Size of one page of a PDF as it is seen, in units of 1/100 mm. */
class PdfPageSize(val width: Int, val height: Int)

/** A picture as plain numbers: ARGB, row by row. */
class Pixels(val width: Int, val height: Int, val argb: IntArray)

/** A piece of typed text with one look, at the place where it is on the screen. [baseline]: y of the line it stands on. */
class PdfTextRun(val text: String, val x: Float, val baseline: Float, val size: Float, val bold: Boolean, val italic: Boolean, val color: Int, /** Above 0: only the outlines of the letters, that thick. */ val outline: Float = 0f)

sealed interface PdfItem {
    val transform: Affine
    /** Ink or a shape, already without erased parts. [smooth]: ink is drawn as a curve, shapes with straight lines. */
    class Lines(val color: Int, val lines: List<InkPoints>, val smooth: Boolean, override val transform: Affine) : PdfItem
    class Picture(val path: String, val rect: IntRect, override val transform: Affine) : PdfItem
    class Text(val box: IntRect, val border: Int, val runs: List<PdfTextRun>, override val transform: Affine) : PdfItem
}

/** One page of the exported PDF. [rect]: the part of the content that it shows; it gives the page its size. */
class PdfPage(val rect: IntRect, val grid: Boolean, val slide: SlideRef?, val slidePath: String?, val items: List<PdfItem>) {
    /** PDF programs open pages of at most 5 meters. Only a whiteboard can be larger. */
    val shrink: Double get() = minOf(1.0, 500_000.0 / maxOf(rect.width, rect.height, 1))
}

/** Reading and writing PDFs. The original files are only ever read. */
interface PdfTools {
    /** Throws an ExpectedProblem with a plain message when the file has a password or is damaged (PDF-10). */
    suspend fun pages(path: String): List<PdfPageSize>
    suspend fun render(path: String, index: Int, width: Int): Pixels?
    /** Ink and text become vector, original pages keep their quality and their selectable text (PDF-8). */
    suspend fun write(pages: List<PdfPage>, title: String, target: String, progress: (Int) -> Unit = {})
    /** Joins and cuts files, for the limits of the AI service (AI-4). [parts]: file and pages, from and to inclusive. */
    suspend fun join(parts: List<Triple<String, Int, Int>>, target: String)
}
