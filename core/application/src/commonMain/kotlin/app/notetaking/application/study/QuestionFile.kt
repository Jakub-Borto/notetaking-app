package app.notetaking.application.study

import app.notetaking.domain.model.*
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

/** A question file after unpacking. Nothing in it is trusted (IMP-8). */
class QuestionZip(val json: String, /** By the name that the texts use, such as "img/graph.png". */ val pictures: Map<String, ZipPicture>)
/** [extension]: png or jpg, from its content and not from its name. Null: something else. */
class ZipPicture(val path: String, val extension: String?)

/** Implemented in `data:files`. */
interface Unpacker {
    /** Reads a zip or a single JSON file into a new, empty folder. Limits size and number of files, and ignores paths that leave the folder. */
    suspend fun open(path: String): QuestionZip
}

object NoUnpacker : Unpacker { override suspend fun open(path: String) = throw UnsupportedOperationException() }

/** One page as the file names it. [page] counts from 1. */
data class NamedSource(val key: String, val page: Int, val main: Boolean)

class ReadItem(val number: Int, val id: String, val type: Int, val topic: String, val content: ItemContent, val sources: List<NamedSource>, val onlyInNotes: Boolean, val pictures: Set<String>) { val label get() = "item $number ($id)" }

/** [problems]: when there is one, nothing is imported (IMP-4). */
class QuestionFile(val items: List<ReadItem>, val problems: List<String>) {
    companion object { const val FORMAT = 1; const val MOST_ITEMS = 1000
        val TYPES = mapOf("single" to ItemType.SINGLE, "multiple" to ItemType.MULTIPLE, "order" to ItemType.ORDER, "match" to ItemType.MATCH, "typed" to ItemType.TYPED, "open" to ItemType.OPEN, "card" to ItemType.CARD) }
}

/** Reads `questions.json` and finds everything that is wrong with it, not only the first problem. */
object QuestionReader {
    private class Wrong(val why: String) : Exception()

