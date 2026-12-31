package app.notetaking.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.notetaking.application.shortName
import app.notetaking.application.study.GradeProblem
import app.notetaking.domain.model.*
import app.notetaking.domain.study.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** How one item is shown this time, and what the user did with it so far. */
class Ask(val item: ItemState, rnd: Random, val shownMs: Long) {
    val type = item.made!!.value.type; val content = item.made!!.value.content
    /** What is at each place, as numbers of the file. */
    val options = content.options.indices.toList().let { if (content.fixedOrder) it else Shuffle.any(it.size, rnd) }
    val meanings = Shuffle.any(content.pairs.size, rnd)
    var chosen by mutableStateOf(emptySet<Int>())
    var steps by mutableStateOf(Shuffle.wrong(content.steps.size, rnd)); var moved by mutableStateOf(false)
    /** Term to meaning. */ var matched by mutableStateOf(emptyMap<Int, Int>()); var term by mutableStateOf<Int?>(null)
    var text by mutableStateOf("")
    /** A card shows its back, or an open question its model answer. */ var isTurned by mutableStateOf(false)
    /** Null until it was checked and saved. */ var outcome by mutableStateOf<Outcome?>(null)
    /** Of an open answer. */ var score by mutableStateOf(-1); /** What was enough once stays done (TODAY-3). */ var best = -1; var answer: Id? = null
    /** What is known about it now, for "It comes back in 2 days". */ var after by mutableStateOf<Progress?>(null)
    /** An open answer that was sent and has no score yet. */ var reading by mutableStateOf<Reading?>(null); var grade by mutableStateOf<Grade?>(null); /** Why there is no grade, when only the user can help. */ var said by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false); val isChecked get() = outcome != null

    val isAnswered get() = when (type) { ItemType.SINGLE, ItemType.MULTIPLE -> chosen.isNotEmpty(); ItemType.ORDER -> true; ItemType.MATCH -> matched.size == content.pairs.size; else -> text.isNotBlank() }
    fun choose(option: Int) { if (isChecked) return; chosen = if (type == ItemType.SINGLE) setOf(option) else if (option in chosen) chosen - option else chosen + option }
    /** A meaning belongs to one term only. Pressing again changes it. */
    fun match(meaning: Int) { val t = term ?: matched.entries.firstOrNull { it.value == meaning }?.key ?: return; if (isChecked) return; matched = matched.filterValues { it != meaning } + (t to meaning); term = content.pairs.indices.firstOrNull { it !in matched } }
    fun isRight(): Boolean = when (type) {
        ItemType.SINGLE, ItemType.MULTIPLE -> Checking.options(chosen, content.correct); ItemType.ORDER -> steps == steps.indices.toList(); ItemType.MATCH -> matched.size == content.pairs.size && matched.all { (t, m) -> t == m }
        else -> content.number?.let { Checking.number(text, it) } ?: Checking.text(text, content.accept)
    }
    /** For the list of answers and the export. */
    fun given(): String = when (type) { ItemType.SINGLE, ItemType.MULTIPLE -> chosen.sorted().joinToString("; ") { content.options[it] }; ItemType.ORDER -> steps.joinToString("; ") { content.steps[it] }; ItemType.MATCH -> matched.toSortedMap().entries.joinToString("; ") { (t, x) -> "${content.pairs[t].term} = ${content.pairs[x].meaning}" }; ItemType.CARD -> ""; else -> text.trim() }
}

enum class Reading { Now, Later }
/** So long the user waits for a grade. */
private const val PATIENCE = 20_000L

/** A quiz or flashcards that are open. They fill the window (PLACE-3). Every answer is saved at once (SES-4). */
class SessionModel(val m: AppModel, val title: String, val deck: Deck, val lecture: Id?, val subject: Id?, private val items: Map<Id, ItemState>, ids: List<Id>, private val rnd: Random = Random.Default) {
    private val book0 = m.book!!; private val session = Session(ids, ids.associateWith(book0::missesToday))
    var ask by mutableStateOf<Ask?>(null); private set
    /** Goes up with every item, also when the same one comes again. */ var turn by mutableIntStateOf(0); private set
    val total get() = session.total; var done by mutableIntStateOf(0); private set; val atOnce get() = session.atOnce
    /** Pages over the quiz (SRC-1). */ var slides by mutableStateOf<SlidesOver?>(null)
    var now by mutableLongStateOf(m.s.study.nowMs()); private set
    private var typing: Job? = null; private var ticking: Job? = null

