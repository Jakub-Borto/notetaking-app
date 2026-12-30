package app.notetaking.data.storage

import app.cash.sqldelight.Query
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.ConnectionManager.Transaction
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import app.notetaking.data.storage.db.NotesDb
import org.sqlite.SQLiteConfig
import java.io.File
import java.sql.Connection

/** One connection that stays open. SQLDelight's own driver would open a new one for every query. */
private class OneConnection(private val connection: Connection) : JdbcDriver() {
    override var transaction: Transaction? = null
    override fun getConnection() = connection
    override fun closeConnection(connection: Connection) = Unit
    override fun Connection.beginTransaction() { autoCommit = false }
    override fun Connection.endTransaction() { commit(); autoCommit = true }
    override fun Connection.rollbackTransaction() {
        // On a full disk SQLite has already taken everything back by itself. That must not hide the real reason.
        try { rollback(); autoCommit = true } catch (e: java.sql.SQLException) {
            if ("no transaction is active" !in e.message.orEmpty()) throw e
            try { autoCommit = true } catch (again: java.sql.SQLException) { if ("no transaction is active" !in again.message.orEmpty()) throw again }
        }
    }
    override fun addListener(vararg queryKeys: String, listener: Query.Listener) = Unit
    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) = Unit
    override fun notifyListeners(vararg queryKeys: String) = Unit
    override fun close() = connection.close()
}

class JdbcConnections(private val file: File) : Connections {
    private fun open(readOnly: Boolean): Connection = SQLiteConfig().apply {
        setJournalMode(SQLiteConfig.JournalMode.WAL)
        setSynchronous(SQLiteConfig.SynchronousMode.FULL)
        enforceForeignKeys(true)
        busyTimeout = 10_000
            }.createConnection("jdbc:sqlite:${file.absolutePath}")

    override fun writer(): SqlDriver {
        file.absoluteFile.parentFile.mkdirs()
        val driver = OneConnection(open(false))
        try { prepare(driver) } catch (e: Throwable) { driver.close(); throw e }
        return driver
    }

    private fun prepare(driver: SqlDriver) {
        val version = driver.long("PRAGMA user_version")
        val newest = NotesDb.Schema.version
        check(version <= newest) { "This database was made by a newer version of the app (format $version, this app knows $newest)" }
        if (version < newest) object : app.cash.sqldelight.TransacterImpl(driver) {}.transaction {
            if (version == 0L) NotesDb.Schema.create(driver) else NotesDb.Schema.migrate(driver, version, newest)
            driver.execute(null, "PRAGMA user_version = $newest", 0)
        }
    }

    override fun reader(): SqlDriver = OneConnection(open(true))
    override fun version(): Long = untouched().run { try { long("PRAGMA user_version") } finally { close() } }
    override fun untouched(): SqlDriver = reader()
}
