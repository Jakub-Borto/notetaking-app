package app.notetaking.domain.study

import app.notetaking.domain.model.Deck
import app.notetaking.domain.model.Id
import app.notetaking.domain.model.ItemType

/** One question or flashcard, without its content. [since]: when it was last brought back from the bin, or [madeMs]. */
class StudyItem(val id: Id, val lecture: Id, val deck: Deck, val type: Int, val topic: String, val madeMs: Long, val since: Long = madeMs, val isShown: Boolean = true, val place: Int = 0)

/** [subject]: the closest marked folder above it (SUB-2). [resets]: when each deck was reset, in order. */
class StudyLecture(
    val id: Id, val subject: Id?, val inQueue: Boolean = false, /** When it came into the queue or left it. */ val queuedMs: Long = 0, /** It left because everything is learned. */ val isFinished: Boolean = false,
    val startedMs: Long? = null, val resets: Map<Deck, List<Long>> = emptyMap(),
)
/** [deck]: null when nobody knows it any more. */
class StudyPiece(val lecture: Id, val fromMs: Long, val toMs: Long, zone: Int, val deck: Deck? = null) { val day = StudyDay.of(fromMs, zone); val ms get() = (toMs - fromMs).coerceAtLeast(0) }

/** [part] of [all] in percent. 100 only when it is really everything, and 0 only when it is nothing (PROG-6). */
class Share(val part: Int, val all: Int) {
    val percent get() = if (all == 0 || part == 0) 0 else if (part == all) 100 else ((part * 200L + all) / (all * 2L)).toInt().coerceIn(1, 99)
    /** Without rounding, for limits. */
    fun reaches(limit: Int) = all > 0 && part * 100L >= limit.toLong() * all
    override fun equals(other: Any?) = other is Share && part == other.part && all == other.all
    override fun hashCode() = part * 31 + all
    override fun toString() = "$part/$all"
}

/** Known and learned now and at an earlier time (PROG-1). [was] has nothing in it when there was nothing yet. */
data class Standing(val known: Share, val learned: Share, val knownBefore: Share, val learnedBefore: Share)

/** Today's work. [extra]: what came later on the same day, so that the percentage never goes down (TODAY-3). */
data class TodaysWork(val done: Int, val all: Int, val extraDone: Int, val extra: Int, /** What is still to do, not sorted. */ val left: List<Id>) { val share get() = Share(done, all); val isDone get() = left.isEmpty() }

enum class QueueState { Learning, UpNext, Waiting }

/**
 * Everything the Study screens show, calculated from the list of answers (LEARN-7). It never changes: after every answer
 * there is a new one. [lectures]: those of one subject are in the order of its queue. [answers]: in the order of their time.
 */
class StudyBook(val lectures: List<StudyLecture>, items: List<StudyItem>, private val answers: Map<Id, List<PastAnswer>>, pieces: List<StudyPiece>, val goal: Int, nowMs: Long, private val zone: Int, private val speeds: Map<Int, Pair<Int, Long>> = emptyMap()) {
    val today = StudyDay.of(nowMs, zone); val monday = StudyDay.monday(today)
    private val dayStart = StudyDay.startMs(today, zone)
    private val byId = lectures.associateBy { it.id }
    private val all = items.groupBy { it.lecture }
    private val shown = all.mapValues { (_, l) -> l.filter { it.isShown } }
    private val pieces = pieces.groupBy { it.day }

    fun lecture(id: Id) = byId[id]
    /** Does the slow part of everything that the screens ask for, so that they only have to count. Before anybody else uses this. */
    fun prepare(): StudyBook { for (l in lectures) { members(l); for (i in items(l.id)) { progress(i); before(i, today); before(i, monday) } }; lastSubject; return this }
    fun items(lecture: Id): List<StudyItem> = shown[lecture].orEmpty()
    fun queue(subject: Id) = lectures.filter { it.subject == subject && it.inQueue }

    // ---- one item