    // The time goes on while something else is on top, such as a slide.
    private val clock = StudyClock { l, from, to -> m.run("The study time could not be saved.", "saving study time") { m.s.study.time(l, from, to, deck) } }
    /** Minutes of today, with those that are not saved yet. */
    val todayMs get() = (m.book?.let { it.ms(it.today) } ?: 0) + clock.open(now)
    fun input() { now = m.s.study.nowMs(); clock.input(now) }
    fun away() = clock.away(m.s.study.nowMs()); fun back() = clock.back(m.s.study.nowMs())

    fun start() { show(); ticking = m.launchHere { while (isActive) { /* Real seconds, whatever the clock of the screen does. */ withContext(Dispatchers.Default) { delay(1000) }; now = m.s.study.nowMs(); clock.tick(now); lookForGrade() } } }

    private fun show() {
        done = session.done; val id = session.current
        // Deleted on the other device while the quiz was open.
        if (id != null && m.book?.items(items.getValue(id).lecture)?.none { it.id == id } == true) { session.remove(id); return show() }
        if (id == null) { ask = null; end(); return }
        val a = Ask(items.getValue(id), rnd, m.s.study.nowMs()); turn++; ask = a; clock.show(a.item.lecture, a.shownMs)
        if (a.type == ItemType.OPEN) m.run("What you had typed could not be read.", "reading a draft") { val d = m.s.study.draft(id); if (a.text.isEmpty()) a.text = d }
    }

    /** Kept while typing, as quickly as other texts (GRADE-12). */
    fun type(a: Ask, text: String) { a.text = text; if (a.type != ItemType.OPEN) return; typing?.cancel(); typing = m.run("What you typed could not be saved.", "saving a draft") { delay(500); m.s.study.keepDraft(a.item.id, text) } }

    fun check() { val a = ask ?: return; if (a.isChecked || a.busy || !a.isAnswered || a.isTurned && a.type == ItemType.OPEN) return; if (a.reading != null) { if (a.reading == Reading.Later) goOn(); return }; if (a.type == ItemType.OPEN) checkOpen(this, a) else save(a, if (a.isRight()) Outcome.Right else Outcome.Wrong) }
    fun turn() { ask?.let { if (it.type == ItemType.CARD && !it.isTurned) it.isTurned = true } }
    fun rate(o: Outcome) { val a = ask ?: return; if (a.type == ItemType.CARD && a.isTurned && !a.busy && !a.isChecked) save(a, o) { next() } }
    /** The user scored an open answer alone (GRADE-9). */
    fun scoreAlone(a: Ask, score: Int) {
        if (a.busy) return; val old = a.answer
        if (old == null) save(a, if (score >= Outcome.ENOUGH) Outcome.Right else Outcome.Wrong, score) else rescore(a, score)
    }
    /** "Not fair? Change it" (GRADE-7). */
    fun rescore(a: Ask, score: Int) { val id = a.answer ?: return; if (a.busy || score !in 0..10) return; a.busy = true; m.run("The score could not be changed.", "changing a score") { try { m.s.study.score(a.item, id, score); m.s.grading.scored(id); scored(a, score) } finally { a.busy = false } } }
    fun scored(a: Ask, score: Int) { a.score = score; a.best = maxOf(a.best, score); val o = if (score >= Outcome.ENOUGH) Outcome.Right else Outcome.Wrong; a.outcome = o; a.after = after(a, o) }

    private fun after(a: Ask, o: Outcome): Progress? { val b = m.book ?: return null; val i = b.items(a.item.lecture).firstOrNull { it.id == a.item.id } ?: return null; return Learning.after(b.counted(i).filter { it.atMs < a.shownMs }, m.s.study.outcomeNow(o)) }
    /** What a rating would do now, for the text on its button. */
    fun preview(a: Ask, o: Outcome): Progress? = after(a, o)

    /** Shows the result only after it is on the disk. */
    fun save(a: Ask, o: Outcome, score: Int = -1, then: () -> Unit = {}) {
        if (a.busy) return; a.busy = true; typing?.cancel(); val after = after(a, o)
        m.run("The answer could not be saved.", "saving an answer") { try {
            a.answer = m.s.study.answer(a.item, if (score >= 0) Outcome.Open else o, a.given(), score, m.s.study.nowMs() - a.shownMs); if (a.type == ItemType.OPEN) m.s.study.keepDraft(a.item.id, "")
            a.score = score; a.best = score; a.after = after; a.outcome = o
        } finally { a.busy = false }; then() }
    }

