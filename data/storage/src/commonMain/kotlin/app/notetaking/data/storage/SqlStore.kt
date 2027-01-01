package app.notetaking.data.storage

import app.cash.sqldelight.db.SqlDriver
import app.notetaking.application.*
import app.notetaking.data.storage.db.NotesDb
import app.notetaking.domain.Ranges
import app.notetaking.domain.merge.Changes
import app.notetaking.domain.merge.Moved
import app.notetaking.domain.merge.Reducer
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Outcome
import app.notetaking.domain.study.PastAnswer
import app.notetaking.domain.study.StudyItem
import app.notetaking.domain.study.StudyPiece
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** Opens connections to one database file. */
interface Connections {
    /** For the one writer thread. Creates or migrates the database when needed. */
    fun writer(): SqlDriver
    /** For reading while something is being written. Belongs to one thread. */
    fun reader(): SqlDriver
    /** The format of a file that exists. Nothing is changed. */
    fun version(): Long
    /** The file as it is, also in an older format. Never creates or migrates anything. Close it after use. */
    fun untouched(): SqlDriver
}

/**
 * The only code that writes notes to the disk. Every action is one transaction that adds to the log and updates the
 * current state. It returns after the commit, which waits until the disk has everything (`synchronous=FULL`).
 *
 * [writing] and [reading] must each be a single thread.
 */
class SqlStore(connections: Connections, private val writing: CoroutineDispatcher, private val reading: CoroutineDispatcher, private val nowMs: () -> Long, deviceName: () -> String = ::newId) : Store {
    private val driver = connections.writer()
    private val db = NotesDb(driver)
    private val readDriver = connections.reader()
    private val reads = NotesDb(readDriver).notesQueries
    private val tables = SqlTables(db)

    @kotlin.concurrent.Volatile override var device: String = db.notesQueries.setting(DEVICE).executeAsOneOrNull() ?: deviceName().also { db.notesQueries.setSetting(DEVICE, it) }; private set
    private var reducer = Reducer(tables, device, nowMs, formerNames())
    private fun formerNames() = db.notesQueries.setting(FORMER).executeAsOneOrNull()?.split(',').orEmpty().toSet()
    private var maker: OpMaker
    private val clock: HybridClock
    /** Changes can still be on their way to the disk with an ID that this device has given up. */
    private var moved = emptyList<Moved>()
    private val lock = Any()

    init {
        // Operations that an older version of the app received and could not understand yet. It only looks at what is new since the last start.
        val known = Change.LATER.sorted().joinToString(","); val end = driver.long("SELECT coalesce(max(rowid), 0) FROM op"); val before = db.notesQueries.setting(CAUGHT_UP).executeAsOneOrNull(); val now = "$known:$end"
        if (before != now) db.transaction {
            val from = before?.takeIf { it.substringBefore(':') == known }?.substringAfter(':')?.toLong() ?: 0L
            reducer.catchUp(db.notesQueries.laterOps(from, Change.LATER.map { it.toLong() }).executeAsList().map { it.toOp() }); tables.finish()
            db.notesQueries.setSetting(CAUGHT_UP, now)
        }
    }

    override val library = MutableStateFlow(Library(tables.nodes()))
    override val commits = MutableSharedFlow<Committed>(extraBufferCapacity = 1024)
    override var seen: Seen = tables.seen(); private set

    init {
        // Numbers that were given to changes which never reached the disk will not be used again. Without this they would look like something still to come.
        seen.devices[device]?.let { r -> if (r.count > 1 || !r.isEmpty && r.ends[0] != 1L) { db.transaction { tables.receivedAll(Seen(mapOf(device to Ranges(longArrayOf(1, r.ends.last()))))); tables.finish() }; seen = tables.seen() } }
        clock = HybridClock(nowMs, driver.long("SELECT coalesce(max(time), 0) FROM op"))
        maker = OpMaker(device, clock, (seen.devices[device]?.ends?.lastOrNull() ?: 0L) + 1)
    }

    override fun prepare(drafts: List<Draft>, group: Id) = synchronized(lock) { maker.make(drafts, group) }

    override suspend fun write(ops: List<Op>) { withContext(writing) { apply(ops, false) } }

