package app.notetaking.data.update

import app.notetaking.application.UpdateControl
import app.notetaking.application.UpdateState
import app.notetaking.application.WentSilent
import app.notetaking.application.whileMoving
import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.RandomAccessFile

/** What is different on the two devices. */
interface Installer {
    fun item(info: UpdateInfo): UpdateInfo.Item?
    /** Prepares a verified file in the background, so that installing is quick later. */
    suspend fun prepare(info: UpdateInfo, file: File)
    /** Not offered again, because it did not start on this computer. */
    fun failedBefore(info: UpdateInfo): Boolean = false
    suspend fun install(info: UpdateInfo, file: File)
    val previous: String? get() = null
    suspend fun goBack() = Unit
}

/** Looks for a new version at the start and once a day, and downloads it in the background (INST-5). */
class Updater(
    override val version: String, private val build: Int, /** The releases page. */ private val releases: String, private val newClient: () -> HttpClient, private val folder: File, private val installer: Installer,
    private val verifier: UpdateVerifier, private val io: CoroutineDispatcher, private val scope: CoroutineScope, private val onError: (Throwable) -> Unit, private val everyMs: Long = 86_400_000, private val silenceMs: Long = 40_000, /** Only mobile data: a new version waits (DATA3-1). */ private val metered: StateFlow<Boolean> = MutableStateFlow(false),
) : UpdateControl {
    override val state = MutableStateFlow<UpdateState>(UpdateState.None)
    private var http = client()
    private fun client() = newClient().config { expectSuccess = false; install(HttpTimeout) { connectTimeoutMillis = 15_000; socketTimeoutMillis = 60_000; requestTimeoutMillis = 30 * 60_000 } }
    private val busy = Mutex()
    private var ready: Pair<UpdateInfo, File>? = null

    fun start() {
        scope.launch { delay(5000); while (true) { check(); delay(everyMs) } }
        scope.launch { metered.drop(1).collect { if (!it && held.value != null) check() } }
    }
    override val held = MutableStateFlow<Long?>(null)

    override suspend fun checkNow(): String = said(check())
    override suspend fun downloadAnyway(): String = said(check(true))
    private fun said(r: UpdateState?) = when {
        held.value != null -> "There is a new version. It waits for Wi-Fi."
        r == null -> "No connection to the releases page. The app tries again later."
        r is UpdateState.Ready -> "Version ${r.version} is ready to install."
        else -> "This is the newest version."
    }

    /** Null without a connection. */
    private suspend fun check(anyway: Boolean = false): UpdateState? = busy.withLock { withContext(io) {
        try {
            held.value = null
            val info = get("$releases/latest/download/update.json") ?: return@withContext UpdateState.None
            val signature = get("$releases/latest/download/update.json.sig") ?: return@withContext UpdateState.None
            // A new release may be appearing right now, so one mismatch is not reported. Nothing unsigned is ever used.
            val u = verifier.read(info, signature) ?: throw IllegalStateException("The update information has no valid signature. Nothing was installed.")
            val item = installer.item(u)
            if (u.build <= build || item == null || installer.failedBefore(u)) { folder.deleteRecursively(); return@withContext UpdateState.None }
            if (ready?.first?.build != u.build) {
                if (metered.value && !anyway && !have(item)) { held.value = item.size; return@withContext UpdateState.None }
                val file = download(u, item); installer.prepare(u, file); ready = u to file
                folder.listFiles()?.forEach { if (it != file) it.delete() }
            }
            UpdateState.Ready(u.version, u.notes)
        } catch (e: java.io.IOException) { null } catch (e: java.nio.channels.UnresolvedAddressException) { null } catch (e: HttpRequestTimeoutException) { null } catch (e: WentSilent) { http.close(); http = client(); null }
        catch (e: CancellationException) { throw e } catch (e: Exception) { onError(e); UpdateState.None }
    }.also { state.value = it ?: ready?.let { (u) -> UpdateState.Ready(u.version, u.notes) } ?: UpdateState.None } }

    private suspend fun get(url: String): ByteArray? { val r = whileMoving(silenceMs) { moved -> http.get(url) { onDownload { _, _ -> moved() } } }; if (r.status == HttpStatusCode.NotFound) return null; if (!r.status.isSuccess()) throw java.io.IOException("The releases page answered ${r.status}"); return r.readRawBytes() }

    private fun have(item: UpdateInfo.Item) = File(folder, item.file).let { it.exists() && UpdateVerifier.sha256(it) == item.sha256 }

    private suspend fun download(u: UpdateInfo, item: UpdateInfo.Item): File {
        val done = File(folder, item.file); val part = File(folder, item.file + ".part"); folder.mkdirs()
        if (done.exists() && UpdateVerifier.sha256(done) == item.sha256) return done
        if (part.length() > item.size) part.delete()
        while (part.length() < item.size) {
            val have = part.length(); state.value = UpdateState.Downloading(u.version, (have * 100 / item.size).toInt())
            whileMoving(silenceMs) { moved -> http.prepareGet("$releases/download/v${u.version}/${item.file}") { if (have > 0) header(HttpHeaders.Range, "bytes=$have-") }.execute { r ->
                if (!r.status.isSuccess()) throw java.io.IOException("The releases page answered ${r.status}")
                RandomAccessFile(part, "rw").use { out ->
                    var at = if (r.status == HttpStatusCode.PartialContent) have else 0; out.setLength(at); out.seek(at)
                    val body = r.bodyAsChannel(); val b = ByteArray(1 shl 16)
                    while (at <= item.size) { val n = body.readAvailable(b); if (n < 0) break; out.write(b, 0, n); at += n; moved(); val p = (at * 100 / item.size).toInt(); if ((state.value as? UpdateState.Downloading)?.percent != p) state.value = UpdateState.Downloading(u.version, p) }
                    out.fd.sync()
                }
            } }
            if (part.length() <= have) throw java.io.IOException("The download made no progress")
        }
        if (part.length() != item.size || UpdateVerifier.sha256(part) != item.sha256) { part.delete(); throw IllegalStateException("The download of version ${u.version} is not what was signed. It was deleted.") }
        java.nio.file.Files.move(part.toPath(), done.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        return done
    }

    override suspend fun install() {
        val (u, f) = ready ?: throw IllegalStateException("There is no update to install")
        val item = installer.item(u)!!
        // It was verified when it was downloaded. It could have been changed on the disk since then.
        withContext(io) { if (UpdateVerifier.sha256(f) != item.sha256) { ready = null; f.delete(); state.value = UpdateState.None; throw IllegalStateException("The downloaded update was changed on the disk. It was deleted.") } }
        installer.install(u, f)
    }
    override val previous get() = installer.previous
    override suspend fun goBack() = installer.goBack()
}
