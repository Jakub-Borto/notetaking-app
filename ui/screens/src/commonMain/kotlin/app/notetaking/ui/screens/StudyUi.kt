package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.Pick
import app.notetaking.application.PickedFile
import app.notetaking.application.shortName
import app.notetaking.application.study.*
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Progress
import app.notetaking.domain.study.Share
import app.notetaking.domain.study.Standing
import app.notetaking.ui.design.*

// ---- on the lecture page

/** Getting questions into a lecture (MAKE-1). */
@Composable
fun StudyBar(m: AppModel, n: NodeState) {
    val b = m.book; val count = b?.items(n.id)?.size ?: 0; val l = b?.lecture(n.id); val subject = l?.subject?.let { m.library[it] }; val st = b?.ofLecture(n.id); val numbers = "${st?.known?.percent ?: 0}% known, ${st?.learned?.percent ?: 0}% learned"; val inQueue = l?.inQueue == true && subject != null
    CardBox(Modifier.fillMaxWidth().testTag("study-bar")) {
        FlowRow(Modifier.fillMaxWidth().padding(16.dp, 12.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).widthIn(min = 220.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Icon(Icons.BookOpen, 24.dp, Colors.Text)
                Column { Label("Study", weight = FontWeight.Bold); Quiet(if (inQueue) "${nth(b!!.queue(subject!!.id).indexOfFirst { it.id == n.id } + 1)} in the ${subject.name} queue. ${if (count == 0) "No questions yet" else numbers}" else if (count == 0) "No questions yet. Press “Get files for AI”, paste the prompt in the chat, then import both files below." else if (l?.isFinished == true) "Learned. $numbers" else "${plural(count, "item")}. Not in Study.", maxLines = 3) }
            }
            if (count > 0) AppButton("More questions", { aiFilesDialog(m, n, PromptUse.More) }, icon = Icons.Sparkles)
            if (inQueue) AppButton("Open queue", { m.go(app.notetaking.application.Place.Subject(subject!!.id)) }) else if (l?.isFinished != true) AppButton("Add to Study", { addToStudy(m, n) }, icon = Icons.Plus)
        }
    }
}

/** The quiz or the flashcards of a lecture with their numbers, and their own import (IMP-1). [wide]: there is room for the word on its button. */
@Composable
fun DeckBox(m: AppModel, n: NodeState, deck: Deck, wide: Boolean, modifier: Modifier) = CardBox(modifier.dropPlace(m, n, if (deck == Deck.Quiz) DropPlace.Quiz else DropPlace.Cards).testTag("deck-${deck.name}")) {
    val book = m.book; val items = book?.items(n.id).orEmpty().filter { it.deck == deck }; var at by remember { mutableStateOf(Rect.Zero) }; val quiz = deck == Deck.Quiz
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp)) {
        Row(Modifier.heightIn(min = 52.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Label(if (quiz) "Quiz" else "Flashcards", Modifier.weight(1f), 17.sp, FontWeight.Bold, maxLines = 1)
            if (wide || items.isEmpty()) AppButton("Import", { importQuestions(m, n, deck) }, Modifier.testTag("import-${deck.name}"), icon = Icons.Upload)
            else IconButton(Icons.Upload, if (quiz) "Import questions" else "Import flashcards", { importQuestions(m, n, deck) }, Modifier.testTag("import-${deck.name}"))
            if (items.isNotEmpty() && !LocalRoom.current.tight) StartButton(m, n, deck, items.size)
            if (items.isNotEmpty()) IconButton(Icons.Ellipsis, if (quiz) "More for the quiz" else "More for the flashcards", { m.menu = AppModel.Menu(at, listOf(
                MenuItem(Icons.List, if (quiz) "Show all questions" else "Show all flashcards") { itemsDialog(m, n, deck) }, MenuItem(Icons.History, "Imports") { importsDialog(m, n, deck) }, MenuItem(Icons.RotateCcw, "Reset progress") { resetDialog(m, n, deck) },
                MenuItem(Icons.Trash2, if (quiz) "Delete all questions" else "Delete all flashcards", true) { deleteAll(m, n, deck) })) }, Modifier.onGloballyPositioned { at = it.boundsInRoot() }, 20.dp)
        }
        // The name needs the room next to the small buttons.
        if (items.isNotEmpty() && LocalRoom.current.tight) Box(Modifier.padding(bottom = 10.dp)) { StartButton(m, n, deck, items.size, true) }
        Line()
        if (book == null || items.isEmpty()) Label(if (quiz) "Questions show up here after you import them." else "Cards show up here after you import them.", Modifier.padding(vertical = 12.dp), color = Colors.Quiet, lineHeight = 22.sp)
        else {
            val due = book.due(n.id, deck).size; val types = items.map { it.type }.distinct().size
            Label((if (quiz) "${plural(items.size, "question")}, ${plural(types, "type")}" else plural(items.size, "card")) + ". " + if (due == 0) "Nothing due today" else "$due due today", Modifier.padding(top = 12.dp, bottom = 10.dp), lineHeight = 22.sp)
            KnownAndLearned(book.ofLecture(n.id, deck))
        }
    }
}

