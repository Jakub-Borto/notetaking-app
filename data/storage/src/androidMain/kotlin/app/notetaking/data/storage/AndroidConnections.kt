package app.notetaking.data.storage

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.notetaking.data.storage.db.NotesDb
import java.io.File
import java.io.RandomAccessFile

/** Android's own SQLite keeps several connections, so that reading never waits for writing. */
class AndroidConnections(private val context: Context, private val name: String) : Connections {
    private val driver by lazy { open(NotesDb.Schema, true) }
    override fun writer(): SqlDriver = driver
    override fun reader(): SqlDriver = driver

    override fun version(): Long = SQLiteDatabase.openDatabase(name, null, SQLiteDatabase.OPEN_READWRITE, KEEP).use { it.version.toLong() }

    override fun untouched(): SqlDriver {
        val version = version(); check(version > 0) { "This file has no format" }
        // Android always wants to bring a file to the format of the app. So it is told that this one already has it.
        val asItIs = object : SqlSchema<QueryResult.Value<Unit>> {
            override val version = version
            override fun create(driver: SqlDriver) = QueryResult.Unit
            override fun migrate(driver: SqlDriver, oldVersion: Long, newVersion: Long, vararg callbacks: AfterVersion) = QueryResult.Unit
        }
        return open(asItIs, isWal())
    }

    /** The file says in its header how it is written. */
    private fun isWal() = File(name).length() > 20 && RandomAccessFile(name, "r").use { it.seek(18); it.read() == 2 }

    private fun open(schema: SqlSchema<QueryResult.Value<Unit>>, wal: Boolean) = AndroidSqliteDriver(schema, context, name, callback = object : AndroidSqliteDriver.Callback(schema) {
        override fun onConfigure(db: SupportSQLiteDatabase) { super.onConfigure(db); if (wal) db.enableWriteAheadLogging(); db.setForeignKeyConstraintsEnabled(true) }
        override fun onOpen(db: SupportSQLiteDatabase) { super.onOpen(db); db.execSQL("PRAGMA synchronous=FULL") }
        /** Android would delete a damaged file here. It must stay: [StoreFiles] keeps it and rescues what can be read (SAVE-5). */
        override fun onCorruption(db: SupportSQLiteDatabase) = Unit
    })

    private companion object { val KEEP = DatabaseErrorHandler { } }
}
