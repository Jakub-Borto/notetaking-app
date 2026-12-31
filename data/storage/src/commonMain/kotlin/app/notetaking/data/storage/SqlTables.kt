package app.notetaking.data.storage

import app.notetaking.data.storage.db.NotesDb
import app.notetaking.data.storage.db.Op as OpRow
import app.notetaking.domain.Ranges
import app.notetaking.domain.merge.Moved
import app.notetaking.domain.merge.Tables
import app.notetaking.domain.model.*
import kotlinx.serialization.protobuf.ProtoBuf

internal val proto = ProtoBuf { encodeDefaults = false }

internal fun OpRow.toOp() = Op(OpId(device, seq), time, grp, note, target, kind.toInt(), payload, version.toInt(), page)

/** The tables of the database as the domain sees them. Belongs to the writer thread, inside one transaction. */
internal class SqlTables(private val db: NotesDb) : Tables {
    private val q = db.notesQueries
    private val received = HashMap<String, Ranges>()
    private val void = HashMap<Id, Seen>()
    private val changedDevices = HashSet<String>()

    init { reload() }

    /** After a failed transaction the memory must follow the database again. */
    fun reload() {
        received.clear(); void.clear(); changedDevices.clear()
        for (r in q.received().executeAsList()) received[r.device] = proto.decodeFromByteArray(Ranges.serializer(), r.ranges)
        for (r in q.voided().executeAsList()) void[r.target] = proto.decodeFromByteArray(Seen.serializer(), r.seen)
    }

    /** Call at the end of the transaction. */
    fun finish() { for (d in changedDevices) q.setReceived(d, proto.encodeToByteArray(Ranges.serializer(), received.getValue(d))); changedDevices.clear() }

    fun seen() = Seen(HashMap(received))
    fun receivedAll(s: Seen) { for ((d, r) in s.devices) { received[d] = (received[d] ?: Ranges.EMPTY).union(r); changedDevices += d } }

    override fun insert(op: Op): Boolean {
        val known = received[op.id.device] ?: Ranges.EMPTY
        if (op.id.seq in known) return false
        q.insertOp(op.id.device, op.id.seq, op.time, op.group, op.note, op.page, op.target, op.kind.toLong(), op.version.toLong(), op.payload)
        received[op.id.device] = known.plus(op.id.seq, op.id.seq); changedDevices += op.id.device
        return true
    }

    override fun node(id: Id) = q.node(id).executeAsOneOrNull()?.let { proto.decodeFromByteArray(NodeState.serializer(), it) }
    override fun page(id: Id) = q.page(id).executeAsOneOrNull()?.let(::pageOf)
    override fun obj(id: Id) = q.oneObject(id) { state, payload -> objectOf(state, payload) }.executeAsOneOrNull()
    override fun put(s: NodeState) { q.setNode(s.id, proto.encodeToByteArray(NodeState.serializer(), s)) }
    override fun put(s: PageState) { q.setPage(s.id, s.note, s.exists && s.isBinned, proto.encodeToByteArray(PageState.serializer(), s)) }
    override fun put(s: ObjectState) { q.setObject(s.id, s.page, s.isShown, s.added?.op?.device, s.added?.op?.seq, proto.encodeToByteArray(ObjectState.serializer(), s)) }
    override fun item(id: Id) = q.item(id).executeAsOneOrNull()?.let(::itemOf)
    override fun import(id: Id) = q.batch(id).executeAsOneOrNull()?.let(::importOf)
    override fun answer(id: Id) = q.answer(id).executeAsOneOrNull()?.let(::answerOf)
    // Type 0: only something about it has arrived, the question itself not yet.
    override fun put(s: ItemState) { val c = s.made?.value; q.setItem(s.id, s.lecture, c?.import.orEmpty(), (c?.type ?: 0).toLong(), c?.topic.orEmpty(), (c?.place ?: 0).toLong(), c?.atMs ?: 0, s.isBinned, s.bin?.value?.atMs ?: 0, proto.encodeToByteArray(ItemState.serializer(), s)) }
    override fun put(s: ImportState) { q.setBatch(s.id, s.lecture, s.isBinned, s.bin?.value?.atMs ?: 0, proto.encodeToByteArray(ImportState.serializer(), s)) }
    override fun put(s: AnswerState) { val c = s.made?.value; q.setAnswer(s.id, s.item, s.lecture, c?.atMs ?: 0, (c?.zone ?: 0).toLong(), if (c == null) -1 else s.outcome.code.toLong(), c != null && s.isDone, c?.tookMs ?: 0, proto.encodeToByteArray(AnswerState.serializer(), s)) }
    override fun putTime(id: Id, t: StudyTime) { q.setTime(id, t.lecture, t.fromMs, t.toMs, t.zone.toLong(), t.deck.toLong()) }
    override fun goal() = q.goal().executeAsOneOrNull()?.let(::goalOf)
    override fun put(goal: Latest<StudyGoal>) { q.setGoal(StudyGoal.TARGET, proto.encodeToByteArray(GOAL, goal)) }
    override fun nodes() = q.nodes().executeAsList().map { proto.decodeFromByteArray(NodeState.serializer(), it) }
    override fun pagesOf(note: Id) = q.pagesOf(note).executeAsList().map(::pageOf)
    override fun objectsOn(page: Id) = q.objectsOn(page) { state, payload -> objectOf(state, payload) }.executeAsList()
    override fun treeOps() = q.treeOps().executeAsList().map { it.toOp() }
    override fun voided(target: Id) = void[target]
    override fun putVoided(target: Id, seen: Seen) { void[target] = seen; q.setVoided(target, proto.encodeToByteArray(Seen.serializer(), seen)) }
    override fun opsIn(target: Id) = q.opsIn(target).executeAsList().map { it.toOp() }.filter { it.change !is Change.Purge }

