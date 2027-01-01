package app.notetaking.application.study

import app.notetaking.application.AiFile
import app.notetaking.application.AiPart
import app.notetaking.domain.model.*
import kotlinx.serialization.json.*

/** A file that the user gives to Claude, as the prompt names it. [key]: null for own notes, which are never a source (SRC-5). */
class SentFile(val name: String, val pages: Int, val key: SourceKey?)

/** What the app copies for a quiz: the user's prompt and the part that the user never sees (MAKE-4 to MAKE-7). */
object QuizPrompt {
    /** Used until the user writes one (MAKE-5). */
    const val FIRST = "Make questions that help me learn this lecture for an exam.\nAbout 10 choice questions, 5 open questions and 10 flashcards.\nUse different question types where they fit.\nAsk about understanding, not about small details."
    const val EXISTING = "existing-questions.json"

    /** [existing]: their file goes along, so only new questions are wanted. [topics]: often wrong. */
    fun text(prompt: String, files: List<SentFile>, existing: Boolean = false, topics: List<String> = emptyList()): String = buildString {
        appendLine(prompt.trim()); appendLine()
        if (existing) {
            appendLine("I already have the questions in $EXISTING. Some of them I deleted on purpose.\nMake only new ones and do not repeat any of them in other words.\nReturn only the new ones. Pictures of old questions are not in the files, so do\nnot name them.")
            if (topics.isNotEmpty()) appendLine("I often get these topics wrong, so make more about them: ${topics.joinToString("; ")}")
            appendLine()
        }
        appendLine(RULES); appendLine(); appendLine("Files:")
        for (f in files) f.key?.let { k -> appendLine("${k.key} = \"${f.name}\", pages 1 to ${f.pages}") }
        for (f in files) if (f.key == null) appendLine("my own notes, never a source: \"${f.name}\"")
        if (existing) appendLine("my existing questions: \"$EXISTING\"")
        appendLine(); append(FORMAT)
    }

    private val RULES = """
        Rules for the content:
        - Every question and every card needs at least one source page from the
          slides and one from the AI note. Mark the one page that helps most as "main".
          If one of the two really has no such page, give only the other one. Keep the
          question. Never invent a page.
        - If something is only in my own notes, and neither in the slides nor in the
          AI note, leave "sources" empty and add "onlyInNotes": true.
        - "page" is the page of the PDF file, starting at 1, not a number printed on it.
        - If a drawing, diagram, graph or table helps, make one, or cut it out of the
          files. Save it as PNG in img and put it where it belongs, in the question,
          an option, the explanation or a card: ![what it shows](img/name.png)
        - A picture in the question must not show the answer.
        - Every picture that you name must be in the zip.
        - Texts may use Markdown: bold, code, lists and tables. No HTML.
        - Write formulas as LaTeX: ${'$'}x^2${'$'} in a line, ${'$'}${'$'}\\int_0^1 x\\,dx${'$'}${'$'} on its own line.
          In JSON every backslash is written twice.
        - Wrong options must be believable. Do not repeat a question in other words.
        - For open questions, write a model answer and a list of points with scores.
        - Check every answer again before you finish.
    """.trimIndent()

    /** One example of every type. A test reads them with the same code as a real file. */
    val EXAMPLES = listOf(
        """{ "id": "q1", "type": "single", "topic": "Indexes", "question": "The table is sorted on `AccNo`.\n\n![Three blocks next to each other](img/blocks.png)\n\nWhich index can be sparse?", "options": ["Only the index on `AccNo`", "Only the index on `Branch`", "Both", "Neither"], "correct": [0], "explanation": "A sparse index has one entry per block, so the file must be sorted on that column.", "sources": [{ "file": "slides-1", "page": 34, "main": true }, { "file": "ai-note-1", "page": 5 }] }""",
        """{ "id": "q2", "type": "single", "topic": "Indexes", "question": "A secondary index can be sparse.", "options": ["True", "False"], "correct": [1], "fixedOrder": true, "explanation": "The file is not sorted on that column.", "sources": [{ "file": "slides-1", "page": 36, "main": true }, { "file": "ai-note-1", "page": 5 }] }""",
        """{ "id": "q3", "type": "multiple", "topic": "Column stores", "question": "What is true for a column store?", "options": ["It reads only the columns it needs", "Its values compress well", "It is best for reading one whole row"], "correct": [0, 1], "explanation": "A whole row is spread over all column files.", "sources": [{ "file": "slides-1", "page": 12, "main": true }, { "file": "ai-note-1", "page": 2 }] }""",
        """{ "id": "q4", "type": "order", "topic": "Memory", "question": "Put these from fastest to slowest.", "steps": ["CPU cache", "Main memory", "SSD"], "explanation": "Further away from the CPU is slower.", "sources": [{ "file": "slides-1", "page": 4, "main": true }, { "file": "ai-note-1", "page": 1 }] }""",
        """{ "id": "q5", "type": "match", "topic": "Terms", "question": "Match each term with its meaning.", "pairs": [["Tombstone", "A record marked as deleted"], ["Sparse index", "One entry per block"], ["Unspanned", "Only whole records in a block"]], "explanation": "A tombstone leaves a hole in the block.", "sources": [{ "file": "slides-1", "page": 21, "main": true }, { "file": "ai-note-1", "page": 3 }] }""",
        """{ "id": "q6", "type": "typed", "topic": "Blocks", "question": "How many records of 40 B fit into a block of 8,192 B?", "number": { "value": 204, "tolerance": 0 }, "explanation": "${'$'}\\lfloor 8192 / 40 \\rfloor = 204${'$'}", "sources": [{ "file": "slides-1", "page": 18, "main": true }, { "file": "ai-note-1", "page": 3 }] }""",
        """{ "id": "q7", "type": "typed", "topic": "Compression", "question": "What is the short name for run-length encoding?", "accept": ["RLE"], "explanation": "It stores a value and how often it repeats.", "sources": [{ "file": "slides-1", "page": 15, "main": true }, { "file": "ai-note-1", "page": 2 }] }""",
        """{ "id": "q8", "type": "open", "topic": "Slotted block", "question": "Why is the free space of a slotted block in the middle?", "answer": "Slots grow from the start and records from the end, so nothing has to be shifted.", "points": [{ "text": "Slots and records grow towards each other", "score": 2 }, { "text": "Nothing has to be shifted", "score": 1 }], "context": "Slotted block: header, slot array, free space, records from the end.", "explanation": "", "sources": [{ "file": "slides-1", "page": 25, "main": true }, { "file": "ai-note-1", "page": 4 }] }""",
        """{ "id": "c1", "type": "card", "topic": "Blocks", "front": "What is a tombstone?", "back": "A record that is only marked as deleted.", "sources": [], "onlyInNotes": true }""",
    )