    private fun resets(i: StudyItem) = byId[i.lecture]?.resets?.get(i.deck).orEmpty()
    private fun resetOf(i: StudyItem) = resets(i).lastOrNull() ?: Long.MIN_VALUE
    private fun past(i: StudyItem) = answers[i.id].orEmpty()
    /** As it was when study day [day] began. */
    private fun before(i: StudyItem, day: Int): Progress = then.getOrPut(day) { HashMap() }.getOrPut(i.id) { calculateBefore(i, day) }
    private val then = HashMap<Int, HashMap<Id, Progress>>()
    private fun calculateBefore(i: StudyItem, day: Int): Progress { val start = StudyDay.startMs(day, zone); val reset = resets(i).lastOrNull { it < start } ?: Long.MIN_VALUE; return Learning.of(past(i).filter { it.atMs > reset && it.day < day }) }
    private val now = HashMap<Id, Progress>()
    fun progress(i: StudyItem): Progress = now.getOrPut(i.id) { val reset = resetOf(i); Learning.of(past(i).filter { it.atMs > reset }) }
    /** The answers that still count, for showing what the next one would do. */
    fun counted(i: StudyItem): List<PastAnswer> { val reset = resetOf(i); return past(i).filter { it.atMs > reset } }

    // ---- the queue

    /** The first lecture with questions counts as started while no other ever was (TODAY-1). */
    private fun firstOne(subject: Id): StudyLecture? = if (lectures.any { it.subject == subject && it.startedMs != null }) null else queue(subject).firstOrNull { items(it.id).isNotEmpty() }
    fun isStarted(l: StudyLecture) = l.startedMs != null || l.subject != null && firstOne(l.subject)?.id == l.id
    fun states(subject: Id): Map<Id, QueueState> { var next = true; return queue(subject).associate { l -> l.id to if (isStarted(l)) QueueState.Learning else if (next) { next = false; QueueState.UpNext } else QueueState.Waiting } }

    /** Everything in it is learned, so it can leave the queue (QUEUE-9). */
    fun isLearned(l: StudyLecture) = items(l.id).let { all -> all.isNotEmpty() && all.all { progress(it).learned } }

    /** The lecture that was started last, when it is known well enough on at least two days. Null: not yet (QUEUE-6). */
    private fun lastIsReady(subject: Id, limit: Int): StudyLecture? {
        val last = lectures.filter { it.subject == subject && isStarted(it) && (it.inQueue || it.isFinished) }.maxByOrNull { it.startedMs ?: 0 } ?: return null
        val days = items(last.id).flatMapTo(HashSet()) { i -> past(i).map { it.day } }
        return last.takeIf { known(items(it.id)).reaches(limit) && days.size >= 2 }
    }
    fun next(subject: Id): StudyLecture? = queue(subject).firstOrNull { !isStarted(it) }
    /** The lecture to offer now, and the one that is ready. */
    fun offer(subject: Id, limit: Int): Pair<StudyLecture, StudyLecture>? { val ready = lastIsReady(subject, limit) ?: return null; return next(subject)?.let { it to ready } }
    /** How many wait although the limit is reached (QUEUE-7). */
    fun waiting(subject: Id, limit: Int) = if (lastIsReady(subject, limit) == null) 0 else queue(subject).count { !isStarted(it) }

    // ---- today

    private class Member(val group: Long, val id: Id, val done: Boolean, val open: Boolean)

    private fun isDone(a: List<PastAnswer>) = a.any { it.isDone } || a.count { it.outcome == Outcome.Wrong } >= MISSES

