package app.notetaking.application.study

import app.notetaking.application.*
import app.notetaking.application.Library.Companion.placeIn
import app.notetaking.application.errors.ExpectedProblem
import app.notetaking.domain.model.*
import app.notetaking.domain.study.*

/** A question file that was checked against its lecture. Nothing is changed before the user says yes (IMP-2). */
class CheckedImport(val lecture: Id, val name: String, private val zip: QuestionZip, val file: QuestionFile, private val map: SourceMap, private val hasSlides: Boolean, private val hasAiNotes: Boolean, /** What the file has besides, for the other box (IMP-1). */ val leftOut: Int = 0) {
    /** Only the questions or only the flashcards of the file. */
    fun only(deck: Deck): CheckedImport { val (mine, other) = file.items.partition { Deck.of(it.type) == deck }; return CheckedImport(lecture, name, zip, QuestionFile(mine, file.problems), map, hasSlides, hasAiNotes, other.size) }
    /** One import for each box that gets something. */
    fun parts(): List<CheckedImport> = Deck.entries.map(::only).filter { it.file.items.isNotEmpty() }
    /** Keys for which the user has to say which PDF is meant. */
    val unclear: List<String> = file.items.flatMap { i -> i.sources.map { it.key } }.distinct().filter(map::isUnclear)
    fun candidates(key: String) = map.candidates(key)
    private val found = file.items.associateWith { i -> i.sources.map { it to map.find(it) } }
    val problems: List<String> = file.problems + if (file.problems.isNotEmpty()) emptyList() else found.flatMap { (i, l) -> l.mapNotNull { (_, f) -> (f as? SourceMap.Found.Missing)?.let { "${i.label}: ${it.why}" } } }
    val isReady get() = problems.isEmpty() && unclear.isEmpty()
    fun sources(i: ReadItem): List<Source> = found.getValue(i).mapNotNull { (s, f) -> (f as? SourceMap.Found.Page)?.let { Source(it.file, it.page, s.main) } }

    private fun lacks(slides: Boolean) = file.items.filter { i -> !i.onlyInNotes && i.sources.none { it.key.lowercase().startsWith("ai") != slides } }
    /** Without a page in the slides, or in the AI note. A kind of file that the lecture does not have is not missed (IMP-2). */
    val withoutSlide: List<ReadItem> get() = if (hasSlides) lacks(true) else emptyList()
    val withoutAiNote: List<ReadItem> get() = if (hasAiNotes) lacks(false) else emptyList()
    val pictures: Map<String, ZipPicture> get() = file.items.flatMapTo(LinkedHashSet()) { it.pictures }.associateWith { zip.pictures.getValue(it) }
}

/** Everything that changes something in Study. What the screens show comes from [book]. */
class Study(private val store: Store, private val files: FileStore, private val clock: () -> Long, /** Minutes ahead of UTC at a time. */ private val zone: (Long) -> Int) {
    private val library get() = store.library.value
    private val mark get() = store.device.take(3)
    /** Whole days that a test build is ahead of the clock (TEST-6). Always 0 in the real app. */
    @kotlin.concurrent.Volatile var daysAhead = 0
    /** Study has its own time, so that trying out the days changes nothing else. */
    fun nowMs() = clock() + daysAhead * StudyDay.MS
    fun day() = nowMs().let { StudyDay.of(it, zone(it)) }
    fun outcomeNow(o: Outcome) = nowMs().let { PastAnswer(it, zone(it), o) }

    /** Calculated from the database. Call it on a background thread: it can be a lot. */
    suspend fun book(): StudyBook {
        val l = library; val data = store.study(); val now = nowMs(); val out = ArrayList<StudyLecture>()
        fun lecture(n: NodeState, subject: Id?) = StudyLecture(n.id, subject, n.isQueued, n.queueSet?.value?.atMs ?: 0, n.queueSet?.value?.let { !it.on && it.learned } == true, n.startSet?.value?.atMs, Deck.entries.associateWith(n::resetTimes))
        for (s in l.subjects) { val queue = l.queue(s.id); (queue + (l.lecturesOf(s.id) - queue.toSet())).mapTo(out) { lecture(it, s.id) } }
        val done = out.mapTo(HashSet()) { it.id }; l.all.values.filter { it.type == NodeType.Lecture && it.id !in done && !l.isBinned(it) }.mapTo(out) { lecture(it, null) }
        val there = out.mapTo(HashSet()) { it.id }
        return StudyBook(out, data.items.filter { it.lecture in there }, data.answers, data.pieces, data.goal, now, zone(now), data.speeds)
    }

    // ---- subjects and prompts

    suspend fun mark(folder: Id, on: Boolean) = set(folder, SubjectMark(on))
    suspend fun limit(folder: Id, percent: Int) = set(folder, SubjectLimit(percent.coerceIn(1, 100)))
    /** An empty one removes it. [use]: see [PromptOf]. */
    suspend fun prompt(id: Id, use: Int, text: String) = set(id, PromptOf(use, text.trim().ifEmpty { null }))
    suspend fun goal(minutes: Int) = set(StudyGoal.TARGET, StudyGoal((minutes / 5 * 5).coerceIn(5, 240)))
    private suspend fun set(id: Id, c: Change) { store.commit(listOf(nodeDraft(id, c))) }