    private val FORMAT = """
        Give me two zip files, one that ends with "Quiz.zip" and one that ends with
        "Flashcards.zip". The first has all questions, the second has only the items of
        the type card. If I want only one of the two, make only that one.
        Each zip contains its own questions.json and a folder img with the pictures
        that its own items name, as PNG. Follow this format exactly. Here is one example
        of every type:

        { "format": 1, "lecture": "Name of the lecture", "items": [
    """.trimIndent() + "\n" + EXAMPLES.joinToString(",\n") + "\n] }\n\n" + """
        - Every item has id, type, topic and sources. All except card have question and explanation.
        - single: 2 to 5 options, "correct" has exactly one number, counted from 0.
          True or false is single with two options and "fixedOrder": true.
        - multiple: 3 to 6 options, "correct" has all right numbers.
        - order: 3 to 8 steps, written in the right order. match: 3 to 6 pairs.
        - typed: either "number" or "accept" with all texts that count as right.
        - open: "context" has the text that is needed to grade the answer. If the question
          has a picture, say in context in words what it shows.
        - card: "front" and "back" instead of question and explanation.
    """.trimIndent()

    /** Keys for files that go out. One that stood for the same pages before keeps its name, and no name is ever used for something else (FILE-6). */
    fun name(files: List<AiFile>, partOf: (String) -> AiPart?, known: Set<SourceKey>): List<SentFile> {
        val used = known.mapTo(HashSet()) { it.key }; val out = ArrayList<SentFile>(); var stem = ""; var letter = 'a'; var before: AiPart? = null
        for (f in files) {
            var at = 0; val parts = f.pdf.mapNotNull { (path, from, to) -> val p = partOf(path); val n = to - from + 1; KeyPart(p?.id.orEmpty(), from, n, at).also { at += n }.takeIf { p != null } }
            val part = f.pdf.firstOrNull()?.let { partOf(it.first) }; val prefix = when (part?.kind) { AiPart.Kind.Slides -> "slides"; AiPart.Kind.AiPdf -> "ai-note"; else -> null }
            if (prefix == null || parts.isEmpty()) { out += SentFile(f.name, at, null); before = null; continue }
            val old = known.firstOrNull { k -> k.parts == parts && known.count { it.key == k.key } == 1 }
            // Further parts of a file that was split: slides-1, slides-1b, slides-1c.
            val further = before === part && f.pdf.first().second > 0
            val key = old?.key ?: if (further && letter < 'z' && "$stem${letter + 1}" !in used) "$stem${letter + 1}" else { var n = 1; while (used.any { it == "$prefix-$n" || it.startsWith("$prefix-$n") && it.drop(prefix.length + 2 + n.toString().length - 1).all { c -> c.isLetter() } }) n++; "$prefix-$n" }
            used += key; letter = key.last().takeIf { it.isLetter() } ?: 'a'; stem = key.trimEnd { it.isLetter() }; before = part
            out += SentFile(f.name, at, SourceKey(key, parts))
        }
        return out
    }

    /** The questions that are there, in the same format, also those in the bin (DEL-1). Without sources, and with words instead of pictures. */
    fun existing(items: List<ItemState>): String {
        fun plain(s: String) = Pictures.replace(s) { "[picture: $it]" }
        val names = QuestionFile.TYPES.entries.associate { it.value to it.key }
        val json = buildJsonObject { put("items", buildJsonArray { for (i in items) add(buildJsonObject {
            val m = i.made!!.value; val c = m.content; put("type", names[m.type]); put("topic", m.topic); fun list(name: String, l: List<String>) { if (l.isNotEmpty()) put(name, JsonArray(l.map { JsonPrimitive(plain(it)) })) }
            if (m.type == ItemType.CARD) { put("front", plain(c.question)); put("back", plain(c.explanation)) } else { put("question", plain(c.question)); list("options", c.options); list("steps", c.steps); list("pairs", c.pairs.map { "${it.term} = ${it.meaning}" }); if (c.answer.isNotEmpty()) put("answer", plain(c.answer)) }
        }) }) }
        return PRETTY.encodeToString(JsonObject.serializer(), json)
    }
    private val PRETTY = Json { prettyPrint = true }
}