/** "Start" does what is due. The arrow next to it always offers both (SES-5). */
@Composable
private fun StartButton(m: AppModel, n: NodeState, deck: Deck, all: Int, wide: Boolean = false) = Row {
    var at by remember { mutableStateOf(Rect.Zero) }; val line = androidx.compose.foundation.BorderStroke(1.dp, Colors.Line); val name = if (deck == Deck.Quiz) "quiz" else "flashcards"
    AppButton("Start", { startLecture(m, n, deck) }, Modifier.testTag("start-${deck.name}").then(if (wide) Modifier.weight(1f) else Modifier), icon = Icons.Play); Spacer(Modifier.width(4.dp))
    Pressable({ val due = m.book?.due(n.id, deck)?.size ?: 0; m.menu = AppModel.Menu(at, listOf(MenuItem(Icons.Play, "Due today ($due)") { startLecture(m, n, deck) }, MenuItem(Icons.List, "All ($all)") { startLecture(m, n, deck, true) })) }, Modifier.size(MinTouch).onGloballyPositioned { at = it.boundsInRoot() }, "Choose what the $name start with", background = Colors.Card, border = line) { Icon(Icons.ChevronDown, 18.dp) }
}

@Composable
fun KnownAndLearned(s: Standing) = Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { ShareView("Known", s.known, s.knownBefore, Modifier.weight(1f)); ShareView("Learned", s.learned, s.learnedBefore, Modifier.weight(1f)) }

/** "83%, was 80%" with a bar whose light part is what was gained (PROG-1). */
@Composable
private fun ShareView(name: String, now: Share, before: Share, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(4.dp)) {
    Quiet(name)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Label("${now.percent}%", weight = FontWeight.Bold); Quiet(if (now.percent == before.percent) "no change" else "was ${before.percent}%") }
    ShareBar(now, before)
}

@Composable
fun ShareBar(now: Share, before: Share, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Colors.Line)) {
    fun part(s: Share) = if (s.all == 0) 0f else s.part.toFloat() / s.all
    Box(Modifier.fillMaxWidth(part(now)).fillMaxHeight().background(Colors.OnActive)); Box(Modifier.fillMaxWidth(minOf(part(now), part(before))).fillMaxHeight().background(Colors.Before))
}

fun typeName(type: Int, options: Int = 0, fixed: Boolean = false) = when (type) { ItemType.SINGLE -> if (fixed && options == 2) "True or false" else "One answer"; ItemType.MULTIPLE -> "Several answers"; ItemType.ORDER -> "Put in order"; ItemType.MATCH -> "Match pairs"; ItemType.TYPED -> "Type the result"; ItemType.OPEN -> "Open question"; else -> "Flashcard" }
private fun ItemState.typeName() = made!!.value.let { typeName(it.type, it.content.options.size, it.content.fixedOrder) }

// ---- importing (IMP-1 to IMP-6)

fun importQuestions(m: AppModel, n: NodeState, deck: Deck) = m.run("The questions could not be imported.", "choosing a question file") { m.choose(Pick.Questions).firstOrNull()?.let { readQuestions(m, n, it, deck) } }