    private val members = HashMap<Id, List<Member>>()
    private fun members(l: StudyLecture) = members.getOrPut(l.id) { findMembers(l) }
    private fun findMembers(l: StudyLecture): List<Member> {
        // One that left the queue today still shows what was done for it.
        if (!l.inQueue && l.queuedMs < dayStart) return emptyList()
        if (!isStarted(l) && l.inQueue || l.startedMs == null && !l.inQueue) return emptyList()
        val out = ArrayList<Member>()
        for (i in all[l.id].orEmpty()) {
            val today = past(i).filter { it.day >= today }; val open = i.isShown && l.inQueue
            /** When it joined the list. What was answered before it came back or was started again belongs to where it was then. */
            fun add(answers: List<PastAnswer>, reset: Long?) {
                val done = isDone(answers); if (!open && !done) return; val first = if (done) answers.first().atMs else Long.MAX_VALUE
                out += Member(listOfNotNull(i.madeMs, i.since, l.startedMs, l.queuedMs, reset).filter { it <= first }.maxOrNull()?.takeIf { it >= dayStart } ?: 0, i.id, done, open)
            }
            // Reset today: what was done stays done, and it is there once more as something new.
            var there = before(i, this.today).isWanted(this.today); var from: Long? = null; fun since(until: Long) = today.filter { (from == null || it.atMs > from!!) && it.atMs <= until }
            for (r in resets(i).filter { it >= dayStart }) { if (there && isDone(since(r))) add(since(r), from) else if (there) continue; there = true; from = r }
            if (there) add(since(Long.MAX_VALUE), from)
        }
        return out
    }

    fun today(lectures: Collection<StudyLecture>, deck: Deck? = null): TodaysWork {
        val groups = lectures.groupBy { it.subject }.values.flatMap { l ->
            // What the day began with is the same for all lectures of a subject, also when only one of them is shown.
            val whole = l.first().subject?.let { s -> this.lectures.filter { it.subject == s } } ?: l
            val base = whole.flatMap(::members).minOfOrNull { it.group }; val ids = l.flatMapTo(HashSet()) { x -> all[x.id].orEmpty().filter { deck == null || it.deck == deck }.map { it.id } }
            l.flatMap(::members).filter { it.id in ids }.map { (it.group == base) to it }
        }
        val (base, extra) = groups.partition { it.first }
        return TodaysWork(base.count { it.second.done }, base.size, extra.count { it.second.done }, extra.size, groups.filter { !it.second.done && it.second.open }.map { it.second.id }.distinct())
    }
    fun today(subject: Id, deck: Deck? = null) = today(lectures.filter { it.subject == subject }, deck)
    /** What is due or new in one lecture, also when it is not in Study (SES-5). */
    fun due(lecture: Id, deck: Deck) = items(lecture).filter { it.deck == deck && (resetOf(it) >= dayStart || before(it, today).isWanted(today)) && !isDone(past(it).filter { a -> a.day >= today && a.atMs > resetOf(it) }) }

    /** First what was due earlier or today, the oldest first, then new items in the order of the queue. Shuffled inside each group (SES-1). */
    fun inOrder(ids: Collection<Id>, rnd: kotlin.random.Random): List<Id> {
        val wanted = ids.toSet(); val place = lectures.withIndex().associate { (i, l) -> l.id to i }
        return shown.values.flatten().filter { it.id in wanted }.shuffled(rnd).map { it to if (resetOf(it) >= dayStart) null else before(it, today).takeIf { p -> !p.isNew } }
            .sortedWith(compareBy<Pair<StudyItem, Progress?>>({ it.second == null }, { it.second?.due ?: Int.MAX_VALUE }, { if (it.second == null) place[it.first.lecture] ?: 0 else 0 })).map { it.first.id }
    }
    /** Wrong answers of today that still count. */
    fun missesToday(id: Id): Int = shown.values.firstNotNullOfOrNull { l -> l.firstOrNull { it.id == id } }?.let { i -> past(i).count { it.day >= today && it.atMs > resetOf(i) && it.outcome == Outcome.Wrong } } ?: 0

    // ---- known and learned

    private fun known(l: List<StudyItem>) = Share(l.count { progress(it).known }, l.size)
    private fun learned(l: List<StudyItem>) = Share(l.count { progress(it).learned }, l.size)
    /** [day]: compared with the beginning of this study day. */
    private fun standing(now: List<StudyItem>, then: List<StudyItem>, day: Int): Standing { val old = then.map { before(it, day) }; return Standing(known(now), learned(now), Share(old.count { it.known }, old.size), Share(old.count { it.learned }, old.size)) }

    /** One lecture, or one deck of it. It keeps its own numbers, in the queue or not. */
    fun ofLecture(lecture: Id, deck: Deck? = null, day: Int = today): Standing { val l = items(lecture).filter { deck == null || it.deck == deck }; val start = StudyDay.startMs(day, zone); return standing(l, l.filter { it.madeMs < start }, day) }

