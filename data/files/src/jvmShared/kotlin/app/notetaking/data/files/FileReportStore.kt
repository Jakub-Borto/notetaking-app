package app.notetaking.data.files

import app.notetaking.application.errors.ErrorCenter
import app.notetaking.application.errors.ErrorReport
import app.notetaking.application.errors.MAX_REPORTS
import app.notetaking.application.errors.ReportStore
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** One small file per report, in a folder that does not depend on the database (ERR-4, ERR-7). */
class FileReportStore(private val folder: File) : ReportStore {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    override fun save(report: ErrorReport) {
        val old = find(report.id)
        val file = File(folder, "%013d-%s%s.json".format(report.timeMs, report.id, if (report.crashed) CRASH else ""))
        file.writeAtomically(json.encodeToString(ErrorReport.serializer(), report).encodeToByteArray())
        if (old != null && old != file) old.delete()
        files().drop(MAX_REPORTS).forEach { it.delete() }
    }

    override fun recent() = files().take(MAX_REPORTS).mapNotNull(::read)

    override fun unseenCrashes() = files().filter { it.name.endsWith("$CRASH.json") }.mapNotNull(::read).reversed()

    override fun markSeen(id: String) {
        val file = find(id)?.takeIf { it.name.endsWith("$CRASH.json") } ?: return
        file.renameTo(File(folder, file.name.replace(CRASH, "")))
    }

    private fun files() = folder.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedByDescending { it.name }
    private fun find(id: String) = files().firstOrNull { it.name.contains(id) }

    /** A report that was damaged by a power cut is skipped: it must never stop the app from starting. */
    private fun read(file: File): ErrorReport? =
        try { json.decodeFromString(ErrorReport.serializer(), file.readText()) } catch (e: IllegalArgumentException) { file.renameTo(File(folder, file.name + ".damaged")); null }

    private companion object { const val CRASH = "-crash" }
}

class JvmLock : ErrorCenter.Lock {
    private val lock = ReentrantLock()
    override fun <T> withLock(block: () -> T): T = lock.withLock(block)
}

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
fun formatLocalTime(ms: Long): String = TIME.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