    override suspend fun merge(ops: List<Op>): Changes = withContext(writing) {
        // Someone else has made changes with this device's name: these notes are an old copy.
        if (ops.any { it.id.device == device && it.id !in seen }) giveNewIdentity()
        synchronized(lock) { maker.saw(ops) }; apply(ops, true)
    }

    // ---- who this device is

    override suspend fun sent() = withContext(reading) { reads.setting(SENT).executeAsOneOrNull()?.let(::ranges) }
    override suspend fun setSent(r: Ranges) { withContext(writing) { db.notesQueries.setSetting(SENT, r.ends.joinToString(",")) } }
    private fun ranges(s: String) = Ranges(if (s.isEmpty()) LongArray(0) else s.split(',').map { it.toLong() }.toLongArray())
    override suspend fun former() = withContext(reading) { reads.setting(FORMER).executeAsOneOrNull()?.split(',').orEmpty() }
    override suspend fun isVoid(op: Op) = withContext(writing) { sequenceOf(op.target, op.page, op.note).any { it.isNotEmpty() && tables.voided(it)?.contains(op.id) == true } }
    override suspend fun newIdentity() { withContext(writing) { giveNewIdentity() } }

    /** The folder was moved or copied. If it was copied, the other one may give the next numbers to other changes. */
    internal suspend fun checkPlace(place: String) { withContext(writing) {
        val before = db.notesQueries.setting(PLACE).executeAsOneOrNull(); if (before == place) return@withContext
        if (before != null) giveNewIdentity()
        db.notesQueries.setSetting(PLACE, place)
    } }

    /** On the writer thread. */
    private fun giveNewIdentity() {
        val old = device; val new = newId(); val own = seen.devices[old] ?: Ranges.EMPTY
        // Unknown means not sent. To call something sent that was not would leave it under a name that another copy uses for something else.
        val m = Moved(old, db.notesQueries.setting(SENT).executeAsOneOrNull()?.let(::ranges) ?: Ranges.EMPTY, new)
        val next = Reducer(tables, new, nowMs, formerNames() + old)
        try { db.transaction {
            // The new name continues with the numbers of the old one, so nothing that is on its way needs another number.
            tables.move(m, Ranges(longArrayOf(1, maxOf(1, own.ends.lastOrNull() ?: 0)))) { next.rebuild(it) }
            tables.finish(); db.notesQueries.setSetting(DEVICE, new); db.notesQueries.deleteSetting(SENT)
            db.notesQueries.setSetting(FORMER, (db.notesQueries.setting(FORMER).executeAsOneOrNull()?.split(',').orEmpty() + old).joinToString(","))
        } } catch (e: Throwable) { tables.reload(); throw e }
        synchronized(lock) { moved = moved + m; reducer = next; device = new; maker = OpMaker(new, clock, maxOf(maker.nextSeq, 2)) }
        seen = tables.seen(); library.value = Library(tables.nodes())
    }

    /** For tests: every write fails, like on a broken disk. */
    @kotlin.concurrent.Volatile var breakWrites = false

    /** On the writer thread. */
    private fun apply(given: List<Op>, fromOther: Boolean): Changes {
        val ops = if (fromOther || moved.isEmpty()) given else given.map { o -> moved.fold(o) { x, m -> m.op(x) } }
        if (breakWrites) throw IllegalStateException("disk I/O error (test)")
        val changes = try {
            db.transactionWithResult<Changes> {
                val c = reducer.apply(ops)
                // Never say "Saved" about a change whose number was taken already.
                check(fromOther || c.ops.size == ops.size) { "${ops.size - c.ops.size} of ${ops.size} changes were not written, because their numbers exist already" }
                for (r in c.revivals) { val again = reducer.apply(prepare(r.drafts, newId())); c.ops += again.ops; c.nodes += again.nodes; c.pages += again.pages; c.objects += again.objects }
                tables.finish()
                c
            }
        } catch (e: Throwable) { tables.reload(); throw e }
        // Only now, after the commit, may anyone hear about it.
        seen = tables.seen()
        if (changes.ops.any { it.change is Change.Purge }) files = null else files?.let { f -> changes.ops.forEach { f.note(it.change) } }
        if (changes.nodes.isNotEmpty()) library.value = Library(tables.nodes())
        commits.tryEmit(Committed(changes, fromOther))
        return changes
    }

