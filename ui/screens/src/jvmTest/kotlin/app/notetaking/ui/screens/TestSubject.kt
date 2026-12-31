package app.notetaking.ui.screens

import app.notetaking.application.study.*
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Checking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.*
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.apache.pdfbox.text.PDFTextStripper
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.*

/**
 * A subject that is so easy that Study can be tried without thinking (TEST-1). Its files are in testdata/study/test-subject.
 * The test checks every result and every page. To write the files again: WRITE_SUBJECT=1.
 */
class TestSubject {
    private val home = File(System.getProperty("repo.root"), "testdata/study/test-subject")

    /** "3 + 4" or "9 - 2 - 3", from left to right. */
    private fun value(s: String): Int { val t = s.trim().split(' '); var r = t[0].toInt(); for (i in 1 until t.size step 2) { val n = t[i + 1].toInt(); r = when (t[i]) { "+" -> r + n; "-" -> r - n; "x" -> r * n; else -> error(s) } }; return r }
    private fun fact(s: String) = "$s = ${value(s)}"

    /** [facts]: they are on the slides, and every question is made from them. */
    private inner class Lecture(val nr: Int, val name: String, val facts: List<String>, val same: List<String>, val result: String, val sign: String, val rule: String, val why: String, val answer: String, val points: List<String>, val latex: String, val latexFact: String, val zero: String, val steps: List<String>) { val file = "Lecture $nr $name" }

    private val lectures = listOf(
        Lecture(1, "Addition", listOf("3 + 4", "1 + 2", "5 + 3", "2 + 2", "6 + 3", "1 + 4"), listOf("3 + 4", "2 + 5", "1 + 6"), "sum", "plus", "The order does not matter: 3 + 4 = 7 and 4 + 3 = 7", "Why is 3 + 4 the same as 4 + 3?",
            "Both count the same dots, only in another order. The total stays 7.", listOf("The same things are counted", "The order does not change the total"), "\\sum_{i=1}^{3} i = 1 + 2 + 3", "1 + 2 + 3", "6 + 0", listOf("Count the first group", "Count the second group", "Count everything together")),
        Lecture(2, "Subtraction", listOf("9 - 5", "8 - 7", "7 - 5", "8 - 3", "6 - 3", "9 - 3"), listOf("9 - 5", "6 - 2", "5 - 1"), "difference", "minus", "The order matters: 9 - 5 = 4, but 5 - 9 is below zero", "Why is 9 - 5 not the same as 5 - 9?",
            "It says how many are left when some are taken away. From 9 you can take 5, but from 5 you cannot take 9.", listOf("Something is taken away", "The order changes what is left"), "\\begin{aligned} 9 - 2 - 3 &= 7 - 3 \\end{aligned}", "9 - 2 - 3", "6 - 0", listOf("Count all things", "Take some away", "Count what is left")),
        Lecture(3, "Multiplication", listOf("2 x 3", "1 x 4", "3 x 3", "2 x 4", "1 x 5", "1 x 2"), listOf("2 x 4", "4 x 2", "1 x 8"), "product", "times", "The order does not matter: 2 x 3 = 6 and 3 x 2 = 6", "Why is 2 x 3 the same as 3 x 2?",
            "Two rows of three dots are three columns of two dots. It is the same picture, only turned.", listOf("Rows and columns can be swapped", "The number of dots stays the same"), "2^3 = 2 \\cdot 2 \\cdot 2", "2 x 2 x 2", "6 x 1", listOf("Draw one row", "Repeat it for every row", "Count all dots")),
    )

    // ---- the PDFs

    private fun slides(l: Lecture) = listOf(
        listOf("Lecture ${l.nr}: ${l.name}", "Only numbers from 0 to 9"),
        listOf("What it means", fact(l.facts[0]), "The sign is called ${l.sign}.", "The result is called the ${l.result}."),
        listOf("Results") + l.facts.map(::fact),
        listOf("Rules", l.rule, fact(l.zero), fact(l.latexFact), "All give ${value(l.same[0])}:") + l.same.map(::fact),
        listOf("How to do it") + l.steps.mapIndexed { i, s -> "${i + 1}. $s" } + l.answer.split(". ").map { it.trimEnd('.') + "." },
    )
    private fun aiNote(l: Lecture) = listOf(
        listOf("Summary: ${l.name}", "The sign is called ${l.sign}, and the result is called the ${l.result}.", l.rule) + l.answer.split(". ").map { it.trimEnd('.') + "." } + l.steps.mapIndexed { i, s -> "${i + 1}. $s" },
        listOf("Exercises with solutions") + (l.facts + l.same + l.zero + l.latexFact).distinct().map(::fact),
    )

