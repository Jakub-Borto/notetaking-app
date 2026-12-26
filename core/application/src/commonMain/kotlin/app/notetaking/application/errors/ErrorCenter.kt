package app.notetaking.application.errors

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An expected problem with a plain message (ERR-8). It never opens the error pop-up. */
class ExpectedProblem(val userMessage: String, cause: Throwable? = null) : Exception(userMessage, cause)

const val NOTES_SAFE = "Everything that was shown as saved is still on this device."

/** An error that is on screen, with what "Try again" should do. */
class ShownError(val report: ErrorReport, val retry: (() -> Unit)?)

/**
 * The only place where unexpected errors go. It writes the report to disk first and then shows it.
 * All functions can be called from any thread.
 */
class ErrorCenter(
    private val info: AppInfo,
    private val store: ReportStore,
    val redactor: Redactor = Redactor(),
    private val nowMs: () -> Long,
    private val formatTime: (Long) -> String,
    private val newId: () -> String,
    private val lock: Lock,
) {
    /** Kept behind an interface so that `application` needs no platform. */
    interface Lock { fun <T> withLock(block: () -> T): T }

    private val _shown = MutableStateFlow<ShownError?>(null)
    val shown: StateFlow<ShownError?> = _shown.asStateFlow()

    /** Expected problems, shown as a short message. */
    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem.asStateFlow()

    private val events = ArrayDeque<String>()
    private val waiting = ArrayDeque<ShownError>()
    private var penDown = false

    @kotlin.concurrent.Volatile var screen: String = "Start"

    init {
        for (crash in store.unseenCrashes()) waiting.addLast(ShownError(crash, null))
        showNext()
    }

    /** A technical event. Only IDs and numbers belong here, never names or content. */
    fun event(text: String) = lock.withLock {
        if (events.size == MAX_EVENTS) events.removeFirst()
        events.addLast(formatTime(nowMs()).substringAfter(' ') + " " + redactor.clean(text))
    }

    /** While the pen is down no pop-up may appear (ERR-5). */
    fun setPenDown(down: Boolean) {
        lock.withLock { penDown = down }
        if (!down) showNext()
    }

    fun report(error: Throwable, what: String, doing: String, safety: String = NOTES_SAFE, retry: (() -> Unit)? = null) {
        if (error is CancellationException) return
        if (error is ExpectedProblem) { _problem.value = error.userMessage; return }
        val report = build(error, what, doing, safety, crashed = false)
        lock.withLock {
            val current = _shown.value
            val same = if (current?.report?.signature == report.signature) current else waiting.firstOrNull { it.report.signature == report.signature }
            if (same != null) {
                val counted = ShownError(same.report.copy(count = same.report.count + 1, timeMs = report.timeMs, time = report.time), retry ?: same.retry)
                saveSafely(counted.report)
                if (same === current) _shown.value = counted else waiting[waiting.indexOf(same)] = counted
            } else {
                saveSafely(report)
                waiting.addLast(ShownError(report, retry))
            }
        }
        showNext()
    }

    /** The app is about to die: write the error to disk, so that the next start can show it (ERR-4). */
    fun crash(error: Throwable, where: String) {
        saveSafely(build(error, "The app stopped working.", where, NOTES_SAFE, crashed = true))
    }

    /** A crash that the system reports after a restart, such as a native error or "app not responding". */
    fun systemCrash(what: String, trace: String, timeMs: Long) {
        val report = ErrorReport(newId(), timeMs, formatTime(timeMs), what, NOTES_SAFE, redactor.clean(trace), "unknown, reported by the system", "unknown", info, emptyList(), crashed = true)
        lock.withLock { saveSafely(report); waiting.addLast(ShownError(report, null)) }
        showNext()
    }

    fun close() {
        lock.withLock { _shown.value?.let { store.markSeen(it.report.id) }; _shown.value = null }
        showNext()
    }

    fun retry() {
        val again = _shown.value?.retry
        close()
        again?.invoke()
    }

    fun problemShown() { _problem.value = null }
    fun recent(): List<ErrorReport> = store.recent()

    /** For every coroutine scope in the app, so that nothing can fail silently. */
    fun handler(what: String, doing: String) = CoroutineExceptionHandler { _, e -> report(e, what, doing) }

    private fun showNext() = lock.withLock {
        if (!penDown && _shown.value == null) waiting.removeFirstOrNull()?.let { _shown.value = it }
    }

    private fun build(error: Throwable, what: String, doing: String, safety: String, crashed: Boolean): ErrorReport {
        val now = nowMs()
        return ErrorReport(newId(), now, formatTime(now), what, safety, redactor.clean(error.stackTraceToString()), doing, redactor.clean(screen), info, lock.withLock { events.toList() }, crashed = crashed)
    }

    /** When even the report cannot be written, the pop-up must still open and must say so. */
    private fun saveSafely(report: ErrorReport) {
        try {
            store.save(report)
        } catch (e: Exception) {
            events.addLast("report could not be written to disk: ${e::class.simpleName}")
        }
    }
}