/** [deck]: the box whose "Import" was pressed. Null: the file was dropped on the lecture, and each kind goes into its box. */
fun readQuestions(m: AppModel, n: NodeState, file: PickedFile, deck: Deck?) = m.run("The questions could not be read.", "reading a question file") {
    val zip = m.toasts.during("Reading “${file.name}”…", 300) { m.s.unpacker.open(file.path) }
    // Whether formulas can be drawn is only known when their letters are there.
    m.toasts.during("Checking the questions…", 500) { Formulas.prepare() }; importDialog(m, n, file.name, zip, emptyMap(), deck)
}

private fun importDialog(m: AppModel, n: NodeState, name: String, zip: QuestionZip, chosen: Map<String, Id>, deck: Deck?) {
    val c = m.s.study.check(n.id, name, zip, chosen).let { if (deck == null) it else it.only(deck) }
    if (c.problems.isNotEmpty()) brokenDialog(m, c.problems) else if (deck != null && c.file.items.isEmpty()) otherKindDialog(m, c, deck) else if (c.unclear.isNotEmpty()) whichPdfDialog(m, c) { importDialog(m, n, name, zip, chosen + it, deck) } else readyDialog(m, n, c)
}

private fun things(deck: Deck?, n: Int) = plural(n, when (deck) { Deck.Quiz -> "question"; Deck.Cards -> "flashcard"; null -> "item" })
private fun Deck.box() = if (this == Deck.Quiz) "Quiz" else "Flashcards"
private fun Deck.other() = if (this == Deck.Quiz) Deck.Cards else Deck.Quiz

/** The file of the other box was chosen (IMP-1). */
private fun otherKindDialog(m: AppModel, c: CheckedImport, deck: Deck): Unit = m.show { close ->
    AppDialog(if (deck == Deck.Quiz) "There are no questions in this file" else "There are no flashcards in this file", close, buttons = { AppButton("OK", close, kind = ButtonKind.Primary) }) {
        Quiet(c.name); Label("It has ${things(deck.other(), c.leftOut)}. Press “Import” in the box “${deck.other().box()}” to add ${if (c.leftOut == 1) "it" else "them"}.", lineHeight = 24.sp)
    }
}

private const val FIX = "The question file has these problems. Please fix them and give me the whole zip again."

/** A normal situation, so it is not the big error window (D11). */
private fun brokenDialog(m: AppModel, problems: List<String>): Unit = m.show { close ->
    AppDialog("This file can’t be imported", close, 720.dp, buttons = { AppButton("Close", close); AppButton("Copy error for Claude", { m.s.platform.copyText(FIX + "\n\n" + problems.joinToString("\n")); m.toasts.show("Copied. Paste it in the same chat.") }, icon = Icons.Copy, kind = ButtonKind.Primary) }) {
        Label("Nothing was changed.")
        Exact(problems.joinToString("\n"))
        Quiet("Copy the error, paste it in the same chat, and import the new file it gives you.", maxLines = 3)
    }
}

@Composable
private fun Exact(text: String) = SelectionContainer { BasicText(text, Modifier.fillMaxWidth().background(Colors.Desk, RoundedCornerShape(10.dp)).padding(14.dp).testTag("problems"), textStyle(14.5.sp, lineHeight = 21.sp).copy(fontFamily = FontFamily.Monospace)) }

/** The file came without known keys, for example because the prompt was written by hand (FILE-6). */
private fun whichPdfDialog(m: AppModel, c: CheckedImport, then: (Map<String, Id>) -> Unit): Unit = m.show { close ->
    val said = remember { mutableStateMapOf<String, Id>() }
    AppDialog("Which PDF is meant?", close, buttons = { AppButton("Cancel", close); AppButton("Continue", { close(); then(said.toMap()) }, kind = ButtonKind.Primary, enabled = c.unclear.all { it in said }) }) {
        Label("The questions name pages of these files, and the lecture has more than one PDF that fits.", lineHeight = 24.sp)
        for (k in c.unclear) Column { Label("“$k”", Modifier.padding(bottom = 6.dp), weight = FontWeight.Bold); for (x in c.candidates(k)) CheckRow(x.name, said[k] == x.id, { said[k] = x.id }, plural(x.file?.pages ?: 0, "page"), radio = true); CheckRow("None of them", said[k] == SourceMap.NONE, { said[k] = SourceMap.NONE }, "without links", radio = true) }
    }
}

