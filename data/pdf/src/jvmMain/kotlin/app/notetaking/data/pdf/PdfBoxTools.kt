package app.notetaking.data.pdf

import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer

/**
 * One file at a time is open for looking at it. Everything happens on background threads.
 * [asPng]: turns any picture that the app can show into an upright PNG.
 */
class PdfBoxTools(private val io: CoroutineDispatcher, private val fonts: (bold: Boolean, italic: Boolean) -> ByteArray, private val fallbacks: List<File>, private val asPng: (String) -> ByteArray) : PdfTools {
    private val lock = Mutex()
    private var open: Pair<String, PDDocument>? = null
    private fun document(path: String): PDDocument {
        open?.let { if (it.first == path) return it.second; it.second.close(); open = null }
        val d = try { openPdf(path) } catch (e: InvalidPasswordException) { throw locked(e) } catch (e: java.io.IOException) { throw damaged(e) }
        open = path to d; return d
    }
    private fun locked(cause: Throwable) = ExpectedProblem("This PDF is protected with a password. Remove the password in the program it came from and import it again. Nothing was changed.", cause)
    private fun damaged(cause: Throwable) = ExpectedProblem("This PDF is damaged and cannot be read. Try to download it again. Nothing was changed.", cause)

    override suspend fun pages(path: String) = withContext(io) { lock.withLock {
        val d = document(path); if (d.numberOfPages == 0) throw damaged(IllegalStateException("No pages"))
        List(d.numberOfPages) { i -> val p = d.getPage(i); val b = p.cropBox; val turned = p.rotation % 180 != 0; PdfPageSize(((if (turned) b.height else b.width) / POINTS).toInt(), ((if (turned) b.width else b.height) / POINTS).toInt()) }
    } }

    override suspend fun render(path: String, index: Int, width: Int): Pixels? = withContext(io) { lock.withLock {
        val d = document(path); if (index !in 0 until d.numberOfPages) return@withLock null
        val p = d.getPage(index); val w = if (p.rotation % 180 != 0) p.cropBox.height else p.cropBox.width
        val r = PDFRenderer(d); r.isSubsamplingAllowed = true
        val image = r.renderImage(index, width / w, ImageType.RGB)
        Pixels(image.width, image.height, image.getRGB(0, 0, image.width, image.height, null, 0, image.width))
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
