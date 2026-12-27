package app.notetaking.data.onedrive

import app.notetaking.application.SecretNames
import app.notetaking.application.Secrets
import app.notetaking.application.WentSilent
import app.notetaking.application.setText
import app.notetaking.application.text
import app.notetaking.application.whileMoving
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.utils.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import java.io.File
import java.io.RandomAccessFile

/**
 * Microsoft Graph, limited to the app's own folder. Checked against the documentation in December 2026:
 * uploads over a few megabytes go through an upload session in steps of 320 KiB, whose address must be used without
 * the sign-in, downloads are redirected to another address, and `Retry-After` is respected.
 */
class Graph(private val newClient: () -> HttpClient, private val account: Account, private val secrets: Secrets, private val io: CoroutineDispatcher, private val base: String = "https://graph.microsoft.com/v1.0/me/drive/special/approot", /** Without a single byte in this time, the connection counts as gone. */ private val silenceMs: Long = 25_000) : Remote {
    @Volatile private var http = client()
    private fun client() = newClient().config {
        // Redirects are followed by hand: the sign-in must never be sent to another server.
        followRedirects = false; expectSuccess = false
        install(HttpTimeout) { connectTimeoutMillis = 15_000; socketTimeoutMillis = 40_000; requestTimeoutMillis = 15 * 60_000 }
    }
    private fun url(path: String, end: String = "") = "$base:/${path.split('/').joinToString("/") { it.encodeURLPathPart() }}:$end"

    /** Sends a request with the sign-in, and once more with a new one when it was refused. */
    private suspend fun call(method: HttpMethod, url: String, sent: (Long) -> Unit = {}, content: HttpRequestBuilder.() -> Unit = {}): HttpResponse {
        var fresh = false
        while (true) {
            val token = alive { account.token(fresh) } ?: throw RemoteProblem.SignIn()
            val r = send { moved -> http.request(url) { this.method = method; bearerAuth(token); content(); watch(moved, sent) } }
            if (r.status == HttpStatusCode.Unauthorized) { if (fresh) throw RemoteProblem.SignIn(); fresh = true; continue }
            return r.checked()
        }
    }

    /** Everything that is sent or received counts as a sign of life. */
    private fun HttpRequestBuilder.watch(moved: () -> Unit, sent: (Long) -> Unit = {}) { onUpload { n, _ -> moved(); sent(n) }; onDownload { _, _ -> moved() } }

    /** A request that ends when nothing moves any more. The next one must not get the same dead connection again. */
    private suspend fun <T> alive(block: suspend (moved: () -> Unit) -> T): T {
        val used = http
        val began = System.nanoTime(); movedAt = began; asking.incrementAndGet()
        try { return whileMoving(minOf(silenceMs / 10, 1000), { if (began < hurried) minOf(HURRY, silenceMs) else silenceMs }) { moved -> block { moved(); movedAt = System.nanoTime() } } }
        catch (e: WentSilent) { synchronized(this) { if (http === used) { http = client(); used.close() } }; throw RemoteProblem.Offline(e) }
        finally { asking.decrementAndGet(); movedAt = System.nanoTime() }
    }
    @Volatile private var movedAt = 0L; private val asking = java.util.concurrent.atomic.AtomicInteger()
    /** Requests from before this moment are not waited for much longer. */
    @Volatile private var hurried = System.nanoTime()
    override fun hurry() { hurried = System.nanoTime() }
    override fun silentMs() = if (asking.get() == 0) 0 else (System.nanoTime() - movedAt) / 1_000_000

    private suspend fun send(block: suspend (moved: () -> Unit) -> HttpResponse): HttpResponse =
        try { alive(block) } catch (e: CancellationException) { throw e } catch (e: java.io.IOException) { throw RemoteProblem.Offline(e) } catch (e: java.nio.channels.UnresolvedAddressException) { throw RemoteProblem.Offline(e) } catch (e: HttpRequestTimeoutException) { throw RemoteProblem.Offline(e) }

