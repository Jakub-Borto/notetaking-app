package app.notetaking.testkit

import app.notetaking.application.*
import app.notetaking.domain.merge.Changes
import app.notetaking.domain.merge.MemoryTables
import app.notetaking.domain.model.*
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
    override suspend fun usedFiles() = t.log.values.mapNotNull { o -> when (val c = o.change) { is Change.NodeCreate -> c.file; is Change.ObjectAdd -> c.content.image?.file; else -> null } }.associateBy { it.hash }
    override suspend fun purges() = t.log.values.filter { it.change is Change.Purge }.map { it.id }

    override suspend fun addHistory(note: Id, reason: HistoryPoint.Reason, seen: Seen) { points += HistoryPoint(points.size.toLong(), note, 0, reason, seen) }
    override suspend fun history(note: Id) = points.filter { it.note == note }
    override suspend fun setting(key: String) = settings[key]
    override suspend fun setSetting(key: String, value: String?) { if (value == null) settings.remove(key) else settings[key] = value }
    override suspend fun copyTo(path: String) = throw UnsupportedOperationException()
}