/** "7 choice, 1 order, 1 match, 1 typed, 2 open, 10 flashcards, 4 pictures" */
private fun summary(c: CheckedImport): String {
    fun n(vararg t: Int) = c.file.items.count { it.type in t }
    val cards = n(ItemType.CARD)
    return listOf(n(ItemType.SINGLE, ItemType.MULTIPLE) to "choice", n(ItemType.ORDER) to "order", n(ItemType.MATCH) to "match", n(ItemType.TYPED) to "typed", n(ItemType.OPEN) to "open").filter { it.first > 0 }.map { "${it.first} ${it.second}" }
        .plus(listOfNotNull(if (cards > 0) plural(cards, "flashcard") else null, if (c.pictures.isNotEmpty()) plural(c.pictures.size, "picture") else null)).joinToString(", ")
}

private fun texts(c: ItemContent) = listOf(c.question, c.explanation, c.answer) + c.options + c.steps + c.pairs.flatMap { listOf(it.term, it.meaning) }

private fun readyDialog(m: AppModel, n: NodeState, c: CheckedImport): Unit = m.show { close ->
    val count = c.file.items.size; val decks = c.file.items.map { Deck.of(it.type) }.distinct(); val deck = decks.singleOrNull(); val what = things(deck, count); var busy by remember { mutableStateOf(false) }
    // Formulas that cannot be drawn are shown as they are written, so they do not stop the import (MATH-3).
    val formulas = remember { c.file.items.flatMap { i -> texts(i.content).flatMap(Markdown::formulas).distinct().mapNotNull { f -> Formulas.problem(f)?.let { "${i.label}: $f\n  $it" } } } }
    fun add() { busy = true; m.run("The questions could not be imported.", "importing questions") {
        try {
            val finished = m.library[n.id]?.queueSet?.value?.let { !it.on && it.learned } == true; val ids = m.toasts.during("Adding $what…", 400) { m.s.study.addAll(c.parts()) }; close()
            m.toasts.show("$what added", "Undo") { undoImport(m, ids) }
            if (finished) studyNewDialog(m, n)
        } finally { busy = false }
    } }
    AppDialog(if (deck == Deck.Cards) "Import flashcards" else "Import questions", close, 640.dp, buttons = { AppButton("Cancel", close); AppButton("Add $what", ::add, icon = Icons.Plus, kind = ButtonKind.Primary, enabled = !busy) }) {
        Quiet(c.name)
        Column {
            Found(Icons.Check, "$what ${if (count == 1) "is" else "are"} ready", summary(c), null)
            Lacking(c.withoutSlide, "page in the slides"); Lacking(c.withoutAiNote, "page in the AI note")
            if (formulas.isNotEmpty()) Found(Icons.TriangleAlert, "${plural(formulas.size, "formula")} can’t be drawn", "They will be shown as LaTeX text.") { Exact(formulas.joinToString("\n")); AppButton("Copy for Claude", { m.s.platform.copyText("These formulas can’t be drawn. Please write them in another way and give me the whole zip again.\n\n" + formulas.joinToString("\n")); m.toasts.show("Copied. Paste it in the same chat.") }, icon = Icons.Copy) }
        }
        if (deck != null && c.leftOut > 0) Label("${things(deck.other(), c.leftOut)} in this file ${if (c.leftOut == 1) "is" else "are"} left out. Press “Import” in the box “${deck.other().box()}” for ${if (c.leftOut == 1) "it" else "them"}.", lineHeight = 24.sp)
        Quiet("They join this lecture’s ${when (deck) { Deck.Quiz -> "quiz"; Deck.Cards -> "flashcards"; null -> "quiz and flashcards" }}. Your answers and progress stay as they are.", maxLines = 3)
    }
}

@Composable
private fun Lacking(items: List<ReadItem>, what: String) { if (items.isNotEmpty()) Found(Icons.TriangleAlert, if (items.size == 1) "1 item has no $what" else "${items.size} items have no $what", "They can be imported anyway.") { for (i in items) Quiet("${i.number}. ${i.content.question.lineSequence().first { it.isNotBlank() }.trim()}", maxLines = 2) } }