    private suspend fun HttpResponse.checked(): HttpResponse {
        val s = status.value
        if (s == 429 || s == 503 || s == 509 || s == 500 || s == 502 || s == 504) throw RemoteProblem.Busy((headers[HttpHeaders.RetryAfter]?.toLongOrNull() ?: 0) * 1000)
        if (s == 507) throw RemoteProblem.Full()
        if (s == 403) throw RemoteProblem.SignIn()
        if (s >= 400 && s != 404 && s != 409 && s != 416) throw IllegalStateException("OneDrive answered $s: ${bodyAsText().take(300)}")
        return this
    }

    private suspend fun HttpResponse.json() = try { Json.parseToJsonElement(bodyAsText()).jsonObject } catch (e: java.io.IOException) { throw RemoteProblem.Offline(e) } catch (e: IllegalArgumentException) { throw RemoteProblem.Offline(e) }

    override suspend fun list(folder: String): List<RemoteFile> {
        val out = ArrayList<RemoteFile>(); var next: String? = url(folder, "/children") + "?%24select=name,size,folder&%24top=200"
        while (next != null) {
            val r = call(HttpMethod.Get, next); if (r.status == HttpStatusCode.NotFound) return out
            val j = r.json(); for (i in j["value"]!!.jsonArray) i.jsonObject.let { out += RemoteFile(it["name"]!!.jsonPrimitive.content, it["size"]?.jsonPrimitive?.longOrNull ?: 0, it.containsKey("folder")) }
            next = j["@odata.nextLink"]?.jsonPrimitive?.content
        }
        return out
    }

    override suspend fun read(path: String): ByteArray? {
        val r = call(HttpMethod.Get, url(path, "/content"))
        val full = if (r.status.value in 301..308) send { moved -> http.get(r.headers[HttpHeaders.Location]!!) { watch(moved) } }.checked() else r
        if (full.status == HttpStatusCode.NotFound) return null
        return try { full.bodyAsBytes().also { b -> full.contentLength()?.let { if (b.size.toLong() != it) throw RemoteProblem.Offline() } } } catch (e: java.io.IOException) { throw RemoteProblem.Offline(e) }
    }

    // 409 means that the name exists, usually from an attempt whose answer was lost.
    override suspend fun write(path: String, bytes: ByteArray, replace: Boolean) = put(path, bytes, replace) {}
    private suspend fun put(path: String, bytes: ByteArray, replace: Boolean, sent: (Long) -> Unit) = call(HttpMethod.Put, url(path, "/content") + "?%40microsoft.graph.conflictBehavior=" + if (replace) "replace" else "fail", sent) { setBody(ByteArrayContent(bytes, ContentType.Application.OctetStream)) }.status != HttpStatusCode.Conflict

    override suspend fun delete(path: String) { call(HttpMethod.Delete, "$base:/${path.split('/').joinToString("/") { it.encodeURLPathPart() }}") }

    // ---- large files

    /** Addresses of unfinished uploads. They work without a sign-in, so they are kept like secrets. */
    private fun sessions(): MutableMap<String, String> = secrets.text(SecretNames.UPLOADS)?.let { Json.parseToJsonElement(it).jsonObject.mapValues { (_, v) -> v.jsonPrimitive.content }.toMutableMap() } ?: mutableMapOf()
    private fun remember(path: String, session: String?) { val all = sessions(); if (session == null) all.remove(path) else all[path] = session; secrets.setText(SecretNames.UPLOADS, if (all.isEmpty()) null else JsonObject(all.mapValues { JsonPrimitive(it.value) }).toString()) }

