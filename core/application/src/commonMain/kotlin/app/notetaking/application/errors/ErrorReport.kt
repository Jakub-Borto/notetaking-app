package app.notetaking.application.errors

import kotlinx.serialization.Serializable

/** The name shown everywhere. It may change, so it exists only here. */
const val APP_NAME = "Notetaking App"

@Serializable
data class AppInfo(val version: String, val build: String, val system: String, val device: String)

/** One entry in the pop-up and in "Recent errors". Never holds note content, names or keys (ERR-6). */
@Serializable
data class ErrorReport(
    val id: String,
    val timeMs: Long,
    val time: String,
    /** What failed, in plain words. */
    val what: String,
    /** Whether the notes are safe, in plain words. */
    val safety: String,
    /** Exception type, message and the complete stack trace including causes. */
    val trace: String,
    val doing: String,
    val screen: String,
    val app: AppInfo,
    val events: List<String>,
    val count: Int = 1,
    val crashed: Boolean = false,
) {
    /** Same kind of error at the same place: shown once, with a counter (ERR-5). */
    val signature: String get() = trace.lineSequence().filter { it.trimStart().startsWith("at ") }.take(4).joinToString("|") + "|" + trace.substringBefore('\n').substringBefore(':')

    fun details(): String = buildString {
        appendLine(trace.trimEnd())
        appendLine()
        appendLine("Doing:    $doing")
        appendLine("Screen:   $screen")
        appendLine("App:      ${app.version} (build ${app.build}), ${app.system}, ${app.device}")
        appendLine("Time:     $time")
        if (count > 1) appendLine("Repeated: $count times")
        append("Last steps: ")
        append(events.joinToString("\n            ").ifEmpty { "none" })
    }

    /** What "Copy error" and "Save report" give the user. */
    fun asText(): String = "$APP_NAME error report\n$what $safety\n\n${details()}\n"
}

/** Keeps reports on disk. Must work even when the database does not. */
interface ReportStore {
    fun save(report: ErrorReport)
    /** Newest first, at most [MAX_REPORTS]. */
    fun recent(): List<ErrorReport>
    /** Reports of crashes that the user has not seen yet. */
    fun unseenCrashes(): List<ErrorReport>
    fun markSeen(id: String)
}

const val MAX_REPORTS = 100
const val MAX_EVENTS = 50
