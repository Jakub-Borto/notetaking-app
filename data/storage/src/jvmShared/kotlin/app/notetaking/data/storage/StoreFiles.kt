package app.notetaking.data.storage

import app.notetaking.application.newId
import app.notetaking.data.storage.db.NotesDb
import app.notetaking.domain.model.Op
import app.notetaking.domain.model.OpId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What happened to a damaged database, for the error pop-up. */
class Recovery(val cause: String, val backup: String?, val rescued: Int, val keptIn: String)

class OpenedStore(val store: SqlStore, val recovery: Recovery?)

/**
 * The database file with its backups. Opens it, makes copies and brings it back after damage.
 *
 * Layout: `notes.db`, `backups/daily-2026-12-27.db`, `backups/update-<time>-<reason>.db`, `damaged/<time>/`.
 */
class StoreFiles(
    private val folder: File, private val connect: (File) -> Connections,
    private val writing: CoroutineDispatcher, private val reading: CoroutineDispatcher, private val nowMs: () -> Long,
) {
    val database = File(folder, "notes.db")
    private val backups = File(folder, "backups")
    private val damaged = File(folder, "damaged")

    /** Call on a background thread. */
    fun open(): OpenedStore {
        migrationCopy()
        val cause = try { return OpenedStore(newStore(), null) } catch (e: Exception) { if (!e.isDamage()) throw e; e.toString() }
        return recover(cause)
    }

    /** When opening fails, nothing may keep the file open: Windows could not move it away then. */
    private fun newStore(): SqlStore {
        val open = ArrayList<app.cash.sqldelight.db.SqlDriver>(); val c = connect(database)
        val tracked = object : Connections { override fun writer() = c.writer().also(open::add); override fun reader() = c.reader().also(open::add) }
        try { return SqlStore(tracked, writing, reading, nowMs) } catch (e: Throwable) { open.forEach { it.close() }; throw e }
    }

    /** A migration changes the whole file, so there is always a copy from just before it. */
    private fun migrationCopy() {
        if (!database.exists()) return
        val version = try { userVersion(database) } catch (e: Exception) { if (e.isDamage()) return else throw e }
        if (version in 1 until NotesDb.Schema.version) backup("update-${nowMs()}-format$version")
    }

    private fun userVersion(file: File): Long = connect(file).reader().run { try { long("PRAGMA user_version") } finally { close() } }

    /**
     * Keeps the damaged file, continues with the newest good backup and adds every operation that can still be read.
     * The device gets a new ID: its old numbers may already be in OneDrive with other content.
     */
    fun recover(cause: String): OpenedStore {
        val kept = File(damaged, nowMs().toString()).apply { mkdirs() }
        for (end in listOf("", "-wal", "-shm")) File(database.path + end).let { if (it.exists()) Files.move(it.toPath(), File(kept, it.name).toPath(), StandardCopyOption.REPLACE_EXISTING) }
        val backup = allBackups().firstOrNull { it.isGood() }
        if (backup != null) Files.copy(backup.toPath(), database.toPath())
        connect(database).writer().run { try { NotesDb(this).notesQueries.setSetting("device", newId()) } finally { close() } }
        val store = newStore()
        val rescued = rescue(File(kept, "notes.db"), store)
        return OpenedStore(store, Recovery(cause, backup?.name, rescued, kept.name))
    }

    private fun File.isGood() = try { connect(this).reader().run { try { strings("PRAGMA quick_check(1)") == listOf("ok") && long("SELECT count(*) FROM op") >= 0 } finally { close() } } } catch (_: Exception) { false }

    /** Reads the log row by row and skips what is damaged. The log alone is enough to rebuild everything. */
    private fun rescue(from: File, into: SqlStore): Int {
        val driver = try { connect(from).reader() } catch (e: Exception) { return 0 }
        var count = 0
        try {
            val last = try { driver.long("SELECT max(rowid) FROM op") } catch (e: Exception) { return 0 }
            fun read(a: Long, b: Long): List<Op> = driver.executeQuery(null, "SELECT device, seq, time, grp, note, page, target, kind, version, payload FROM op WHERE rowid BETWEEN $a AND $b", { c ->
                val out = ArrayList<Op>()
                while (c.next().value) out += Op(OpId(c.getString(0)!!, c.getLong(1)!!), c.getLong(2)!!, c.getString(3)!!, c.getString(4)!!, c.getString(6)!!, c.getLong(7)!!.toInt(), c.getBytes(9)!!, c.getLong(8)!!.toInt(), c.getString(5)!!)
                app.cash.sqldelight.db.QueryResult.Value(out)
            }, 0).value
            /** Halves a part until only the unreadable rows are left out. */
            fun rescue(a: Long, b: Long) {
                val ops = try { read(a, b).onEach { it.change } } catch (e: Exception) { if (a == b) return; val m = (a + b) / 2; rescue(a, m); rescue(m + 1, b); return }
                count += runBlocking { into.merge(ops) }.ops.size
            }
            var at = 1L
            while (at <= last) { rescue(at, minOf(last, at + 499)); at += 500 }
        } finally { driver.close() }
        return count
    }

    // ---- backups (SAVE-5)

    private fun allBackups() = backups.listFiles { f -> f.name.endsWith(".db") }.orEmpty().sortedByDescending { it.lastModified() }

    /** Once a day. Keeps the last 7. Returns true when a new one was made. */
    suspend fun dailyBackup(store: SqlStore): Boolean {
        val name = "daily-${LocalDate.ofInstant(Instant.ofEpochMilli(nowMs()), ZoneId.systemDefault())}"
        if (File(backups, "$name.db").exists()) return false
        copy(name) { store.copyTo(it.path) }
        allBackups().filter { it.name.startsWith("daily-") }.sortedByDescending { it.name }.drop(7).forEach { it.delete() }
        return true
    }

    /** Before an update. Keeps the last 3. */
    suspend fun updateBackup(store: SqlStore, reason: String) { copy("update-${nowMs()}-$reason") { store.copyTo(it.path) }; trimUpdates() }

    private fun backup(name: String) {
        copy(name) { target -> connect(database).writer0().run { try { execute(null, "VACUUM INTO ?", 1) { bindString(0, target.path) } } finally { close() } } }
        trimUpdates()
    }
    /** Without creating or migrating anything. */
    private fun Connections.writer0() = reader()

    private fun trimUpdates() = allBackups().filter { it.name.startsWith("update-") }.drop(3).forEach { it.delete() }

    private inline fun copy(name: String, make: (File) -> Unit) {
        backups.mkdirs()
        val part = File(backups, "$name.part"); part.delete()
        make(part)
        if (!part.isGood()) { part.delete(); throw java.io.IOException("The backup $name is not readable") }
        Files.move(part.toPath(), File(backups, "$name.db").toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}

/** SQLite says that the file itself is broken. A full disk or a locked file is something else. */
fun Throwable.isDamage(): Boolean = generateSequence(this) { it.cause }.any { e ->
    val m = e.message.orEmpty()
    "SQLITE_CORRUPT" in m || "SQLITE_NOTADB" in m || "malformed" in m || "not a database" in m || e::class.simpleName == "SQLiteDatabaseCorruptException"
}

fun Throwable.isDiskFull(): Boolean = generateSequence(this) { it.cause }.any { e -> val m = e.message.orEmpty(); "SQLITE_FULL" in m || "ENOSPC" in m || "No space left" in m || "not enough space" in m || e::class.simpleName == "SQLiteFullException" }