    fun read(zip: QuestionZip): QuestionFile {
        val problems = ArrayList<String>()
        val root = try { Json.parseToJsonElement(zip.json.removePrefix("\uFEFF")) } catch (e: SerializationException) { return QuestionFile(emptyList(), listOf("questions.json is not valid JSON: ${e.message.orEmpty().lineSequence().first().take(200)}")) }
        val top = root as? JsonObject ?: return QuestionFile(emptyList(), listOf("questions.json must start with {"))
        val format = (top["format"] as? JsonPrimitive)?.intOrNull
        if (format != QuestionFile.FORMAT) problems += if (top["format"] == null) "\"format\" is missing" else "\"format\" is ${top["format"]}, but must be ${QuestionFile.FORMAT}"
        val list = top["items"] as? JsonArray ?: return QuestionFile(emptyList(), problems + "\"items\" is missing")
        if (list.isEmpty()) problems += "\"items\" is empty"
        if (list.size > QuestionFile.MOST_ITEMS) return QuestionFile(emptyList(), problems + "there are ${list.size} items, but at most ${QuestionFile.MOST_ITEMS} are possible")
        val used = HashSet<String>(); val items = ArrayList<ReadItem>()
        list.forEachIndexed { i, e ->
            val o = e as? JsonObject; val id = (o?.get("id") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty(); val name = "item ${i + 1}" + if (id.isEmpty()) "" else " ($id)"
            fun wrong(why: String) { problems += "$name: $why" }
            if (o == null) return@forEachIndexed wrong("it is not an object")
            if (id.isEmpty()) wrong("\"id\" is missing") else if (!used.add(id)) wrong("the ID is used twice")
            val before = problems.size; val item = Item(o, i + 1, id, zip.pictures, ::wrong).read()
            if (item != null && problems.size == before) items += item
        }
        return QuestionFile(items, problems)
    }

    private class Item(val o: JsonObject, val number: Int, val id: String, val there: Map<String, ZipPicture>, val wrong: (String) -> Unit) {
        val pictures = LinkedHashSet<String>()

        /** Runs [read] and notes its problem, so that the next field is looked at too. */
        private fun <T> field(other: T, read: () -> T): T = try { read() } catch (e: Wrong) { wrong(e.why); other }
        private fun string(e: JsonElement?, name: String): String = (e as? JsonPrimitive)?.takeIf { it.isString }?.content?.replace("\r\n", "\n") ?: throw Wrong(if (e == null || e is JsonNull) "\"$name\" is missing" else "\"$name\" is not a text")
        private fun text(name: String, mayBeEmpty: Boolean = false) = field("") { if (mayBeEmpty && o[name] == null) return@field ""; string(o[name], name).also { if (it.isBlank() && !mayBeEmpty) throw Wrong("\"$name\" is empty") } }.let(::shown)
        private fun array(name: String): JsonArray = o[name].let { it as? JsonArray ?: throw Wrong(if (it == null || it is JsonNull) "\"$name\" is missing" else "\"$name\" is not a list") }
        private fun count(name: String, n: Int, range: IntRange) { if (n !in range) throw Wrong("\"$name\" has $n, but must have ${range.first} to ${range.last}") }
        private fun different(name: String, l: List<String>) { val twice = l.groupBy { it.trim() }.values.firstOrNull { it.size > 1 }; if (twice != null) throw Wrong("\"$name\" has the same text twice: ${twice[0].trim().take(60)}") }
        private fun texts(name: String, range: IntRange) = field(emptyList()) { array(name).map { e -> string(e, name).also { if (it.isBlank()) throw Wrong("\"$name\" has an empty text") } }.also { count(name, it.size, range); different(name, it) } }.map(::shown)
        private fun yes(name: String) = field(false) { when (val e = o[name]) { null, is JsonNull -> false; else -> (e as? JsonPrimitive)?.booleanOrNull ?: throw Wrong("\"$name\" must be true or false") } }
        private fun number(e: JsonElement?, name: String) = (e as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() } ?: throw Wrong(if (e == null || e is JsonNull) "\"$name\" is missing" else "\"$name\" is not a number")

        /** A text that the user reads: its pictures must be there (PIC-6). They get the name that the zip has for them. */
        private fun shown(t: String): String = Pictures.rename(t) { raw ->
            val name = Pictures.plain(raw); val p = there[name]
            if (pictures.add(name)) { if (p == null) wrong("picture \"$name\" is not in the zip") else if (p.extension == null) wrong("picture \"$name\" is not a PNG or JPG") }
            name
        }

        fun read(): ReadItem? {
            val name = field("") { string(o["type"], "type") }; if (name.isEmpty()) return null
            val type = QuestionFile.TYPES[name] ?: return null.also { wrong("the type \"$name\" does not exist") }
            val topic = field("") { string(o["topic"], "topic") }.trim()
            val content = if (type == ItemType.CARD) ItemContent(text("front"), text("back")) else { val q = text("question"); val c = ItemContent(q, text("explanation", mayBeEmpty = type == ItemType.OPEN)); when (type) {
                ItemType.SINGLE, ItemType.MULTIPLE -> { val options = texts("options", if (type == ItemType.SINGLE) 2..5 else 3..6); c.copy(options = options, correct = correct(type == ItemType.SINGLE), fixedOrder = yes("fixedOrder")) }
                ItemType.ORDER -> c.copy(steps = texts("steps", 3..8))
                ItemType.MATCH -> c.copy(pairs = field(emptyList()) { array("pairs").map { p -> val l = p as? JsonArray; if (l == null || l.size != 2) throw Wrong("\"pairs\" must be a list of [term, meaning]"); Pairing(string(l[0], "pairs"), string(l[1], "pairs")) }.also { count("pairs", it.size, 3..6); different("pairs", it.map { p -> p.term }); different("pairs", it.map { p -> p.meaning }) } }.map { Pairing(shown(it.term), shown(it.meaning)) })
                ItemType.TYPED -> typed(c)
                else -> c.copy(answer = text("answer"), context = text("context", mayBeEmpty = true), points = field(emptyList()) { array("points").map { p -> val x = p as? JsonObject ?: throw Wrong("\"points\" must be a list of {text, score}"); ScoredPoint(string(x["text"], "text"), number(x["score"], "score").also { if (it <= 0) throw Wrong("\"score\" must be more than 0") }) }.also { if (it.isEmpty()) throw Wrong("\"points\" is empty") } })
            } }
            return ReadItem(number, id, type, topic, content, sources(), yes("onlyInNotes"), pictures)
        }

        private fun correct(one: Boolean): List<Int> = field(emptyList()) {
            // Also a number alone, because the meaning is clear.
            val e = o["correct"]; val l = (if (e is JsonPrimitive && e.intOrNull != null) listOf(e) else array("correct")).map { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull ?: throw Wrong("\"correct\" must have the numbers of options") }
            val n = (o["options"] as? JsonArray)?.size
            if (n != null) l.firstOrNull { it !in 0 until n }?.let { throw Wrong("\"correct\" points to option $it, but there are only $n") }
            if (l.isEmpty()) throw Wrong("\"correct\" is empty"); if (one && l.size != 1) throw Wrong("\"correct\" has ${l.size} options, but \"single\" needs exactly one")
            l.distinct().sorted()
        }

        private fun typed(c: ItemContent): ItemContent = field(c) {
            val n = o["number"]?.takeIf { it !is JsonNull }; val a = o["accept"]?.takeIf { it !is JsonNull }
            if (n == null && a == null) throw Wrong("\"number\" or \"accept\" is missing"); if (n != null && a != null) throw Wrong("\"number\" and \"accept\" cannot both be there")
            if (n != null) { val x = n as? JsonObject ?: throw Wrong("\"number\" must have \"value\" and \"tolerance\""); c.copy(number = NumberAnswer(number(x["value"], "value"), if (x["tolerance"] == null) 0.0 else number(x["tolerance"], "tolerance").also { if (it < 0) throw Wrong("\"tolerance\" is less than 0") })) }
            else c.copy(accept = array("accept").map { string(it, "accept").trim() }.filter { it.isNotEmpty() }.distinct().also { if (it.isEmpty()) throw Wrong("\"accept\" is empty") })
        }

        private fun sources(): List<NamedSource> = field(emptyList()) {
            val l = array("sources").map { s -> val x = s as? JsonObject ?: throw Wrong("\"sources\" must be a list of {file, page}"); val page = number(x["page"], "page"); if (page < 1 || page != page.toInt().toDouble()) throw Wrong("\"page\" must be a whole number from 1"); NamedSource(string(x["file"], "file").trim(), page.toInt(), (x["main"] as? JsonPrimitive)?.booleanOrNull == true) }.distinctBy { it.key to it.page }
            // Exactly one page is the main one, and it comes first (SRC-2).
            val main = l.firstOrNull { it.main } ?: l.firstOrNull(); if (main == null) l else listOf(main.copy(main = true)) + (l - main).map { it.copy(main = false) }
        }
    }
}

/** Pictures in a text, written as in Markdown: ![what it shows](img/name.png) */
object Pictures {
    private val PICTURE = Regex("!\\[((?:[^\\[\\]]|\\[[^\\[\\]]*])*)]\\(\\s*<?([^()<>\"]+?)>?(?:\\s+\"[^\"]*\")?\\s*\\)")
    private val CODE = Regex("(`+)[\\s\\S]*?\\1")
    /** Code that shows how a picture is written is not one. */
    fun rename(text: String, name: (String) -> String): String { val code = CODE.findAll(text).map { it.range }.toList(); return PICTURE.replace(text) { m -> if (code.any { m.range.first in it }) m.value else "![${m.groupValues[1]}](${name(m.groupValues[2]).let { if (' ' in it) "<$it>" else it }})" } }
    /** Only the words that describe a picture. */
    fun replace(text: String, words: (String) -> String): String = PICTURE.replace(text) { words(it.groupValues[1]) }
    fun plain(name: String) = name.replace('\\', '/').removePrefix("./").replace("%20", " ")
}

/** What a page in the file means in this lecture (FILE-6). */
class SourceMap(private val keys: Set<SourceKey>, private val slides: List<NodeState>, private val aiNotes: List<NodeState>, /** What the user said about keys that are not clear. */ private val chosen: Map<String, Id> = emptyMap()) {
    private fun isAi(key: String) = key.lowercase().startsWith("ai")
    private val all = (slides + aiNotes).associateBy { it.id }
    private fun parts(key: String) = keys.filter { it.key == key }.map { it.parts }.distinct()
    /** The only PDF of its kind, for a file that came without a known key. */
    private fun only(key: String) = (if (isAi(key)) aiNotes else slides).singleOrNull()

