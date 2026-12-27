package app.notetaking.application

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.time.TimeSource

/** Nothing moved on a connection for too long. */
class WentSilent : Exception("The connection went silent")

/**
 * Runs something on the network as long as it calls `moved` now and then (SYNC-8). After a short loss of the Wi-Fi, a
 * connection can look open while nobody answers any more, and not every network library notices that by itself.
 */
suspend fun <T> whileMoving(silenceMs: Long, block: suspend (moved: () -> Unit) -> T): T = whileMoving(silenceMs / 10, { silenceMs }, block)

/** [limit] can change while it runs. It is looked at every [lookMs]. */
suspend fun <T> whileMoving(lookMs: Long, limit: () -> Long, block: suspend (moved: () -> Unit) -> T): T = coroutineScope {
    val watch = Watch(); var silent = false
    val job = async { block { watch.last = TimeSource.Monotonic.markNow() } }
    val watcher = launch { while (true) { delay(lookMs); if (watch.last.elapsedNow().inWholeMilliseconds > limit()) { silent = true; job.cancel(); break } } }
    try { job.await() } catch (e: CancellationException) { if (silent) throw WentSilent() else throw e } finally { watcher.cancel() }
}
private class Watch { @Volatile var last = TimeSource.Monotonic.markNow() }