    override fun drop(target: Id, ops: List<Op>) {
        for (o in ops) q.deleteOp(o.id.device, o.id.seq)
        if (target.isEmpty()) return
        // Also pages that are only known from what is on them, because they have not arrived yet.
        for (p in (q.pagesOf(target).executeAsList().map(::pageOf).map { it.id } + target + ops.map { it.page }.filter { it.isNotEmpty() }).toSet()) { q.deleteObjects(p); q.deletePage(p) }
        q.deleteNode(target); q.deleteHistory(target); q.deleteItems(target); q.deleteBatches(target); q.deleteAnswers(target)
    }

    /** Gives the operations of one device to another name, as [m] says, and builds what they had changed again. */
    fun move(m: Moved, now: Ranges, rebuild: (List<Op>) -> Unit) {
        val targets = LinkedHashSet<Id>(); var at = 1L
        while (true) {
            val rows = q.opsOfDevice(m.from, at, 1000).executeAsList(); if (rows.isEmpty()) break; at = rows.last().seq + 1
            for (o in rows.map { it.toOp() }) if (o.id.seq in m.numbers) {
                val n = m.op(o); q.deleteOp(o.id.device, o.id.seq); q.insertOp(n.id.device, n.id.seq, n.time, n.group, n.note, n.page, n.target, n.kind.toLong(), n.version.toLong(), n.payload)
                targets += n.target; if (n.change is Change.Purge) void[n.target]?.let { putVoided(n.target, m.seen(it)) }
            }
        }
        val old = received[m.from] ?: Ranges.EMPTY; received[m.from] = old.minus(m.numbers); received[m.to] = now; changedDevices += m.from; changedDevices += m.to
        for (h in q.allHistory().executeAsList()) { val s = proto.decodeFromByteArray(Seen.serializer(), h.seen); val n = m.seen(s); if (n !== s) q.setHistory(proto.encodeToByteArray(Seen.serializer(), n), h.id) }
        val times = targets.associateWith { node(it)?.changed ?: 0 }
        val again = targets.flatMap { t -> q.opsOnTarget(t).executeAsList().map { it.toOp() }.filter { it.change !is Change.Purge } }
        for (t in targets) { q.deleteNode(t); q.deletePage(t); q.deleteObject(t); q.deleteItem(t); q.deleteBatch(t); q.deleteAnswersOf(t); q.deleteGoal(t) }
        rebuild(again)
        // "Recent notes" also counts what happened inside.
        for ((id, time) in times) node(id)?.let { if (time > it.changed) put(it.copy(changed = time)) }
    }

    companion object {
        fun itemOf(b: ByteArray) = proto.decodeFromByteArray(ItemState.serializer(), b)
        fun importOf(b: ByteArray) = proto.decodeFromByteArray(ImportState.serializer(), b)
        fun answerOf(b: ByteArray) = proto.decodeFromByteArray(AnswerState.serializer(), b)
        private val GOAL = Latest.serializer(StudyGoal.serializer())
        fun goalOf(b: ByteArray) = proto.decodeFromByteArray(GOAL, b)
        fun pageOf(state: ByteArray) = proto.decodeFromByteArray(PageState.serializer(), state)
        fun objectOf(state: ByteArray, payload: ByteArray?): ObjectState {
            val s = proto.decodeFromByteArray(ObjectState.serializer(), state)
            return if (payload == null) s else s.copy(content = proto.decodeFromByteArray(Change.ObjectAdd.serializer(), payload).content)
        }
    }
}
