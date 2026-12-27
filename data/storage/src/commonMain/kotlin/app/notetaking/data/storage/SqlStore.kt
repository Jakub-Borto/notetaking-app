package app.notetaking.data.storage

import app.cash.sqldelight.db.SqlDriver
import app.notetaking.application.*
import app.notetaking.data.storage.db.NotesDb
import app.notetaking.domain.merge.Changes
import app.notetaking.domain.merge.Reducer
import app.notetaking.domain.model.*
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

    override val device: String = db.notesQueries.setting(DEVICE).executeAsOneOrNull() ?: deviceName().also { db.notesQueries.setSetting(DEVICE, it) }
    private val reducer = Reducer(tables, device, nowMs)
    private val maker: OpMaker
    private val lock = Any()

    override val library = MutableStateFlow(Library(tables.nodes()))
    override val commits = MutableSharedFlow<Committed>(extraBufferCapacity = 1024)
    override var seen: Seen = tables.seen(); private set

    init {
        val clock = HybridClock(nowMs, driver.long("SELECT coalesce(max(time), 0) FROM op"))
        maker = OpMaker(device, clock, (seen.devices[device]?.ends?.lastOrNull() ?: 0L) + 1)
    }

    override fun prepare(drafts: List<Draft>, group: Id) = synchronized(lock) { maker.make(drafts, group) }

    override suspend fun write(ops: List<Op>) { withContext(writing) { apply(ops, false) } }

    override suspend fun merge(ops: List<Op>): Changes = withContext(writing) { synchronized(lock) { maker.saw(ops) }; apply(ops, true) }

    /** For tests: every write fails, like on a broken disk. */
    @kotlin.concurrent.Volatile var breakWrites = false

    /** On the writer thread. */
    private fun apply(ops: List<Op>, fromOther: Boolean): Changes {
        if (breakWrites) throw IllegalStateException("disk I/O error (test)")
        val changes = try {
            db.transactionWithResult<Changes> {
                val c = reducer.apply(ops)
                for (r in c.revivals) { val again = reducer.apply(prepare(r.drafts, newId())); c.ops += again.ops; c.nodes += again.nodes; c.pages += again.pages; c.objects += again.objects }
                tables.finish()
                c
            }
        } catch (e: Throwable) { tables.reload(); throw e }
        // Only now, after the commit, may anyone hear about it.
        seen = tables.seen()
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

    override suspend fun ownOps(fromSeq: Long, limit: Int) = withContext(reading) { reads.opsOfDevice(device, fromSeq, limit.toLong()).executeAsList().map { it.toOp() } }
    override suspend fun noteOps(note: Id, other: Seen) = withContext(reading) { reads.opsOfNote(note).executeAsList().map { it.toOp() }.filter { it.id !in other } }
    override suspend fun noteOpsAt(note: Id, at: Seen) = withContext(reading) { reads.opsOfNote(note).executeAsList().map { it.toOp() }.filter { it.id in at } }

    override suspend fun addHistory(note: Id, reason: HistoryPoint.Reason, seen: Seen) { withContext(writing) { db.notesQueries.addHistory(note, nowMs(), reason.name, proto.encodeToByteArray(Seen.serializer(), seen)) } }
    override suspend fun history(note: Id) = withContext(reading) { reads.historyOf(note).executeAsList().map { HistoryPoint(it.id, it.note, it.at, HistoryPoint.Reason.valueOf(it.reason), proto.decodeFromByteArray(Seen.serializer(), it.seen)) } }

    override suspend fun setting(key: String) = withContext(reading) { reads.setting(key).executeAsOneOrNull() }
    override suspend fun setSetting(key: String, value: String?) { withContext(writing) { if (value == null) db.notesQueries.deleteSetting(key) else db.notesQueries.setSetting(key, value) } }

    override suspend fun copyTo(path: String) { withContext(writing) { driver.execute(null, "VACUUM INTO ?", 1) { bindString(0, path) } } }

    override suspend fun mergeCopy(path: String): Changes = withContext(writing) { throw UnsupportedOperationException("Not built yet: $path") }

    /** A quick look at the structure of the file. Returns what is wrong, or null. */
    suspend fun findDamage(): String? = withContext(reading) {
        val lines = readDriver.strings("PRAGMA quick_check(20)")
        if (lines == listOf("ok")) null else lines.joinToString("\n")
    }

    /** For tests: the file cannot get larger than this many pages, like on a full disk. */
    internal suspend fun limitSize(pages: Int) { withContext(writing) { driver.strings("PRAGMA max_page_count = $pages") } }

    fun close() { readDriver.close(); driver.close() }

    companion object { private const val DEVICE = "device" }
}

internal fun SqlDriver.strings(sql: String): List<String> = executeQuery(null, sql, { c ->
    val out = ArrayList<String>(); while (c.next().value) out += c.getString(0) ?: ""; app.cash.sqldelight.db.QueryResult.Value(out)
}, 0).value

internal fun SqlDriver.long(sql: String): Long = executeQuery(null, sql, { c -> app.cash.sqldelight.db.QueryResult.Value(if (c.next().value) c.getLong(0) ?: 0 else 0) }, 0).value
