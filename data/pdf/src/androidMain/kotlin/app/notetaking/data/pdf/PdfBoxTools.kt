package app.notetaking.data.pdf

import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument

/**
 * One file at a time is open for looking at it. Everything happens on background threads.
 * [asPng]: turns any picture that the app can show into an upright PNG.
 */
class PdfBoxTools(private val io: CoroutineDispatcher, private val fonts: (bold: Boolean, italic: Boolean) -> ByteArray, private val fallbacks: List<File>, private val asPng: (String) -> ByteArray) : PdfTools {
    private val lock = Mutex()
    private class Open(val path: String, val file: ParcelFileDescriptor, val pdf: PdfRenderer)
    private var open: Open? = null
    private fun document(path: String): PdfRenderer {
        open?.let { if (it.path == path) return it.pdf; it.pdf.close(); it.file.close(); open = null }
        val f = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
        val p = try { PdfRenderer(f) } catch (e: SecurityException) { f.close(); throw locked(e) } catch (e: java.io.IOException) { f.close(); throw damaged(e) }
        open = Open(path, f, p); return p
    }
    private fun locked(cause: Throwable) = ExpectedProblem("This PDF is protected with a password. Remove the password in the program it came from and import it again. Nothing was changed.", cause)
    private fun damaged(cause: Throwable) = ExpectedProblem("This PDF is damaged and cannot be read. Try to download it again. Nothing was changed.", cause)

    override suspend fun pages(path: String) = withContext(io) { lock.withLock {
        val d = document(path); if (d.pageCount == 0) throw damaged(IllegalStateException("No pages"))
        // Android only gives whole points here. The exact sizes come from the library that also exports.
        val exact = try { openPdf(path).use { x -> List(x.numberOfPages) { i -> val p = x.getPage(i); val b = p.cropBox; val turned = p.rotation % 180 != 0; PdfPageSize(((if (turned) b.height else b.width) / POINTS).toInt(), ((if (turned) b.width else b.height) / POINTS).toInt()) } } } catch (e: java.io.IOException) { throw damaged(e) }
        exact
    } }

    override suspend fun render(path: String, index: Int, width: Int): Pixels? = withContext(io) { lock.withLock {
        val d = document(path); if (index !in 0 until d.pageCount) return@withLock null
        d.openPage(index).use { p ->
            val h = maxOf(1, width * p.height / p.width); val b = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888); b.eraseColor(-1)
            p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val a = IntArray(width * h); b.getPixels(a, 0, width, 0, 0, width, h); b.recycle(); Pixels(width, h, a)
        }
    } }

    override suspend fun write(pages: List<PdfPage>, title: String, target: String, progress: (Int) -> Unit) = withContext(io) {
        val doc = newPdf()
        try {
            doc.documentInformation.title = title
            PdfBoxParts(doc, fonts, fallbacks, asPng).use { parts ->
                val content = PdfContent(parts)
                pages.forEachIndexed { i, p -> ensureActive(); parts.begin(); parts.add((p.rect.width * POINTS * p.shrink).toFloat(), (p.rect.height * POINTS * p.shrink).toFloat(), content.page(p)); progress(i + 1) }
                // Under another name first: half a PDF must never look like a finished one.
                val part = File("$target.part"); doc.save(part); java.nio.file.Files.move(part.toPath(), File(target).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
            Unit
        } finally { doc.close() }
    }

    override suspend fun join(parts: List<Triple<String, Int, Int>>, target: String) = withContext(io) {
        val doc = newPdf(); val open = HashMap<String, PDDocument>()
        try {
            for ((path, from, to) in parts) { val s = open.getOrPut(path) { openPdf(path) }; for (i in from..to) doc.importPage(s.getPage(i)).also { it.resources = s.getPage(i).resources } }
            val part = File("$target.part"); doc.save(part); java.nio.file.Files.move(part.toPath(), File(target).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); Unit
        } finally { doc.close(); open.values.forEach { it.close() } }
    }
}