    override suspend fun pages(note: Id) = withContext(reading) { reads.pagesOf(note).executeAsList().map(SqlTables::pageOf).filter { it.exists }.sortedWith(PageState.PAGE_ORDER) }
    override suspend fun page(id: Id) = withContext(reading) { reads.page(id).executeAsOneOrNull()?.let(SqlTables::pageOf)?.takeIf { it.exists } }
    /** Deleted ones too: undo can bring them back. */
    override suspend fun objects(page: Id) = withContext(reading) { reads.objectsOn(page) { state, payload -> SqlTables.objectOf(state, payload) }.executeAsList() }

    override suspend fun pageVersion(page: Id) = withContext(reading) { reads.pageVersion(page).executeAsOneOrNull()?.max ?: 0L }
    override suspend fun binnedPages() = withContext(reading) { reads.binnedPages().executeAsList().map(SqlTables::pageOf).filter { it.bin?.value?.quiet != true || reads.shownCount(it.id).executeAsOne() > 0 } }

    override suspend fun opsOf(device: String, fromSeq: Long, limit: Int) = withContext(reading) { reads.opsOfDevice(device, fromSeq, limit.toLong()).executeAsList().map { it.toOp() } }
    override suspend fun noteOps(note: Id, other: Seen) = withContext(reading) { reads.opsOfNote(note).executeAsList().map { it.toOp() }.filter { it.id !in other } }
    override suspend fun noteOpsAt(note: Id, at: Seen) = withContext(reading) { reads.opsOfNote(note).executeAsList().map { it.toOp() }.filter { it.id in at } }

    override suspend fun addHistory(note: Id, reason: HistoryPoint.Reason, seen: Seen, atMs: Long?) { withContext(writing) { db.notesQueries.addHistory(note, atMs ?: nowMs(), reason.name, proto.encodeToByteArray(Seen.serializer(), seen)) } }
    override suspend fun history(note: Id) = withContext(reading) { reads.historyOf(note).executeAsList().map { HistoryPoint(it.id, it.note, it.at, HistoryPoint.Reason.valueOf(it.reason), proto.decodeFromByteArray(Seen.serializer(), it.seen)) } }

    override suspend fun setting(key: String) = withContext(reading) { reads.setting(key).executeAsOneOrNull() }
    override suspend fun setSetting(key: String, value: String?) { withContext(writing) { if (value == null) db.notesQueries.deleteSetting(key) else db.notesQueries.setSetting(key, value) } }

    override suspend fun copyTo(path: String) { withContext(writing) { driver.execute(null, "VACUUM INTO ?", 1) { bindString(0, path) } } }

    override suspend fun allOps(fromRow: Long, limit: Int): Pair<List<Op>, Long> = withContext(reading) {
        var last = -1L
        val ops = readDriver.executeQuery(null, "SELECT rowid, device, seq, time, grp, note, page, target, kind, version, payload FROM op WHERE rowid > $fromRow ORDER BY rowid LIMIT $limit", { c ->
            val out = ArrayList<Op>()
            while (c.next().value) { last = c.getLong(0)!!; out += Op(OpId(c.getString(1)!!, c.getLong(2)!!), c.getLong(3)!!, c.getString(4)!!, c.getString(5)!!, c.getString(7)!!, c.getLong(8)!!.toInt(), c.getBytes(10)!!, c.getLong(9)!!.toInt(), c.getString(6)!!) }
            app.cash.sqldelight.db.QueryResult.Value(out)
        }, 0).value
        ops to last
    }

    override suspend fun mergeSnapshot(ops: List<Op>, seen: Seen?): Changes = withContext(writing) {
        synchronized(lock) { maker.saw(ops) }
        val c = apply(ops, true)
        if (seen != null) { db.transaction { tables.receivedAll(seen); tables.finish() }; this@SqlStore.seen = tables.seen() }
        c
    }

