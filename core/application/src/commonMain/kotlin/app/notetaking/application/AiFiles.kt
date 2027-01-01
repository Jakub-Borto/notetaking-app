package app.notetaking.application

/** Files for the user on their way out of the app. */
interface Packer {
    /** A new, empty folder with this name. */
    suspend fun folder(name: String): String
    suspend fun text(path: String, text: String)
    /** A text file exactly as it is, or null when it is not text. */
    suspend fun read(path: String): String?
    suspend fun copy(from: String, to: String)
    suspend fun zip(files: List<OutFile>, target: String, /** From 0 to 1. */ progress: (Float) -> Unit = {})
    /** Removes what [folder] made, when it is not needed any more. */
    suspend fun clean()
    /** Bytes of everything in a folder. */
    suspend fun size(path: String): Long
}

object NoPacker : Packer {
    override suspend fun folder(name: String) = throw UnsupportedOperationException(); override suspend fun text(path: String, text: String) = throw UnsupportedOperationException()
    override suspend fun copy(from: String, to: String) = throw UnsupportedOperationException(); override suspend fun zip(files: List<OutFile>, target: String, progress: (Float) -> Unit) = throw UnsupportedOperationException()
    override suspend fun read(path: String): String? = throw UnsupportedOperationException(); override suspend fun clean() = Unit; override suspend fun size(path: String) = 0L
}

/** Something from a lecture that can go to the AI service. [pages]: only for PDFs. [text]: only for AI notes from before they were PDFs. */
class AiPart(val kind: Kind, val name: String, val path: String = "", val extension: String = "pdf", val pages: Int = 0, val text: String = "", /** Where it is from. */ val id: app.notetaking.domain.model.Id = "") { enum class Kind { Note, Slides, Recording, AiNote, AiPdf } }

/** One file to make: pages of PDFs, a text, or a copy. */
class AiFile(val name: String, val pdf: List<Triple<String, Int, Int>> = emptyList(), val text: String? = null, val copyOf: String? = null)

/** What the app copies: the user's own words, and the sentence about the MD file (AI-8). */
object AiPrompt {
    /** Long instructions are some pages. More than this is the wrong file. */
    const val MAX_BYTES = 500_000L
    private val ENDINGS = setOf("md", "markdown", "txt")
    fun fits(name: String) = name.substringAfterLast('.', "").lowercase() in ENDINGS

    /** [zip]: the laptop always makes one. The tablet and the phone share the files, or one zip. */
    fun text(own: String?, file: String?, zip: Boolean): String? = listOfNotNull(own, file?.let {
        if (zip) "I added a zip file. Open “$it” in it and do exactly what it says. The other files in the zip are the material for it."
        else "Open “$it” in the files that I added (they can be in one zip) and do exactly what it says. The other files are the material for it."
    }).joinToString("\n\n").ifEmpty { null }
}

/** Fits everything into the limits of the AI service (AI-4). */
object AiPlan {
    const val MAX_FILES = 20; const val MAX_PAGES = 100

    /** [more]: files that are added afterwards and count too. */
    fun plan(parts: List<AiPart>, more: Int = 0, /** Names that are given away already. */ taken: List<String> = emptyList()): List<AiFile> {
        fun single(p: AiPart) = when (p.kind) { AiPart.Kind.Note, AiPart.Kind.Slides, AiPart.Kind.AiPdf -> pdfs(p.name, listOf(p)); AiPart.Kind.AiNote -> listOf(AiFile("${p.name}.md", text = p.text)); AiPart.Kind.Recording -> listOf(AiFile("${p.name}.${p.extension}", copyOf = p.path)) }
        var groups = parts.map { listOf(it) }; val names = mapOf(AiPart.Kind.Note to "My notes", AiPart.Kind.Slides to "Slides", AiPart.Kind.AiNote to "AI notes", AiPart.Kind.AiPdf to "AI notes")
        fun files() = groups.flatMap { g -> if (g.size == 1) single(g[0]) else if (g[0].kind == AiPart.Kind.AiNote) listOf(AiFile("AI notes.md", text = g.joinToString("\n\n---\n\n") { "# ${it.name}\n\n${it.text}" })) else pdfs(names.getValue(g[0].kind), g) }
        // Notes are combined first, then slides, then AI notes. Recordings always stay as they are.
        for (kind in listOf(AiPart.Kind.Note, AiPart.Kind.Slides, AiPart.Kind.AiNote, AiPart.Kind.AiPdf)) { if (files().size + more <= MAX_FILES) break; val same = parts.filter { it.kind == kind }; if (same.size > 1) groups = (groups.filter { it[0].kind != kind } + listOf(same)).sortedBy { it[0].kind } }
        return unique(files(), taken)
    }

    /** One or more PDFs of at most 100 pages with everything from [parts] in order. */
    private fun pdfs(name: String, parts: List<AiPart>): List<AiFile> {
        val out = ArrayList<List<Triple<String, Int, Int>>>(); var now = ArrayList<Triple<String, Int, Int>>(); var room = MAX_PAGES
        for (p in parts) { var from = 0; while (from < p.pages) { if (room == 0) { out += now; now = ArrayList(); room = MAX_PAGES }; val n = minOf(room, p.pages - from); now += Triple(p.path, from, from + n - 1); from += n; room -= n } }
        if (now.isNotEmpty()) out += now
        return out.mapIndexed { i, l -> AiFile(if (out.size == 1) "$name.pdf" else "$name (part ${i + 1} of ${out.size}).pdf", l) }
    }

    /** Two notes can have the same name. Files cannot, and Windows does not tell capital letters apart. */
    private fun unique(files: List<AiFile>, taken: List<String>): List<AiFile> {
        val used = taken.mapTo(HashSet()) { it.lowercase() }
        return files.map { f -> var name = f.name; var i = 2; while (!used.add(name.lowercase())) name = "${f.name.substringBeforeLast('.')} ${i++}.${f.name.substringAfterLast('.')}"; AiFile(name, f.pdf, f.text, f.copyOf) }
    }
}