    // ---- the queue

    /** Gives only [moved] a new place, unless others have none or the same one. */
    private fun arrange(subject: Id, order: List<NodeState>, moved: Set<Id>): List<Draft> {
        val places = arrayOfNulls<String>(order.size); var last: String? = null; var good = true
        for ((i, n) in order.withIndex()) if (n.id !in moved) { val p = n.placeIn(subject); if (p == null || last != null && p <= last) { good = false; break }; places[i] = p; last = p }
        val out = ArrayList<Draft>(); last = null
        for ((i, n) in order.withIndex()) { val p = places[i].takeIf { good } ?: Order.between(last, if (good) places.drop(i + 1).firstOrNull { it != null } else null, mark).also { out += nodeDraft(n.id, QueuePlace(subject, it)) }; last = p }
        return out
    }

    /** To the end of the queue, in this order (QUEUE-1). */
    suspend fun add(lectures: List<Id>) {
        val l = library; val now = nowMs()
        store.commit(lectures.mapNotNull { l[it] }.filter { !it.isQueued }.groupBy { l.subjectOf(it) ?: throw ExpectedProblem("“${it.name}” is not in a subject yet. Mark a folder above it as a subject first.") }
            .flatMap { (s, new) -> arrange(s.id, l.queue(s.id) + new, new.mapTo(HashSet()) { it.id }) + new.map { nodeDraft(it.id, QueueIn(true, now)) } })
    }
    /** Its progress stays (QUEUE-4). */
    suspend fun remove(lecture: Id) = set(lecture, QueueIn(false, nowMs()))
    /** Undo of [remove], and "Keep it": back to its old place. */
    suspend fun putBack(lecture: Id) = set(lecture, QueueIn(true, nowMs()))
    /** In front of [before], or to the end. */
    suspend fun place(lecture: Id, before: Id?) {
        val l = library; val n = l[lecture] ?: return; val s = l.subjectOf(n) ?: return; val old = l.queue(s.id); if (n !in old) return
        val others = old.filter { it.id != lecture }; val at = others.indexOfFirst { it.id == before }.let { if (it < 0) others.size else it }; val new = others.take(at) + n + others.drop(at)
        if (new.map { it.id } != old.map { it.id }) store.commit(arrange(s.id, new, setOf(lecture)))
    }
    suspend fun start(lecture: Id) { if (library[lecture]?.startSet == null) set(lecture, QueueStart(nowMs())) }
    /** Takes lectures out of the queue in which everything is learned, and returns them (QUEUE-9). */
    suspend fun finish(): List<Id> { val b = book(); val done = b.lectures.filter { it.inQueue && b.isLearned(it) }.map { it.id }; store.commit(done.map { nodeDraft(it, QueueIn(false, nowMs(), learned = true)) }); return done }

    // ---- answers

    /** Saves an answer and returns its ID. [score]: of an open one that the user scored alone. */
    suspend fun answer(item: ItemState, outcome: Outcome, given: String = "", score: Int = -1, tookMs: Long = 0): Id {
        val now = nowMs(); val id = newId(); val l = library; val n = l[item.lecture]
        // The first lecture of a queue needs no start by hand, but from its first answer on it has one (TODAY-1).
        val begins = n != null && n.isQueued && n.startSet == null && l.subjectOf(n)?.let { s -> l.lecturesOf(s.id).none { it.startSet != null } && l.queue(s.id).firstOrNull { q -> store.items(q.id).any { i -> !i.isBinned } }?.id == n.id } == true
        store.commit(listOfNotNull(if (begins) nodeDraft(item.lecture, QueueStart(now)) else null, about(item, AnswerAdd(id, now, zone(now), outcome.code, score, given, tookMs)))); return id
    }
    suspend fun grade(item: ItemState, answer: Id, grade: Grade) { store.commit(listOf(about(item, AnswerUpdate(answer, grade)))) }
    /** "Not fair? Change it" (GRADE-7). It counts from the time of the answer (LEARN-6). */
    suspend fun score(item: ItemState, answer: Id, score: Int) { store.commit(listOf(about(item, AnswerUpdate(answer, score = score.coerceIn(0, 10))))) }
    /** The user goes on, and the grade comes later (GRADE-8). */
    suspend fun wait(item: ItemState, answer: Id) { store.commit(listOf(about(item, AnswerUpdate(answer, waits = true)))) }
    private fun about(item: ItemState, c: StudyChange) = Draft(item.lecture, "", item.id, c)

    /** Time that goes past 4:00 belongs to two days. */
    suspend fun time(lecture: Id, fromMs: Long, toMs: Long, deck: Deck) {
        val out = ArrayList<Draft>(); var from = fromMs
        while (from < toMs) { val z = zone(from); val to = minOf(toMs, StudyDay.startMs(StudyDay.of(from, z) + 1, z)); out += nodeDraft(newId(), StudyTime(lecture, from, to, z, deck.ordinal)); from = to }
        if (out.isNotEmpty()) store.commit(out)
    }