    /** Kept up to date after the first question, because decoding every stroke takes a while. */
    private var files: HashMap<String, FileRef>? = null
    private fun HashMap<String, FileRef>.note(c: Change?) { when (c) { is Change.NodeCreate -> { c.file?.let { put(it.hash, it) }; c.objects.forEach { o -> o.image?.let { put(it.file.hash, it.file) } } }; is Change.ObjectAdd -> c.content.image?.let { put(it.file.hash, it.file) }; is ItemCreate -> c.pictures.values.forEach { put(it.hash, it) }; else -> {} } }
    override suspend fun usedFiles(): Map<String, FileRef> = withContext(writing) {
        (files ?: HashMap<String, FileRef>().also { m -> for (r in db.notesQueries.fileOps().executeAsList()) m.note(Change.decode(r.kind.toInt(), r.payload)); files = m }).toMap()
    }

    // ---- Study

    override suspend fun study(): StudyData = withContext(reading) {
        val batches = reads.batches().executeAsList().map(SqlTables::importOf)
        val gone = batches.filter { it.isBinned }.mapTo(HashSet()) { it.id }; val back = batches.filter { !it.isBinned && it.bin != null }.associate { it.id to it.bin!!.value.atMs }
        val items = reads.itemRows { id, lecture, batch, type, topic, place, made, binned, at -> StudyItem(id, lecture, Deck.of(type.toInt()), type.toInt(), topic, made, maxOf(made, if (binned) 0 else at, back[batch] ?: 0), !binned && batch !in gone, place.toInt()) }.executeAsList()
        val answers = HashMap<Id, ArrayList<PastAnswer>>(); val outcomes = Outcome.entries.associateBy { it.code }
        reads.answerRows { item, at, zone, outcome, done -> answers.getOrPut(item) { ArrayList(4) } += PastAnswer(at, zone.toInt(), outcomes.getValue(outcome.toInt()), done) }.executeAsList()
        StudyData(items, answers, reads.times { lecture, from, to, zone, deck -> StudyPiece(lecture, from, to, zone.toInt(), Deck.entries.getOrNull(deck.toInt())) }.executeAsList(), reads.goal().executeAsOneOrNull()?.let(SqlTables::goalOf)?.value?.minutes ?: StudyGoal.DEFAULT,
            reads.speeds().executeAsList().associate { it.type.toInt() to (it.n.toInt() to (it.ms?.toLong() ?: 0L)) })
    }
    override suspend fun items(lecture: Id) = withContext(reading) { reads.itemsOfLecture(lecture).executeAsList().map(SqlTables::itemOf) }
    override suspend fun item(id: Id) = withContext(reading) { reads.item(id).executeAsOneOrNull()?.let(SqlTables::itemOf)?.takeIf { it.exists } }
    override suspend fun answers(item: Id) = withContext(reading) { reads.answersOfItem(item).executeAsList().map(SqlTables::answerOf) }
    override suspend fun answersOf(type: Int) = withContext(reading) { reads.answersOfType(type.toLong()).executeAsList().map(SqlTables::answerOf) }
    override suspend fun imports() = withContext(reading) { reads.batches().executeAsList().map(SqlTables::importOf).filter { it.exists } }
    override suspend fun binnedItems() = withContext(reading) { reads.binnedItems().executeAsList().map(SqlTables::itemOf) }

    override suspend fun purges() = withContext(reading) { reads.purges { d, s -> OpId(d, s) }.executeAsList() }

    /** A quick look at the structure of the file. Returns what is wrong, or null. */
    suspend fun findDamage(): String? = withContext(reading) {
        val lines = readDriver.strings("PRAGMA quick_check(20)")
        if (lines == listOf("ok")) null else lines.joinToString("\n")
    }

    /** For tests: the file cannot get larger than this many pages, like on a full disk. */
    internal suspend fun limitSize(pages: Int) { withContext(writing) { driver.strings("PRAGMA max_page_count = $pages") } }

    fun close() { readDriver.close(); driver.close() }

    companion object { internal const val DEVICE = "device"; internal const val SENT = "sent"; internal const val FORMER = "former"; private const val CAUGHT_UP = "caught-up"; private const val PLACE = "place" }
}

internal fun SqlDriver.strings(sql: String): List<String> = executeQuery(null, sql, { c ->
    val out = ArrayList<String>(); while (c.next().value) out += c.getString(0) ?: ""; app.cash.sqldelight.db.QueryResult.Value(out)
}, 0).value

internal fun SqlDriver.long(sql: String): Long = executeQuery(null, sql, { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getLong(0) ?: 0 else 0) }, 0).value