/** One line of what the check found. [more]: shown after pressing "Show". */
@Composable
private fun Found(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, more: (@Composable ColumnScope.() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Line()
    Row(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(icon, 20.dp); Column(Modifier.weight(1f)) { Label(title, weight = FontWeight.Bold); Quiet(text, maxLines = 3) }; if (more != null) AppButton(if (open) "Hide" else "Show", { open = !open }) }
    if (open && more != null) Column(Modifier.padding(start = 32.dp, bottom = 12.dp), Arrangement.spacedBy(6.dp), content = more)
}

fun undoImport(m: AppModel, ids: List<Id>) = m.run("The import could not be taken back.", "undoing an import") { for (id in ids) m.s.study.removeImport(id); m.toasts.show("The import was taken back. It is in the bin for 30 days.") }

/** The lecture had left the queue, because everything in it was learned (IMP-6). */
private fun studyNewDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    AppDialog("Study the new ones?", close, buttons = { AppButton("Not now", close); AppButton("Yes", { close(); m.run("The lecture could not be added to Study.", "adding a lecture to Study") { m.s.study.putBack(n.id); m.toasts.show("${n.shortName} is in Study again") } }, kind = ButtonKind.Primary) }) {
        Label("Everything in ${n.shortName} was learned. Only the new questions come back.", lineHeight = 24.sp)
    }
}

/** All imports of one box, newest first (IMP-5). Version 2.0.0 made one import of both kinds: it is in both lists, and says so. */
private fun importsDialog(m: AppModel, n: NodeState, deck: Deck): Unit = m.show { close ->
    var list by remember { mutableStateOf<List<Pair<ImportState, String>>?>(null) }
    LaunchedEffect(m.book) { list = m.read { val items = m.store.items(n.id).filter { !it.isBinned }.groupBy { it.made!!.value.import }.mapValues { (_, l) -> l.groupingBy { it.deck }.eachCount() }; m.store.imports().filter { it.lecture == n.id && !it.isBinned }.sortedByDescending { it.made!!.value.atMs }.filter { items[it.id]?.containsKey(deck) == true }.map { i -> val c = items.getValue(i.id); i to Deck.entries.filter { it in c }.joinToString(" and ") { things(it, c.getValue(it)) } } } }
    AppDialog("Imports", close, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
        Column { for ((i, count) in list.orEmpty()) key(i.id) { Line(); Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Label(i.made!!.value.name, weight = FontWeight.Bold, maxLines = 1); Quiet("${dayAndClock(i.made!!.value.atMs, m.s.nowMs())}, $count") }
            AppButton("Remove this import", { m.run("The import could not be removed.", "removing an import") { m.s.study.removeImport(i.id); m.toasts.show("The import is in the bin", "Undo") { m.run("The import could not be restored.", "restoring an import") { m.s.study.restoreImport(i.id); m.toasts.show("The import was restored") } } } }, icon = Icons.Trash2)
        } } }
        if (list?.isEmpty() == true) Label("There are no imports here.", color = Colors.Quiet)
    }
}

// ---- all questions of a lecture (DEL-2)

private fun state(p: Progress) = if (p.isNew) "New" else if (p.learned) "Learned" else if (p.known) "Known" else "Not known"