    override suspend fun upload(path: String, file: String, progress: (Long) -> Unit): Unit = withContext(io) {
        val f = File(file); val size = f.length()
        if (size <= SMALL) { put(path, f.readBytes(), false) { progress(minOf(it, size)) }; progress(size); return@withContext }
        var session = sessions()[path]; var at = session?.let { position(it) }
        if (session == null || at == null) {
            val r = call(HttpMethod.Post, url(path, "/createUploadSession")) { contentType(ContentType.Application.Json); setBody("""{"item":{"@microsoft.graph.conflictBehavior":"fail"}}""") }
            if (r.status == HttpStatusCode.Conflict) { progress(size); return@withContext }
            session = r.json()["uploadUrl"]!!.jsonPrimitive.content; at = 0; remember(path, session)
        }
        RandomAccessFile(f, "r").use { input ->
            val buffer = ByteArray(CHUNK); var pos: Long = at
            while (pos < size) {
                progress(pos)
                val n = minOf(CHUNK.toLong(), size - pos).toInt(); input.seek(pos); input.readFully(buffer, 0, n)
                val r = send { moved -> http.put(session) { watch(moved) { progress(minOf(pos + it, pos + n)) }; header(HttpHeaders.ContentRange, "bytes $pos-${pos + n - 1}/$size"); setBody(ByteArrayContent(if (n == CHUNK) buffer else buffer.copyOf(n), ContentType.Application.OctetStream)) } }
                when (r.status.value) {
                    200, 201 -> pos = size
                    202 -> pos = r.json().next() ?: (pos + n)
                    // The server already has this part, or has forgotten the upload.
                    416 -> pos = position(session) ?: run { remember(path, null); throw RemoteProblem.Busy(0) }
                    404, 410 -> { remember(path, null); throw RemoteProblem.Busy(0) }
                    409 -> pos = size
                    else -> r.checked()
                }
            }
        }
        remember(path, null); progress(size)
    }

    private fun JsonObject.next(): Long? = this["nextExpectedRanges"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content?.substringBefore('-')?.toLongOrNull()
    /** How far an interrupted upload got. Null when it has expired. */
    private suspend fun position(session: String): Long? { val r = send { moved -> http.get(session) { watch(moved) } }; if (r.status.value == 404 || r.status.value == 410) return null; return r.checked().json().next() }

    override suspend fun download(path: String, file: String, progress: (Long) -> Unit): Boolean = withContext(io) {
        val r = call(HttpMethod.Get, url(path, "/content")); if (r.status == HttpStatusCode.NotFound) return@withContext false
        val from = r.headers[HttpHeaders.Location] ?: throw IllegalStateException("OneDrive did not say where the file is")
        val f = File(file); f.parentFile?.mkdirs(); var have = f.length()
        try {
            alive { moved -> http.prepareGet(from) { if (have > 0) header(HttpHeaders.Range, "bytes=$have-") }.execute { d ->
                moved()
                if (d.status.value == 416) { f.delete(); throw RemoteProblem.Busy(0) }
                if (d.status.value == 404) throw RemoteProblem.Busy(0)
                d.checked()
                if (d.status != HttpStatusCode.PartialContent && have > 0) { have = 0 }
                RandomAccessFile(f, "rw").use { out ->
                    out.setLength(have); out.seek(have); val body = d.bodyAsChannel(); val b = ByteArray(1 shl 16); val total = d.contentLength()?.plus(have)
                    while (true) { val n = body.readAvailable(b); if (n < 0) break; out.write(b, 0, n); have += n; moved(); progress(have) }
                    out.fd.sync()
                    if (total != null && have != total) throw RemoteProblem.Offline()
                }
            } }
        } catch (e: java.io.IOException) { throw RemoteProblem.Offline(e) } catch (e: ClosedByteChannelException) { throw RemoteProblem.Offline(e) } catch (e: HttpRequestTimeoutException) { throw RemoteProblem.Offline(e) }
        true
    }

    companion object { /** Milliseconds */ private const val HURRY = 3000L; const val SMALL = 4_000_000L; /** 24 × 320 KiB, inside the recommended 5 to 10 MiB. */ const val CHUNK = 24 * 327_680 }
}