    /** All lectures that were started, also finished ones, but not those that were taken out by hand (PROG-3). */
    fun ofSubject(subject: Id, day: Int = today, deck: Deck? = null): Standing {
        fun items(lecture: Id) = this.items(lecture).filter { deck == null || it.deck == deck }
        val start = StudyDay.startMs(day, zone); val l = lectures.filter { it.subject == subject && isStarted(it) && (it.inQueue || it.isFinished) }
        return standing(l.flatMap { items(it.id) }, l.filter { (it.startedMs ?: 0) < start }.flatMap { x -> items(x.id).filter { it.madeMs < start } }, day)
    }
    /** Everything that can be practiced, also when nothing is left for today: all started lectures, and those that are learned (SES-6). */
    fun practice(subject: Id, deck: Deck): List<Id> = lectures.filter { it.subject == subject && (it.inQueue && isStarted(it) || it.isFinished) }.flatMap { items(it.id) }.filter { it.deck == deck }.map { it.id }
    /** The percentages of a subject drop when these begin, so they are named (PROG-4). */
    fun startedSince(subject: Id, day: Int = today) = lectures.filter { it.subject == subject && it.inQueue && (it.startedMs ?: 0) >= StudyDay.startMs(day, zone) }

    /** The topics with the lowest known percentage, for "More questions" (MAKE-7). Only what was answered and is not all known. */
    fun weakTopics(lecture: Id, count: Int = 5): List<String> = items(lecture).filter { it.topic.isNotBlank() }.groupBy { it.topic }.filterValues { l -> l.any { !progress(it).isNew } }.mapValues { known(it.value) }.filterValues { it.part < it.all }
        .entries.sortedWith(compareBy({ it.value.part.toDouble() / it.value.all }, { -it.value.all }, { it.key })).take(count).map { it.key }

    // ---- time

    fun ms(day: Int, lectures: Set<Id>? = null, deck: Deck? = null): Long = pieces[day].orEmpty().filter { (lectures == null || it.lecture in lectures) && (deck == null || it.deck == deck) }.sumOf { it.ms }
    fun week(lectures: Set<Id>? = null, deck: Deck? = null): List<Long> = (monday..monday + 6).map { ms(it, lectures, deck) }
    /** Time that is only in the sum of both kinds, from before the app told them apart. */
    fun unsorted(days: IntRange, lectures: Set<Id>? = null): Long = days.sumOf { d -> pieces[d].orEmpty().filter { it.deck == null && (lectures == null || it.lecture in lectures) }.sumOf { it.ms } }
    /** About how many minutes these items take: the user's own average, or a usual time until there are 20 answers of a type. At least one minute. */
    fun minutes(ids: Collection<Id>): Int {
        val types = shown.values.flatten().associate { it.id to it.type }
        val ms = ids.sumOf { id -> val t = types[id] ?: return@sumOf 0L; speeds[t]?.takeIf { it.first >= 20 }?.let { it.second / it.first } ?: when (t) { ItemType.SINGLE, ItemType.MULTIPLE -> 45_000L; ItemType.OPEN -> 120_000L; ItemType.CARD -> 15_000L; else -> 60_000L } }
        return if (ids.isEmpty()) 0 else ((ms + 30_000) / 60_000).toInt().coerceAtLeast(1)
    }

    /** Where the user answered last, for "Continue" (GOAL-5). Null: nowhere yet. */
    val lastSubject: Id? by lazy { val at = HashMap<Id, Long>(); for (l in lectures) if (l.subject != null) for (i in items(l.id)) past(i).lastOrNull()?.let { at[l.subject] = maxOf(at[l.subject] ?: 0, it.atMs) }; at.maxByOrNull { it.value }?.key }

    fun lecturesOf(subject: Id): Set<Id> = lectures.filter { it.subject == subject }.mapTo(HashSet()) { it.id }

    companion object { /** After so many wrong answers on a day an item is left alone until tomorrow (SES-3). */ const val MISSES = 3 }
}