    /** Saves an open answer, and only then asks for a grade. After 20 seconds the user can go on without it (GRADE-8). */
    fun send(a: Ask) {
        if (a.busy) return; a.busy = true; typing?.cancel(); val given = a.given()
        m.run("The answer could not be saved.", "saving an open answer") {
            val id = try { m.s.study.answer(a.item, Outcome.Open, given, -1, m.s.study.nowMs() - a.shownMs).also { a.answer = it; m.s.study.keepDraft(a.item.id, "") } } finally { a.busy = false }
            a.reading = Reading.Now; val patience = launch { withContext(Dispatchers.Default) { delay(PATIENCE) }; if (a.reading == Reading.Now) a.reading = Reading.Later }
            try { val g = m.s.grading.grade(a.item, id, given); if (ask === a && !isOver) { a.grade = g; a.reading = null; if (a.outcome == null) scored(a, g.score) } else m.s.grading.isNew(id) }
            catch (e: GradeProblem.Temporary) { a.reading = Reading.Later; m.s.grading.wake() }
            catch (e: GradeProblem) { a.said = e.text; a.isTurned = true; a.reading = null }
            catch (e: Exception) { if (a.reading != null) a.reading = Reading.Later; throw e }
            finally { patience.cancel() }
        }
    }
    /** The grade came after all, while the question is still on the screen. */
    private suspend fun lookForGrade() { val a = ask ?: return; val id = a.answer ?: return; if (a.reading != Reading.Later || id !in m.s.grading.news.value) return; val g = m.store.answers(a.item.id).firstOrNull { it.id == id }?.grade?.value ?: return; m.s.grading.looked(id); if (ask === a) { a.grade = g; a.reading = null; scored(a, g.score) } }
    /** Going on without a grade finishes the item for today, whatever the grade will be. */
    private fun waits(a: Ask) { val id = a.answer ?: return; if (a.reading != null && !a.isChecked) m.run("The answer could not be saved.", "going on without a grade") { m.s.study.wait(a.item, id) } }

    val comesAgain get() = session.comesAgain
    fun next() { val a = ask ?: return; val o = a.outcome ?: return; if (a.busy) return; session.answered(o.isDone || a.best >= Outcome.ENOUGH); show(); if (ask != null) afterItem(this) }
    /** Goes on before there is a grade. It counts as done for today (GRADE-8). */
    fun goOn() { ask?.let(::waits); session.answered(true); show(); if (ask != null) afterItem(this) }
    fun delete() { val a = ask ?: return; session.remove(a.item.id); deleteQuestion(m, a.item); show() }

    /** X, Escape or Back: closes the slide first, then the quiz. What was not checked is still there next time. */
    fun close() { if (slides != null) { slides = null; return }; leave() }
    private var isOver = false
    fun leave() { if (isOver) return; isOver = true; val a = ask; if (a != null) waits(a); if (a != null && a.type == ItemType.OPEN && a.answer == null) { typing?.cancel(); m.run("What you typed could not be saved.", "saving a draft") { m.s.study.keepDraft(a.item.id, a.text) } }; ticking?.cancel(); clock.stop(m.s.study.nowMs()); if (m.session === this) m.session = null }
    private fun end() { val s = this; leave(); sessionEnded(s) }
}

/** What is asked, in the right order. Null when nothing is left. */
suspend fun AppModel.openSession(title: String, deck: Deck, lecture: Id?, subject: Id?, ids: Collection<Id>) {
    val b = book ?: return; val lectures = ids.toSet().let { want -> b.lectures.filter { l -> b.items(l.id).any { it.id in want } } }
    val all = read { lectures.flatMap { store.items(it.id) } }.filter { it.id in ids.toSet() }.associateBy { it.id }; val order = b.inOrder(all.keys, Random.Default); if (order.isEmpty()) return
    Formulas.prepare(); session?.leave(); dialog = null; menu = null; toasts.current = null
    session = SessionModel(this, title, deck, lecture, subject, all, order).also { it.start() }
}

private fun word(deck: Deck) = if (deck == Deck.Quiz) "quiz" else "flashcards"

/** From the lecture: what is due, or a question when nothing is (SES-5). [everything]: also what is not due. */
fun startLecture(m: AppModel, n: NodeState, deck: Deck, everything: Boolean = false) { m.run("The ${word(deck)} could not be opened.", "opening a ${word(deck)}") {
    val b = m.book ?: return@run; val all = b.items(n.id).filter { it.deck == deck }; val due = b.due(n.id, deck)
    if (due.isEmpty() && !everything) nothingDue(m, n, deck, all.size) else m.openSession("${n.shortName}, ${word(deck)}", deck, n.id, null, (if (everything) all else due).map { it.id })
} }
