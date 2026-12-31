package app.notetaking.application.study

import app.notetaking.domain.model.*
import app.notetaking.domain.study.Outcome
import kotlinx.serialization.json.*

/** Questions and answers for "Export everything" (DATA-7). */
object StudyExport {
    /** A question file as it could be imported again. [pictures]: what each name in it stands for. */
    class Questions(val json: String, val pictures: Map<String, FileRef>)

    /** [files]: the PDFs that sources can mean, with their names. */
    fun questions(lecture: String, items: List<ItemState>, files: Map<Id, Pair<String, Boolean>>): Questions {
        val pictures = LinkedHashMap<String, FileRef>(); val keys = LinkedHashMap<Id, String>(); val types = QuestionFile.TYPES.entries.associate { it.value to it.key }
        fun key(id: Id) = keys.getOrPut(id) { val ai = files[id]?.second == true; val start = if (ai) "ai-note-" else "slides-"; start + (keys.values.count { it.startsWith(start) } + 1) }
        /** Two imports can have different pictures with the same name. */
        fun named(name: String, f: FileRef): String { var n = name; var i = 2; while (pictures[n].let { it != null && it.hash != f.hash }) n = name.substringBeforeLast('.') + "-${i++}." + name.substringAfterLast('.', "png"); pictures[n] = f; return n }
        val list = items.map { i -> val m = i.made!!.value; val c = m.content; val names = HashMap<String, String>(); fun t(s: String) = JsonPrimitive(Pictures.rename(s) { n -> m.pictures[n]?.let { f -> names.getOrPut(n) { named(n, f) } } ?: n })
            fun texts(l: List<String>) = JsonArray(l.map(::t))
            buildJsonObject {
                put("id", i.id); put("type", types.getValue(m.type)); put("topic", m.topic)
                if (m.type == ItemType.CARD) { put("front", t(c.question)); put("back", t(c.explanation)) } else { put("question", t(c.question)); put("explanation", t(c.explanation)) }
                when (m.type) {
                    ItemType.SINGLE, ItemType.MULTIPLE -> { put("options", texts(c.options)); put("correct", JsonArray(c.correct.map { JsonPrimitive(it) })); if (c.fixedOrder) put("fixedOrder", true) }
                    ItemType.ORDER -> put("steps", texts(c.steps)); ItemType.MATCH -> put("pairs", JsonArray(c.pairs.map { texts(listOf(it.term, it.meaning)) }))
                    ItemType.TYPED -> { val n = c.number; if (n != null) putJsonObject("number") { put("value", n.value); put("tolerance", n.tolerance) } else put("accept", JsonArray(c.accept.map { JsonPrimitive(it) })) }
                    ItemType.OPEN -> { put("answer", t(c.answer)); putJsonArray("points") { for (p in c.points) addJsonObject { put("text", t(p.text)); put("score", p.score) } }; if (c.context.isNotEmpty()) put("context", t(c.context)) }
                }
                putJsonArray("sources") { for (s in m.sources) addJsonObject { put("file", key(s.file)); put("page", s.page + 1); if (s.main) put("main", true) } }; if (m.onlyInNotes) put("onlyInNotes", true)
            }
        }
        val json = buildJsonObject { put("format", QuestionFile.FORMAT); put("lecture", lecture); putJsonObject("files") { for ((id, k) in keys) put(k, files[id]?.first ?: "deleted") }; put("items", JsonArray(list)) }
        return Questions(PRETTY.encodeToString(JsonObject.serializer(), json), pictures)
    }

    class Answered(val lecture: String, val item: ItemState, val answer: AnswerState)

    /** One page that every browser can open, the newest answer first. [time]: date and clock for people. */
    fun answers(all: List<Answered>, time: (ms: Long, zone: Int) -> String): String = buildString {
        fun cell(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
        append("<!doctype html>\n<html lang=\"en\"><head><meta charset=\"utf-8\"><title>Study answers</title><style>body{font-family:sans-serif;margin:24px}table{border-collapse:collapse}td,th{border:1px solid #bbb;padding:6px 10px;text-align:left;vertical-align:top}</style></head><body>\n<h1>Study answers</h1>\n<table>\n<tr><th>Time</th><th>Lecture</th><th>Topic</th><th>Question</th><th>Your answer</th><th>Result</th><th>Points</th><th>Seconds</th><th>What was said about it</th></tr>\n")
        for (x in all.sortedByDescending { it.answer.made!!.value.atMs }) { val a = x.answer.made!!.value; val m = x.item.made!!.value; val g = x.answer.grade?.value
            val result = when (x.answer.outcome) { Outcome.Open -> "No points yet"; Outcome.Wrong -> if (m.type == ItemType.CARD) "Didn’t know it" else "Wrong"; Outcome.Right -> if (m.type == ItemType.CARD) "Knew it" else "Right"; Outcome.Hard -> "Hard"; Outcome.Easy -> "Easy" }
            val said = g?.let { listOf("Correct" to it.correct, "Could say more" to it.more, "Missed" to it.missed, "Wrong" to it.wrong) }.orEmpty().filter { it.second.isNotBlank() }.joinToString("\n") { "${it.first}: ${it.second}" }
            append("<tr>"); for (c in listOf(time(a.atMs, a.zone), x.lecture, m.topic, m.content.question, a.given, result, if (x.answer.score >= 0) "${x.answer.score} of 10" else "", if (a.tookMs > 0) "${a.tookMs / 1000}" else "", said)) append("<td>").append(cell(c)).append("</td>"); append("</tr>\n") }
        append("</table>\n</body></html>\n")
    }
    private val PRETTY = Json { prettyPrint = true }
}
