package app.notetaking.data.files

import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.application.study.Pictures
import app.notetaking.application.study.QuestionZip
import app.notetaking.application.study.Unpacker
import app.notetaking.application.study.ZipPicture
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** Unpacks question files into [folder]. The file comes from outside, so nothing in it decides where something is written (IMP-8). */
class ZipReader(private val folder: File, private val io: CoroutineDispatcher, private val mostFiles: Int = 1000, private val mostBytes: Long = 300L shl 20, private val mostJson: Long = 20L shl 20) : Unpacker {
    override suspend fun open(path: String): QuestionZip = withContext(io) {
        val file = File(path); val start = file.inputStream().use { i -> ByteArray(4).let { b -> b.copyOf(maxOf(0, i.read(b))) } }
        // Zips begin with "PK". Everything else is read as JSON without pictures.
        if (start.size < 2 || start[0] != 'P'.code.toByte() || start[1] != 'K'.code.toByte()) {
            if (file.length() > mostJson) throw ExpectedProblem("This file is too large for a question file. Nothing was changed.")
            return@withContext QuestionZip(file.readText(), emptyMap())
        }
        val out = File(folder, "questions-${System.nanoTime()}").apply { mkdirs() }
        try { ZipFile(file).use { zip ->
            // Macs add a folder of their own with copies that are not pictures.
            val all = zip.entries().asSequence().filter { !it.isDirectory }.map { Pictures.plain(it.name) to it }.filter { (n, _) -> isInside(n) && !n.startsWith("__MACOSX/") && !n.substringAfterLast('/').startsWith("._") }.toList()
            if (all.size > mostFiles) throw ExpectedProblem("This zip has ${all.size} files, but a question file has at most $mostFiles. Nothing was changed.")
            val main = all.filter { it.first.substringAfterLast('/') == "questions.json" }.minByOrNull { (n, _) -> n.count { it == '/' } } ?: throw ExpectedProblem("There is no questions.json in this zip. Nothing was changed.")
            // One folder around everything is fine (FILE-1).
            val around = main.first.removeSuffix("questions.json"); var left = mostBytes
            /** Counts what really comes out, because a zip can lie about its sizes. */
            fun unpack(e: java.util.zip.ZipEntry, most: Long, write: (ByteArray, Int) -> Unit) { var n = 0L; zip.getInputStream(e).use { i -> val b = ByteArray(1 shl 16); while (true) { val r = i.read(b); if (r < 0) break; ensureActive(); n += r; left -= r; if (n > most || left < 0) throw ExpectedProblem("This zip is too large for a question file. Nothing was changed."); write(b, r) } } }
            val json = java.io.ByteArrayOutputStream(); unpack(main.second, mostJson) { b, n -> json.write(b, 0, n) }
            val pictures = HashMap<String, ZipPicture>()
            for ((i, p) in all.withIndex()) {
                val (name, e) = p; if (p === main || !name.startsWith(around)) continue
                // Its name inside the zip is only a word here. The file on the disk has a number.
                val to = File(out, "$i"); to.outputStream().use { o -> unpack(e, mostBytes) { b, n -> o.write(b, 0, n) } }
                pictures[name.removePrefix(around)] = ZipPicture(to.path, kind(to))
            }
            QuestionZip(json.toByteArray().decodeToString(), pictures)
        } } catch (e: IOException) { out.deleteRecursively(); throw ExpectedProblem("This zip is damaged and can’t be read. Nothing was changed.", e) } catch (e: ExpectedProblem) { out.deleteRecursively(); throw e }
    }

    private fun isInside(name: String) = !name.startsWith("/") && ':' !in name && name.split('/').none { it == ".." }

    /** From the content, because a name can say anything. */
    private fun kind(f: File): String? {
        val b = f.inputStream().use { i -> ByteArray(8).let { it.copyOf(maxOf(0, i.read(it))) } }.map { it.toInt() and 255 }
        return if (b == listOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) "png" else if (b.take(3) == listOf(0xFF, 0xD8, 0xFF)) "jpg" else null
    }
}
