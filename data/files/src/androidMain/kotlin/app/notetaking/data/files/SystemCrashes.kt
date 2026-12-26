package app.notetaking.data.files

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import app.notetaking.application.errors.ErrorCenter

/** Native crashes and "app not responding" from earlier runs, as far as Android reports them (ERR-4). */
fun ErrorCenter.readSystemCrashes(context: Context) {
    val seen = context.getSharedPreferences("system-crashes", Context.MODE_PRIVATE)
    val last = seen.getLong("last", 0)
    val exits = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10)
    seen.edit().putLong("last", exits.maxOfOrNull { it.timestamp } ?: last).apply()
    for (exit in exits.filter { it.timestamp > last }.sortedBy { it.timestamp }) {
        val what = when (exit.reason) {
            ApplicationExitInfo.REASON_ANR -> "The app stopped responding."
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "The app stopped working because of an error in native code."
            else -> continue
        }
        // Native reports are binary. Only the readable part is kept.
        val trace = exit.traceInputStream?.use { it.readNBytes(400_000) }?.decodeToString().orEmpty()
            .lineSequence().map { line -> line.filter { it in ' '..'~' || it == '\t' } }.filter { it.length > 3 }.take(400).joinToString("\n")
        systemCrash(what, "${exit.description ?: "No description"}\n$trace", exit.timestamp)
    }
}
