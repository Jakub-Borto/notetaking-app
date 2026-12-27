package app.notetaking.data.storage

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.notetaking.data.storage.db.NotesDb

/** Android's own SQLite keeps several connections, so that reading never waits for writing. */
class AndroidConnections(context: Context, name: String) : Connections {
    private val driver by lazy {
        AndroidSqliteDriver(NotesDb.Schema, context, name, FrameworkSQLiteOpenHelperFactory(), object : AndroidSqliteDriver.Callback(NotesDb.Schema) {
            override fun onConfigure(db: SupportSQLiteDatabase) { super.onConfigure(db); db.enableWriteAheadLogging(); db.setForeignKeyConstraintsEnabled(true) }
            override fun onOpen(db: SupportSQLiteDatabase) { super.onOpen(db); db.execSQL("PRAGMA synchronous=FULL") }
        })
    }
    override fun writer(): SqlDriver = driver
    override fun reader(): SqlDriver = driver
}
