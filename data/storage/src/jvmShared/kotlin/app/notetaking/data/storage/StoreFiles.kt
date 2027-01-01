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
    /** Its content says what is wrong with the database. The next start repairs it. */
    private val broken = File(folder, "repair.txt")

    /** An empty store that exists only for a moment, for looking into a backup from OneDrive. */
    suspend fun temporary(use: suspend (app.notetaking.application.Store) -> Unit) {
        val place = File(folder, "looking").apply { deleteRecursively() }; val s = StoreFiles(place, connect, writing, reading, nowMs).open().store
        try { use(s) } finally { s.close(); place.deleteRecursively() }
    }

    /** Call on a background thread. */
    fun open(): OpenedStore {
        // Found by the check while the app was running.
        if (broken.exists() && database.exists()) { val why = broken.readText(); return recover(why).also { broken.delete() } }
        migrationCopy()
        val cause = try { return OpenedStore(newStore(), null) } catch (e: Exception) { if (!e.isDamage()) throw e; e.toString() }
        return recover(cause)
    }

    /** Where the notes are, without the letter of the drive, which changes with a USB stick. */
    private val place = database.absolutePath.substringAfter(':').lowercase()

    /** When opening fails, nothing may keep the file open: Windows could not move it away then. */
    private fun newStore(): SqlStore {
        val open = ArrayList<app.cash.sqldelight.db.SqlDriver>(); val c = connect(database)
        val tracked = object : Connections by c { override fun writer() = c.writer().also(open::add); override fun reader() = c.reader().also(open::add) }
        try { return SqlStore(tracked, writing, reading, nowMs).also { s -> runBlocking { s.checkPlace(place) } } } catch (e: Throwable) { open.forEach { it.close() }; throw e }
    }

    /** Looks for damage in the background. When there is some, the next start repairs it. Returns what is wrong, or null. */
    suspend fun check(store: SqlStore): String? = (try { store.findDamage() } catch (e: Exception) { if (!e.isDamage()) throw e; e.toString() })?.also { broken.writeText(it) }

    /** A migration changes the whole file, so there is always a copy from just before it. */
    private fun migrationCopy() {
        if (!database.exists()) return
        val version = try { userVersion(database) } catch (e: Exception) { if (e.isDamage()) return else throw e }
        if (version in 1 until NotesDb.Schema.version) backup("update-${nowMs()}-format$version")
    }

    /**
     * After a new version has changed the format of the database but did not start: the backup from just before it.
     * Nothing can be lost, because nobody could write with the new version.
     */
    fun undoMigration() {
        if (!database.exists() || userVersion(database) <= NotesDb.Schema.version) return
        val copy = backups.listFiles { f -> f.name.startsWith("update-") && f.name.endsWith(".db") }.orEmpty().sortedDescending().firstOrNull { userVersion(it) <= NotesDb.Schema.version } ?: return
        for (end in listOf("-wal", "-shm")) File(database.path + end).delete()
        val part = File(folder, "notes.part"); copy.copyTo(part, true); java.nio.file.Files.move(part.toPath(), database.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    private fun userVersion(file: File): Long = connect(file).version()

    /**
     * Keeps the damaged file, continues with the newest good backup and adds every operation that can still be read.
     * The device gets a new ID: its old numbers may already be in OneDrive with other content.
     */
    fun recover(cause: String): OpenedStore {
        val kept = File(damaged, nowMs().toString()).apply { mkdirs() }
        for (end in listOf("", "-wal", "-shm")) File(database.path + end).let { if (it.exists()) Files.move(it.toPath(), File(kept, it.name).toPath(), StandardCopyOption.REPLACE_EXISTING) }
        val backup = allBackups().firstOrNull { it.isGood() }
        if (backup != null) Files.copy(backup.toPath(), database.toPath())
        connect(database).writer().run { try { NotesDb(this).notesQueries.run {
            // What was made under the old name and is not in OneDrive yet is still sent.
            setting(SqlStore.DEVICE).executeAsOneOrNull()?.let { old -> setSetting(SqlStore.FORMER, (setting(SqlStore.FORMER).executeAsOneOrNull()?.split(',').orEmpty() + old).joinToString(",")) }
            setSetting(SqlStore.DEVICE, newId()); deleteSetting(SqlStore.SENT)
        } } finally { close() } }
        val store = newStore()
        val rescued = rescue(File(kept, "notes.db"), store)
        return OpenedStore(store, Recovery(cause, backup?.name, rescued, kept.name))
    }

    private fun File.isGood() = try { connect(this).untouched().run { try { strings("PRAGMA quick_check(1)") == listOf("ok") && long("SELECT count(*) FROM op") >= 0 } finally { close() } } } catch (_: Exception) { false }

    /** Reads the log row by row and skips what is damaged. The log alone is enough to rebuild everything. */
    private fun rescue(from: File, into: SqlStore): Int {
        val driver = try { connect(from).untouched() } catch (e: Exception) { return 0 }
        var count = 0
        try {
            val last = try { driver.long("SELECT max(rowid) FROM op") } catch (e: Exception) { return 0 }
            fun read(a: Long, b: Long): Map<Long, Op> = driver.executeQuery(null, "SELECT rowid, device, seq, time, grp, note, page, target, kind, version, payload FROM op WHERE rowid BETWEEN $a AND $b", { c ->
                val out = HashMap<Long, Op>()
                while (c.next().value) out[c.getLong(0)!!] = Op(OpId(c.getString(1)!!, c.getLong(2)!!), c.getLong(3)!!, c.getString(4)!!, c.getString(5)!!, c.getString(7)!!, c.getLong(8)!!.toInt(), c.getBytes(10)!!, c.getLong(9)!!.toInt(), c.getString(6)!!).also { it.change }
                app.cash.sqldelight.db.QueryResult.Value(out)
            }, 0).value
            fun tryRead(a: Long, b: Long): Map<Long, Op> = try { read(a, b) } catch (e: Exception) { emptyMap() }
            // On damaged pages a query can stop early without any error, so every row that is missing is looked up on its own.
            var at = 1L; var misses = 0
            while (at <= last || misses < 1000) {
                val part = HashMap(tryRead(at, at + 499))
                for (row in at until at + 500) if (row !in part) part += tryRead(row, row)
                misses = if (part.isEmpty()) misses + 500 else 0
                if (part.isNotEmpty()) count += runBlocking { into.merge(part.toSortedMap().values.toList()) }.ops.size
                at += 500
            }
        } finally { driver.close() }
        return count
    }

    // ---- backups (SAVE-5)

    private fun allBackups() = backups.listFiles { f -> f.name.endsWith(".db") }.orEmpty().sortedByDescending { it.lastModified() }

    /** Once a day. Only the newest is kept: it repairs a damaged database, also without internet. The older ones are in OneDrive (BACK-5). Returns true when a new one was made. */
    suspend fun dailyBackup(store: SqlStore): Boolean {
        val name = "daily-${LocalDate.ofInstant(Instant.ofEpochMilli(nowMs()), ZoneId.systemDefault())}"
        val new = !File(backups, "$name.db").exists(); if (new) copy(name) { store.copyTo(it.path) }
        // Also without a new one: older versions of the app kept more.
        allBackups().filter { it.name.startsWith("daily-") }.sortedByDescending { it.name }.drop(1).forEach { it.delete() }
        return new
    }

    /** Before an update. Keeps the last 3. */
    suspend fun updateBackup(store: SqlStore, reason: String) { copy("update-${nowMs()}-$reason") { store.copyTo(it.path) }; trimUpdates() }

    private fun backup(name: String) {
        copy(name) { target -> connect(database).untouched().run { try { execute(null, "VACUUM INTO ?", 1) { bindString(0, target.path) } } finally { close() } } }
        trimUpdates()
    }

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