private fun itemsDialog(m: AppModel, n: NodeState, deck: Deck): Unit = m.show { close ->
    var items by remember { mutableStateOf<List<ItemState>?>(null) }; var open by remember { mutableStateOf<Id?>(null) }; val book = m.book; val rows = book?.items(n.id).orEmpty().associateBy { it.id }
    LaunchedEffect(m.book) { items = m.read { m.store.items(n.id) }.filter { it.deck == deck } }
    val shown = items.orEmpty().filter { it.id in rows }
    AppDialog(if (deck == Deck.Quiz) "All questions" else "All flashcards", close, 900.dp, buttons = { AppButton("Close", close, kind = ButtonKind.Primary) }) {
        Quiet("${n.name}, ${plural(shown.size, if (deck == Deck.Quiz) "question" else "card")}")
        Column { for (i in shown) key(i.id) {
            Line()
            Pressable({ open = if (open == i.id) null else i.id }, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("item"), round = 6.dp, align = Alignment.CenterStart) { Row(Modifier.padding(4.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(if (open == i.id) Icons.ChevronDown else Icons.ChevronRight, 18.dp, Colors.Quiet); Column(Modifier.weight(1f)) { Label(i.title(), maxLines = 1); Quiet(listOf(i.typeName(), i.made!!.value.topic).filter { it.isNotBlank() }.joinToString(", ")) }; Quiet(state(book!!.progress(rows.getValue(i.id))))
            } }
            if (open == i.id) Column(Modifier.padding(start = 34.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) { ItemView(m, n, i); AppButton("Delete question", { deleteQuestion(m, i) }, icon = Icons.Trash2, kind = ButtonKind.Destructive) }
        } }
        if (items != null && shown.isEmpty()) Label("Nothing is left here.", color = Colors.Quiet)
    }
}

fun deleteQuestion(m: AppModel, i: ItemState) = m.run("The question could not be deleted.", "deleting a question") { m.s.study.delete(i); m.toasts.show("Question deleted", "Undo") { m.run("The question could not be restored.", "restoring a question") { m.s.study.restore(i); m.toasts.show("Question restored") } } }

/** Empties one box (DEL-3). Like every deletion it can be undone, and it is in the bin for 30 days. */
private fun deleteAll(m: AppModel, n: NodeState, deck: Deck) = m.run("They could not be deleted.", "deleting all questions of a lecture") {
    val d = m.s.study.deleteAll(n.id, deck); val what = things(deck, d.count)
    if (d.count > 0) m.toasts.show("$what deleted", "Undo") { m.run("They could not be restored.", "restoring all questions of a lecture") { m.s.study.undoDeleteAll(d); m.toasts.show("$what restored") } }
}

/** A question with its solution, for reading. */
@Composable
fun ItemView(m: AppModel, n: NodeState, i: ItemState) {
    val c = i.made!!.value.content
    StudyText(m, i, c.question, Modifier.fillMaxWidth(), 17.sp, FontWeight.SemiBold)
    @Composable fun row(mark: String, right: Boolean, text: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Label(mark, Modifier.widthIn(min = 22.dp), weight = FontWeight.Bold, color = if (right) Colors.Ok else Colors.Quiet, lineHeight = 25.sp); StudyText(m, i, text, Modifier.weight(1f), small = true); if (right) Label("Right answer", color = Colors.Ok, weight = FontWeight.SemiBold) }
    if (c.options.isNotEmpty() || c.steps.isNotEmpty() || c.pairs.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        c.options.forEachIndexed { k, t -> row("${'A' + k}", k in c.correct, t) }; c.steps.forEachIndexed { k, t -> row("${k + 1}.", false, t) }
        for (p in c.pairs) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { StudyText(m, i, p.term, Modifier.weight(1f), weight = FontWeight.SemiBold, small = true); StudyText(m, i, p.meaning, Modifier.weight(2f), small = true) }
    }
    c.number?.let { Label("Right answer: ${plain(it.value)}" + if (it.tolerance > 0) " (up to ${plain(it.tolerance)} away)" else "") }
    if (c.accept.isNotEmpty()) Label("Right answers: ${c.accept.joinToString(", ")}", lineHeight = 24.sp)
    if (c.answer.isNotEmpty()) { Label("Model answer", weight = FontWeight.Bold); StudyText(m, i, c.answer, Modifier.fillMaxWidth()); for (p in c.points) Quiet("${plain(p.score)}  ${p.text}", maxLines = 4) }
    if (c.explanation.isNotBlank()) { if (i.deck == Deck.Quiz) Label("Explanation", weight = FontWeight.Bold) else Line(); StudyText(m, i, c.explanation, Modifier.fillMaxWidth()) }
    Quiet(sourceText(m, n, i), maxLines = 3)
}

internal fun plain(d: Double) = if (d == kotlin.math.floor(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString()

/** "Slide 34, AI note, page 5" (SRC-3, SRC-5). */
fun sourceText(m: AppModel, n: NodeState, i: ItemState): String {
    val x = i.made!!.value; if (x.onlyInNotes) return "Only in your handwritten notes"; if (x.sources.isEmpty()) return "No source found"
    return x.sources.joinToString(", ") { s -> val f = m.library.all[s.file]; val ai = f?.type == NodeType.AiNote; val several = f != null && m.library.children(n.id, f.type).size > 1; (if (ai) "AI note, page ${s.page + 1}" else "Slide ${s.page + 1}") + if (several) " in “${f!!.name}”" else "" }
}
