package app.notetaking.testkit

import app.notetaking.application.*
import app.notetaking.domain.merge.Changes
import app.notetaking.domain.merge.MemoryTables
import app.notetaking.domain.model.*
import app.notetaking.domain.study.PastAnswer
import app.notetaking.domain.study.StudyItem
import app.notetaking.domain.study.StudyPiece
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** The store of a simulated device, for testing everything above the database quickly. Not for several threads at once. */
class MemoryStore(val d: SimDevice) : Store {
    private val t = d.t as MemoryTables
    private val settings = HashMap<String, String>(); private val points = ArrayList<HistoryPoint>()
    override val device get() = d.name
    override val library = MutableStateFlow(Library(t.nodes()))
    override val commits = MutableSharedFlow<Committed>(extraBufferCapacity = 10_000)
    override val seen get() = d.seen
    /** After the simulated user did something. */
    fun changed() { library.value = Library(t.nodes()) }

    override fun prepare(drafts: List<Draft>, group: Id) = d.act(drafts)
    override suspend fun write(ops: List<Op>) { changed() }
    override suspend fun merge(ops: List<Op>): Changes = d.receive(ops).also { changed(); commits.tryEmit(Committed(it, true)) }
    override suspend fun mergeSnapshot(ops: List<Op>, seen: Seen?): Changes = merge(ops).also { seen?.let(t::receivedAll) }

    override suspend fun pages(note: Id) = t.pagesOf(note).filter { it.exists }.sortedWith(PageState.PAGE_ORDER)
    override suspend fun page(id: Id) = t.page(id)
    override suspend fun objects(page: Id) = t.objectsOn(page)
    override suspend fun pageVersion(page: Id) = t.log.values.filter { it.page == page }.maxOfOrNull { it.time } ?: 0
    override suspend fun binnedPages() = t.nodes().flatMap { t.pagesOf(it.id) }.filter { it.isBinned }

    private var sent: app.notetaking.domain.Ranges? = null
    override suspend fun sent() = sent
    override suspend fun setSent(r: app.notetaking.domain.Ranges) { sent = r }
    override suspend fun isVoid(op: Op) = sequenceOf(op.target, op.page, op.note).any { it.isNotEmpty() && t.voided(it)?.contains(op.id) == true }
    override suspend fun former() = emptyList<String>()
    override suspend fun newIdentity() = error("A simulated device was taken for a copy of another one")
    override suspend fun opsOf(device: String, fromSeq: Long, limit: Int) = t.log.values.filter { it.id.device == device && it.id.seq >= fromSeq }.sortedBy { it.id.seq }.take(limit)
    override suspend fun noteOps(note: Id, other: Seen) = t.log.values.filter { it.note == note && it.id !in other }
    override suspend fun noteOpsAt(note: Id, at: Seen) = t.log.values.filter { it.note == note && it.id in at }
    override suspend fun allOps(fromRow: Long, limit: Int): Pair<List<Op>, Long> { val l = t.log.values.drop(fromRow.toInt()).take(limit); return l to fromRow + l.size }
    override suspend fun usedFiles() = t.log.values.mapNotNull { o -> when (val c = o.change) { is Change.NodeCreate -> c.file; is Change.ObjectAdd -> c.content.image?.file; else -> null } }.plus(t.log.values.flatMap { (it.change as? ItemCreate)?.pictures?.values.orEmpty() }).associateBy { it.hash }
    override suspend fun study(): StudyData {
        val gone = t.imports.values.filter { it.isBinned }.map { it.id }.toSet(); val back = t.imports.values.filter { !it.isBinned && it.bin != null }.associate { it.id to it.bin!!.value.atMs }
        return StudyData(
            t.items.values.filter { it.exists }.map { i -> val c = i.made!!.value; StudyItem(i.id, i.lecture, i.deck, c.type, c.topic, c.atMs, maxOf(c.atMs, if (i.isBinned) 0 else i.bin?.value?.atMs ?: 0, back[c.import] ?: 0), !i.isBinned && c.import !in gone, c.place) },
            t.answers.values.filter { it.exists }.sortedWith(compareBy({ it.made!!.value.atMs }, { it.id })).groupBy({ it.item }) { PastAnswer(it.made!!.value.atMs, it.made!!.value.zone, it.outcome, it.isDone) },
            t.times.values.map { StudyPiece(it.lecture, it.fromMs, it.toMs, it.zone, Deck.entries.getOrNull(it.deck)) }, t.goal()?.value?.minutes ?: StudyGoal.DEFAULT,
            t.answers.values.filter { it.exists && it.made!!.value.tookMs > 0 && t.items[it.item]?.exists == true }.groupBy { t.items[it.item]!!.made!!.value.type }.mapValues { (_, l) -> l.size to l.sumOf { minOf(it.made!!.value.tookMs, 300_000) } },
        )
    }
    override suspend fun items(lecture: Id) = t.items.values.filter { it.lecture == lecture && it.exists }.sortedWith(compareBy({ it.made!!.value.atMs }, { it.made!!.value.import }, { it.made!!.value.place }))
    override suspend fun item(id: Id) = t.items[id]?.takeIf { it.exists }
    override suspend fun answers(item: Id) = t.answers.values.filter { it.item == item && it.exists }.sortedBy { it.made!!.value.atMs }
    override suspend fun answersOf(type: Int) = t.answers.values.filter { it.exists && t.items[it.item]?.made?.value?.type == type }.sortedBy { it.made!!.value.atMs }
    override suspend fun imports() = t.imports.values.filter { it.exists }
    override suspend fun binnedItems() = t.items.values.filter { it.exists && it.isBinned }
    override suspend fun purges() = t.log.values.filter { it.change is Change.Purge }.map { it.id }

    override suspend fun addHistory(note: Id, reason: HistoryPoint.Reason, seen: Seen, atMs: Long?) { points += HistoryPoint(points.size.toLong(), note, atMs ?: 0, reason, seen) }
    override suspend fun history(note: Id) = points.filter { it.note == note }
    override suspend fun setting(key: String) = settings[key]
    override suspend fun setSetting(key: String, value: String?) { if (value == null) settings.remove(key) else settings[key] = value }
    override suspend fun copyTo(path: String) = throw UnsupportedOperationException()
}
