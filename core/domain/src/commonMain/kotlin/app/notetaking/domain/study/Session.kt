package app.notetaking.domain.study

import app.notetaking.domain.model.Id
import kotlin.random.Random

/** What is asked next. [misses]: wrong answers of today from before, so that three on one day are enough (SES-3). */
class Session(ids: List<Id>, misses: Map<Id, Int> = emptyMap()) {
    private val left = ArrayDeque(ids.distinct()); private val missed = HashMap(misses)
    val total = left.size
    var done = 0; private set
    /** Answered right without a miss in this session. */
    var atOnce = 0; private set
    private val again = HashSet<Id>()
    val current: Id? get() = left.firstOrNull()

    /** [isDone]: finishes the item for today. Otherwise it goes to the end, until it was wrong too often. */
    fun answered(isDone: Boolean) {
        val id = left.removeFirstOrNull() ?: return
        if (isDone) { done++; if (id !in again) atOnce++; return }
        again += id; val n = (missed[id] ?: 0) + 1; missed[id] = n
        if (n >= StudyBook.MISSES) done++ else left.addLast(id)
    }
    /** Whether the current item comes back in this session when it is wrong now. */
    val comesAgain get() = current?.let { (missed[it] ?: 0) + 1 < StudyBook.MISSES } == true
    /** It was deleted, here or on the other device. */
    fun remove(id: Id) { if (left.remove(id)) done++ }
}

object Shuffle {
    fun any(count: Int, rnd: Random): List<Int> = (0 until count).shuffled(rnd)
    /** Never in the right order (SES-2). */
    fun wrong(count: Int, rnd: Random): List<Int> { val right = (0 until count).toList(); if (count < 2) return right; while (true) { val s = right.shuffled(rnd); if (s != right) return s } }
}

/**
 * Counts the time in a quiz or a deck (GOAL-2 to GOAL-4). It stops a minute after the last input and starts again with the next one.
 * [save] gets every piece: at the latest after two minutes, so that a crash loses little.
 */
class StudyClock(private val save: (lecture: Id, fromMs: Long, toMs: Long) -> Unit) {
    private var lecture: Id? = null; private var from: Long? = null; private var last = 0L; private var isHere = true
    val isRunning get() = from != null

    /** An item of [lecture] is on the screen now. */
    fun show(lecture: Id, now: Long) { if (lecture != this.lecture) { tick(now); end(now); this.lecture = lecture }; input(now) }
    /** Touch, pen, mouse or key. */
    fun input(now: Long) { tick(now); last = now; if (from == null && isHere && lecture != null) from = now }
    /** Call it every second. */
    fun tick(now: Long) {
        val f = from ?: return
        // A clock that was set back must not make time disappear or count twice.
        if (now < f) { from = now; last = now; return }
        if (now - last >= IDLE) { piece(f, last + IDLE); from = null } else if (now - f >= LONGEST) { piece(f, now); from = now }
    }
    /** The app is in the background, or the window is not in use. It stops at once. */
    fun away(now: Long) { tick(now); end(now); isHere = false }
    fun back(now: Long) { isHere = true; input(now) }
    /** The quiz was closed. */
    fun stop(now: Long) { tick(now); end(now); lecture = null }
    /** What was not saved yet. */
    fun open(now: Long): Long = from?.let { (minOf(now, last + IDLE) - it).coerceAtLeast(0) } ?: 0

    private fun end(now: Long) { from?.let { piece(it, now) }; from = null }
    private fun piece(a: Long, b: Long) { if (b > a) save(lecture!!, a, b) }
    companion object { const val IDLE = 60_000L; const val LONGEST = 120_000L }
}