    /** What was typed as an open answer and not checked yet. Only on this device (GRADE-12). */
    suspend fun draft(item: Id): String = store.setting("draft:$item").orEmpty()
    suspend fun keepDraft(item: Id, text: String) = store.setSetting("draft:$item", text.ifBlank { null })

    /** Everything in these decks is new again. The result undoes it. */
    suspend fun reset(lecture: Id, decks: Set<Deck>): List<DeckReset> { val all = decks.map { DeckReset(newId(), it.ordinal, nowMs()) }; store.commit(all.map { nodeDraft(lecture, it) }); return all }
    suspend fun undoReset(lecture: Id, resets: List<DeckReset>) { store.commit(resets.map { nodeDraft(lecture, it.copy(undone = true)) }) }

    // ---- questions

    /** To the bin, or back with its answers and pictures (DEL-1). */
    suspend fun delete(item: ItemState) { store.commit(listOf(about(item, ItemBin(true, nowMs())))) }
    suspend fun restore(item: ItemState) { store.commit(listOf(about(item, ItemBin(false, nowMs()))) + lectureBack(item.lecture)) }
    /** What [deleteAll] put into the bin: whole imports, and single questions of imports that have something else too. */
    class Deleted(val lecture: Id, val imports: List<Id>, val items: List<Id>, val count: Int)
    /** Everything of one box goes to the bin, as one step (DEL-3). The other box stays as it is. */
    suspend fun deleteAll(lecture: Id, deck: Deck): Deleted {
        val gone = store.imports().filter { it.isBinned }.mapTo(HashSet()) { it.id }; val all = store.items(lecture).filter { it.made!!.value.import !in gone }; val there = all.filter { !it.isBinned && it.deck == deck }
        val mixed = all.filter { it.deck != deck }.mapTo(HashSet()) { it.made!!.value.import }; val (single, whole) = there.partition { it.made!!.value.import in mixed }
        val d = Deleted(lecture, whole.map { it.made!!.value.import }.distinct(), single.map { it.id }, there.size); if (d.count > 0) bin(d, true); return d
    }
    suspend fun undoDeleteAll(d: Deleted) = bin(d, false)
    private suspend fun bin(d: Deleted, on: Boolean) { val now = nowMs(); store.commit(d.imports.map { Draft(d.lecture, "", it, ImportBin(on, now)) } + d.items.map { Draft(d.lecture, "", it, ItemBin(on, now)) } + if (on) emptyList() else lectureBack(d.lecture)) }
    suspend fun removeImport(id: Id) = importBin(id, true)
    suspend fun restoreImport(id: Id) = importBin(id, false)
    private suspend fun importBin(id: Id, binned: Boolean) { val i = store.imports().firstOrNull { it.id == id } ?: return; store.commit(listOf(Draft(i.lecture, "", id, ImportBin(binned, nowMs()))) + if (binned) emptyList() else lectureBack(i.lecture)) }
    private fun lectureBack(id: Id) = library.all[id]?.let(library::path).orEmpty().filter { it.isBinned }.map { nodeDraft(it.id, Change.Bin(false, nowMs())) }

    // ---- getting questions in

    /** Remembers which key stands for which pages. A key that was given away once is never used for something else (FILE-6). */
    suspend fun remember(lecture: Id, keys: List<SourceKey>) { val known = library.all[lecture]?.keys.orEmpty(); store.commit(keys.filter { it !in known }.map { nodeDraft(lecture, it) }) }

    fun check(lecture: Id, name: String, zip: QuestionZip, chosen: Map<String, Id> = emptyMap()): CheckedImport {
        val l = library; val n = l.all[lecture]!!; val slides = l.children(lecture, NodeType.Pdf); val ai = l.children(lecture, NodeType.AiNote).filter { it.file != null }
        return CheckedImport(lecture, name, zip, QuestionReader.read(zip), SourceMap(n.keys, slides, ai, chosen), slides.isNotEmpty(), ai.isNotEmpty())
    }

    /** Adds everything in one step and returns the ID of the import. Existing questions, answers and progress are never touched (IMP-7). */
    suspend fun add(c: CheckedImport): Id = addAll(listOf(c)).single()
    /** The same for several imports, as one step. */
    suspend fun addAll(all: List<CheckedImport>): List<Id> {
        check(all.all { it.isReady }) { "A file with problems must not be imported" }; val now = nowMs()
        val made = all.map { c ->
            // The pictures are safely on the disk before anything names them.
            val stored = c.pictures.mapValues { (_, p) -> files.add(p.path, p.extension!!) }; val id = newId()
            id to listOf(Draft(c.lecture, "", id, ImportCreate(c.name, now, c.file.items.size))) + c.file.items.mapIndexed { i, x ->
                Draft(c.lecture, "", newId(), ItemCreate(id, x.type, x.topic, x.content, now, i, c.sources(x), stored.filterKeys { it in x.pictures }, x.onlyInNotes))
            }
        }
        store.commit(made.flatMap { it.second }); return made.map { it.first }
    }
}