    /** The user has to say which PDF is meant: the key is unknown and there are several, or both devices gave it to different ones. */
    fun isUnclear(key: String) = key !in chosen && candidates(key).isNotEmpty() && parts(key).size != 1 && only(key).let { it == null || parts(key).size > 1 }
    fun candidates(key: String) = if (isAi(key)) aiNotes else slides

    sealed interface Found { class Page(val file: Id, val page: Int) : Found; class Missing(val why: String) : Found; data object Unclear : Found; /** The lecture has no such PDF, or the user said that it is none of them. */ data object Nowhere : Found }

    fun find(s: NamedSource): Found {
        val known = if (s.key in chosen) null else parts(s.key).singleOrNull()
        if (known != null) {
            val p = known.firstOrNull { s.page - 1 in it.at until it.at + it.pages }
            return if (p != null) Found.Page(p.file, p.from + s.page - 1 - p.at) else Found.Missing("\"${s.key}\" has only ${known.maxOf { it.at + it.pages }} pages, not ${s.page}")
        }
        if (chosen[s.key] == NONE || s.key !in chosen && candidates(s.key).isEmpty()) return Found.Nowhere
        val file = chosen[s.key]?.let(all::get) ?: if (isUnclear(s.key)) return Found.Unclear else only(s.key) ?: return Found.Nowhere
        val pages = file.file?.pages ?: 0
        return if (pages in 1 until s.page) Found.Missing("\"${s.key}\" has only $pages pages, not ${s.page}") else Found.Page(file.id, s.page - 1)
    }
    companion object { /** Said by the user: none of the PDFs. */ const val NONE = "" }
}