    private fun pdf(pages: List<List<String>>, wide: Boolean, picture: BufferedImage?): ByteArray = PDDocument().use { d ->
        val font = PDType0Font.load(d, File(System.getProperty("repo.root"), "ui/design/src/commonMain/composeResources/font/figtree_medium.ttf"))
        val size = if (wide) PDRectangle(720f, 405f) else PDRectangle.A4
        for ((n, lines) in pages.withIndex()) { val p = PDPage(size); d.addPage(p); PDPageContentStream(d, p).use { c ->
            var y = size.height - 60; for ((i, t) in lines.withIndex()) { c.beginText(); c.setFont(font, if (i == 0) 30f else if (wide) 21f else 15f); c.newLineAtOffset(50f, y); c.showText(t); c.endText(); y -= if (i == 0) 48f else if (wide) 34f else 26f }
            if (n == 1 && picture != null) c.drawImage(LosslessFactory.createFromImage(d, picture), 420f, 90f, 240f, 240f * picture.height / picture.width)
            c.beginText(); c.setFont(font, 11f); c.newLineAtOffset(size.width - 40, 18f); c.showText("${n + 1}"); c.endText()
        } }
        ByteArrayOutputStream().also { d.save(it) }.toByteArray()
    }

    // ---- the pictures

    private fun draw(w: Int, h: Int, paint: java.awt.Graphics2D.() -> Unit) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { i -> i.createGraphics().run { color = Color.WHITE; fillRect(0, 0, w, h); setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); stroke = BasicStroke(3f); paint(); dispose() } }
    private val blue = Color(0x24, 0x56, 0xD6); private val red = Color(0xD0, 0x34, 0x2C); private val ink = Color(0x1B, 0x22, 0x33)

    /** Two groups, some that are crossed out, or rows. */
    private fun dots(s: String): BufferedImage {
        val (a, op, b) = s.split(' ').let { Triple(it[0].toInt(), it[1], it[2].toInt()) }
        return if (op == "x") draw(60 + b * 60, 60 + a * 60) { color = blue; for (r in 0 until a) for (c in 0 until b) fillOval(40 + c * 60, 40 + r * 60, 40, 40) }
        else if (op == "+") draw(110 + (a + b) * 50, 120) { color = blue; repeat(a) { fillOval(20 + it * 50, 40, 40, 40) }; color = red; repeat(b) { fillOval(80 + (a + it) * 50, 40, 40, 40) } }
        else draw(40 + a * 50, 120) { repeat(a) { color = blue; fillOval(20 + it * 50, 40, 40, 40); if (it >= a - b) { color = red; drawLine(16 + it * 50, 36, 64 + it * 50, 84) } } }
    }
    private fun table(facts: List<String>, hidden: Int?) = draw(420, 40 + facts.size * 46) { font = Font("SansSerif", Font.PLAIN, 26); facts.forEachIndexed { i, f -> color = ink; drawRect(20, 20 + i * 46, 240, 46); drawRect(260, 20 + i * 46, 140, 46); drawString(f, 40, 52 + i * 46); if (i == hidden) color = red; drawString(if (i == hidden) "?" else "${value(f)}", 320, 52 + i * 46) } }
    private fun png(i: BufferedImage) = ByteArrayOutputStream().also { ImageIO.write(i, "png", it) }.toByteArray()

    // ---- the questions

    /** Every text in [facts] must be on a page. The first page that has them all is the source. */
    private fun sources(l: Lecture, vararg facts: String) = buildJsonArray { for ((key, pages) in listOf("slides-1" to slides(l), "ai-note-1" to aiNote(l))) {
        val at = pages.indexOfFirst { p -> facts.all { f -> p.any { f in it } } }; check(at >= 0) { "${facts.toList()} is on no page of $key" }; add(buildJsonObject { put("file", key); put("page", at + 1); if (key == "slides-1") put("main", true) })
    } }
    private fun item(id: String, type: String, topic: String, sources: JsonArray, more: JsonObjectBuilder.() -> Unit) = buildJsonObject { put("id", id); put("type", type); put("topic", topic); more(); put("sources", sources) }
    private fun JsonObjectBuilder.list(name: String, l: List<String>) = put(name, JsonArray(l.map { JsonPrimitive(it) }))
    private fun JsonObjectBuilder.right(vararg n: Int) = put("correct", JsonArray(n.map { JsonPrimitive(it) }))
    /** The right number and three others, always in the order of size. */
    private fun options(right: Int): Pair<List<String>, Int> { val l = ((right - 2)..(right + 3)).filter { it in 0..9 && it != right }.take(3).plus(right).sorted(); return l.map { "$it" } to l.indexOf(right) }

    private fun questions(l: Lecture): Pair<List<JsonObject>, Map<String, BufferedImage>> {
        val f = l.facts; val (o1, r1) = options(value(f[0])); val (o2, r2) = options(value(f[3])); val wrong = "${f[4]} = ${value(f[4]) - 1}"; val gives = value(l.same[0]); val not = f.filter { value(it) != gives }.take(1)
        val chosen = listOf(l.same[0], not[0], l.same[1], l.same[2]); val sorted = f.distinctBy(::value).sortedBy(::value).take(4); val pairs = f.distinctBy(::value).take(4); val table = f.take(4)
        val items = listOf(
            item("q1", "single", "Results", sources(l, fact(f[0]))) { put("question", "What is **${f[0]}**?"); list("options", o1); right(r1); put("explanation", "${fact(f[0])}.") },
            item("q2", "single", "Results", sources(l, fact(f[4]))) { put("question", wrong); list("options", listOf("True", "False")); right(1); put("fixedOrder", true); put("explanation", "${fact(f[4])}, not ${value(f[4]) - 1}.") },
            item("q3", "multiple", "Same result", sources(l, *l.same.map(::fact).toTypedArray())) { put("question", "Which of these give **$gives**?"); list("options", chosen); right(0, 2, 3); put("explanation", (chosen.map { "- ${fact(it)}" }).joinToString("\n")) },
            item("q4", "order", "Results", sources(l, *sorted.map(::fact).toTypedArray())) { put("question", "Put these in order. The smallest result comes first."); list("steps", sorted); put("explanation", sorted.joinToString(", ") { fact(it) } + ".") },
            item("q5", "match", "Results", sources(l, *pairs.map(::fact).toTypedArray())) { put("question", "Match each calculation with its result."); put("pairs", JsonArray(pairs.map { p -> JsonArray(listOf(JsonPrimitive(p), JsonPrimitive("${value(p)}"))) })); put("explanation", pairs.joinToString(", ") { fact(it) } + ".") },
            item("q6", "typed", "Formulas", sources(l, fact(l.latexFact))) { put("question", "What is the result?\n\n\$\$${l.latex}\$\$"); put("number", buildJsonObject { put("value", value(l.latexFact)); put("tolerance", 0) }); put("explanation", "${fact(l.latexFact)}.") },
            item("q7", "typed", "Words", sources(l, "called the ${l.result}")) { put("question", "What is the result of ${if (l.nr == 1) "an addition" else "a ${l.name.lowercase()}"} called?"); list("accept", listOf(l.result, "the ${l.result}")); put("explanation", "The result is called the **${l.result}**.") },
            item("q8", "open", "Rules", sources(l, l.answer.split(". ")[0])) { put("question", l.why); put("answer", l.answer); put("points", JsonArray(l.points.map { p -> buildJsonObject { put("text", p); put("score", 2) } })); put("context", l.rule); put("explanation", "") },
            item("q9", "single", "Pictures", sources(l, fact(f[0]))) { put("question", "Which calculation does the picture show?\n\n![${words(f[0])}](img/dots.png)"); list("options", listOf(f[0], f[2], f[4])); right(0); put("explanation", "The picture shows ${f[0]}.") },
            item("q10", "single", "Pictures", sources(l, fact(f[3]))) { put("question", "Which number is missing?\n\n![A table with four calculations. The result of ${f[3]} is missing](img/table.png)"); list("options", o2); right(r2); put("explanation", "${fact(f[3])}. Here is the whole table:\n\n![The same table with all results](img/table-full.png)") },
            item("q11", "single", "Pictures", sources(l, fact(l.same[1]))) { put("question", "Which picture shows ${l.same[1]}?"); list("options", listOf("![${words(f[0])}](img/dots.png)", "![${words(l.same[1])}](img/dots-2.png)")); right(1); put("explanation", "The other picture shows ${f[0]}.") },
            card(l, "c1", f[1]), card(l, "c2", f[2]), card(l, "c3", l.zero),
            item("c4", "card", "Words", sources(l, "The sign is called ${l.sign}")) { put("front", "What is the sign of ${if (l.nr == 1) "an addition" else "a ${l.name.lowercase()}"} called?"); put("back", "**${l.sign}**") },
            item("c5", "card", "How to do it", buildJsonArray { }) { put("front", "What was the trick with the fingers?"); put("back", "Use one finger for every dot."); put("onlyInNotes", true) },
        )
        return items to mapOf("dots" to dots(f[0]), "dots-2" to dots(l.same[1]), "table" to table(table, 3), "table-full" to table(table, null))
    }
    private fun card(l: Lecture, id: String, s: String) = item(id, "card", "Results", sources(l, fact(s))) { put("front", s); put("back", "**${value(s)}**") }
    private fun words(s: String) = s.split(' ').let { (a, op, b) -> when (op) { "+" -> "$a blue dots and $b red dots"; "-" -> "$a dots, $b of them are crossed out"; else -> "$a rows with $b dots each" } }

    /** For "More questions" (TEST-4). */
    private fun more(l: Lecture): Pair<List<JsonObject>, Map<String, BufferedImage>> = listOf(
        item("q1", "single", "Results", sources(l, fact("6 + 3"))) { val (o, r) = options(9); put("question", "What is **6 + 3**?"); list("options", o); right(r); put("explanation", "${fact("6 + 3")}.") },
        item("q2", "typed", "Results", sources(l, fact("1 + 6"))) { put("question", "How many dots are there?\n\n![${words("1 + 6")}](img/dots.png)"); put("number", buildJsonObject { put("value", 7) }); put("explanation", "${fact("1 + 6")}.") },
        item("q3", "single", "Rules", sources(l, "The order does not matter")) { put("question", "3 + 4 and 4 + 3 have the same result."); list("options", listOf("True", "False")); right(0); put("fixedOrder", true); put("explanation", "The order does not matter.") },
        card(l, "c1", "2 + 2"), card(l, "c2", "1 + 4"),
    ) to mapOf("dots" to dots("1 + 6"))

    private fun zip(to: File, l: Lecture, q: Pair<List<JsonObject>, Map<String, BufferedImage>>) = ZipOutputStream(to.outputStream()).use { z ->
        fun put(n: String, b: ByteArray) { z.putNextEntry(ZipEntry(n).apply { time = 1_798_700_000_000 }); z.write(b); z.closeEntry() }
        put("questions.json", Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), buildJsonObject { put("format", 1); put("lecture", "Lecture ${l.nr}: ${l.name}"); put("items", JsonArray(q.first)) }).encodeToByteArray())
        for ((n, i) in q.second) put("img/$n.png", png(i))
    }

    /** One file for each box, with its own pictures only (IMP-1). */
    private fun both(l: Lecture, quiz: String, cards: String, q: Pair<List<JsonObject>, Map<String, BufferedImage>>) { val (c, o) = q.first.partition { it["type"] == JsonPrimitive("card") }
        for ((name, items) in listOf(quiz to o, cards to c)) zip(File(home, "${l.file} - $name.zip"), l, items to q.second.filterKeys { "(img/$it.png)" in items.toString() }) }

    private fun write() { home.mkdirs(); for (l in lectures) {
        File(home, "${l.file} - Slides.pdf").writeBytes(pdf(slides(l), true, dots(l.facts[0]))); File(home, "${l.file} - AI note.pdf").writeBytes(pdf(aiNote(l), false, null)); both(l, "Quiz", "Flashcards", questions(l))
        if (l.nr == 1) both(l, "More quiz", "More flashcards", more(l))
    } }

    // ---- the check, only from what is in the files

    private val CALC = Regex("\\d( [+\\-x] \\d)+"); private val EQUATION = Regex("(\\d(?: [+\\-x] \\d)+) = (\\d+)")
    private fun calc(s: String) = CALC.find(s)?.value

    @Test fun `TEST-1 TEST-2 TEST-3 TEST-4 every answer of the test subject is right and on the page that is linked`() {
        if (System.getenv("WRITE_SUBJECT") != null) write()
        val tmp = java.nio.file.Files.createTempDirectory("subject").toFile(); val zips = home.listFiles()!!.filter { it.name.endsWith(".zip") }.sorted(); assertEquals(8, zips.size)
        try { for (z in zips) {
            val stem = z.name.substringBefore(" - "); val f = runBlocking { QuestionReader.read(app.notetaking.data.files.ZipReader(tmp, Dispatchers.IO).open(z.path)) }; assertEquals(emptyList(), f.problems, z.name)
            val pages = mapOf("slides-1" to "$stem - Slides.pdf", "ai-note-1" to "$stem - AI note.pdf").mapValues { (_, n) -> Loader.loadPDF(File(home, n)).use { d -> (1..d.numberOfPages).map { p -> PDFTextStripper().apply { startPage = p; endPage = p }.getText(d).replace(Regex("\\s+"), " ") } } }; assertEquals(5, pages.getValue("slides-1").size); assertEquals(2, pages.getValue("ai-note-1").size)
            for (p in pages.values.flatten()) for (m in EQUATION.findAll(p)) assertEquals(value(m.groupValues[1]), m.groupValues[2].toInt(), "${z.name}: ${m.value}")
            val cards = "lashcards" in z.name; assertTrue(f.items.isNotEmpty() && f.items.all { (it.type == ItemType.CARD) == cards }, z.name)
            if ("More" !in z.name && cards) assertEquals(5, f.items.size) else if ("More" !in z.name) { assertEquals((1..6).toSet(), f.items.map { it.type }.toSet(), "Every type"); assertTrue(f.items.any { i -> i.content.options.any { "![" in it } } && f.items.any { "![" in it.content.explanation } && f.items.any { "$$" in it.content.question }) }
            for (i in f.items) {
                val c = i.content; val at = "${z.name}, ${i.label}"; val asked = calc(c.question)
                /** What must be on the linked pages, so that "Show slide" helps. */
                val needed: List<String> = when (i.type) {
                    ItemType.SINGLE -> { val right = c.options[c.correct.single()]; when {
                        c.fixedOrder && asked != null && "=" in c.question -> { val m = EQUATION.find(c.question)!!; assertEquals(if (value(m.groupValues[1]) == m.groupValues[2].toInt()) "True" else "False", right, at); listOf(fact(m.groupValues[1])) }
                        c.fixedOrder -> { val (a, b) = CALC.findAll(c.question).map { value(it.value) }.toList(); assertEquals(if (a == b) "True" else "False", right, at); listOf("The order does not matter") }
                        "Which picture" in c.question -> { assertTrue(words(asked!!) in right, at); assertEquals(1, c.options.count { words(asked) in it }, at); listOf(fact(asked)) }
                        "Which calculation" in c.question -> { assertTrue(words(right) in c.question, at); assertEquals(1, c.options.count { words(it) in c.question }, at); listOf(fact(right)) }
                        else -> { assertEquals("${value(asked!!)}", right, at); assertEquals(c.options.size, c.options.toSet().size); listOf(fact(asked)) }
                    } }
                    ItemType.MULTIPLE -> { val n = Regex("\\*\\*(\\d)\\*\\*").find(c.question)!!.groupValues[1].toInt(); assertEquals(c.options.indices.filter { value(c.options[it]) == n }, c.correct, at); c.correct.map { fact(c.options[it]) } }
                    ItemType.ORDER -> { val v = c.steps.map(::value); assertEquals(v.sorted().distinct(), v, at); c.steps.map(::fact) }
                    ItemType.MATCH -> { for (p in c.pairs) assertEquals("${value(p.term)}", p.meaning, at); c.pairs.map { fact(it.term) } }
                    ItemType.TYPED -> if (c.number != null) { val e = EQUATION.find(c.explanation)!!; assertTrue(Checking.number(e.groupValues[2], c.number!!), at); assertEquals(value(e.groupValues[1]), c.number!!.value.toInt(), at); if ("$$" in c.question) assertNull(Formulas.problem(Markdown.formulas(c.question).single()), at) else assertTrue(words(e.groupValues[1]) in c.question, at); listOf(e.value) } else { assertTrue(Checking.text(c.accept[0].uppercase(), c.accept)); listOf("called the ${c.accept[0]}") }
                    ItemType.OPEN -> { assertEquals(4.0, c.points.sumOf { it.score }); listOf(c.answer.substringBefore(". ")) }
                    else -> if (i.onlyInNotes) emptyList() else if (calc(c.question) != null) { assertEquals("**${value(c.question)}**", c.explanation, at); listOf(fact(c.question)) } else listOf("The sign is called ${c.explanation.trim('*')}")
                }
                for (s in i.sources) for (t in needed) assertTrue(t in pages.getValue(s.key)[s.page - 1], "$at: “$t” is not on page ${s.page} of ${s.key}"); assertEquals(if (i.onlyInNotes) 0 else 2, i.sources.size, at)
                for (t in listOf(c.question, c.explanation, c.answer) + c.options) if (!(c.fixedOrder && t == c.question)) for (m in EQUATION.findAll(t)) assertEquals(value(m.groupValues[1]), m.groupValues[2].toInt(), "$at: ${m.value}")
                if (i.type != ItemType.OPEN) for (n in CALC.findAll(c.question + c.explanation)) assertTrue(value(n.value) in 0..9, at)
            }
        } } finally { tmp.deleteRecursively() }
    }
}
