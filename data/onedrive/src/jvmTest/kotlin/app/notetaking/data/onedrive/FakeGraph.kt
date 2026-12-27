package app.notetaking.data.onedrive

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** `gradlew :data:onedrive:fakeCloud` starts it alone, for trying two development builds together. A file called `offline` in its folder cuts the connection, `empty` deletes everything in it and `damage` cuts every file in half. */
object FakeCloud {
    @JvmStatic fun main(args: Array<String>) {
        val folder = java.io.File(args[0]); val g = FakeGraph(args[1].toInt()); val switch = java.io.File(folder, "offline"); /** Holds the milliseconds that every sending and reading takes. */ val slow = java.io.File(folder, "slow"); val silent = java.io.File(folder, "silent"); println("Pretended OneDrive at ${g.root}")
        g.trouble = { if (silent.exists()) FakeGraph.Trouble.Silent else if (switch.exists()) FakeGraph.Trouble.CutBefore else if (slow.exists() && (it.startsWith("PUT") || "/raw" in it)) FakeGraph.Trouble.Slow(slow.readText().trim().toLong()) else null }
        folder.mkdirs(); val empty = java.io.File(folder, "empty"); val damage = java.io.File(folder, "damage")
        while (true) { Thread.sleep(1000); if (empty.delete()) g.files.clear(); if (damage.delete()) for ((k, v) in g.files) if ("/ops/" in k || "/files/" in k) g.files[k] = v.copyOf(v.size / 2)
            java.io.File(folder, "list.txt").writeText(g.files.entries.joinToString("\n") { "${it.key} ${it.value.size}" } + "\n${g.requests.get()} requests") }
    }
}

/** A small OneDrive on this computer that can be slow, fail, ask to wait and cut connections, before or after it did what was asked. */
class FakeGraph(port: Int = 0) : AutoCloseable {
    val files = java.util.concurrent.ConcurrentSkipListMap<String, ByteArray>()
    private class Session(val path: String, val fail: Boolean) { var data = ByteArray(0); var total = -1L }
    private val sessions = java.util.concurrent.ConcurrentHashMap<String, Session>()
    val requests = AtomicInteger(); val log = java.util.concurrent.ConcurrentLinkedQueue<String>()
    @Volatile var token = "token-1"; @Volatile var pageSize = 200; @Volatile var capacity = Long.MAX_VALUE
    /** Decides for every request what goes wrong. */
    @Volatile var trouble: (String) -> Trouble? = { null }
    sealed interface Trouble { class Answer(val code: Int, val retryAfter: Int? = null) : Trouble; data object CutBefore : Trouble; /** Takes the request and never answers, like a Wi-Fi that is gone. */ data object Silent : Trouble; /** Answers, but a little at a time. */ class Drip(val steps: Int, val ms: Long) : Trouble; data object CutAfter : Trouble; /** In the middle of the answer. */ data object CutDuring : Trouble; class Slow(val ms: Long) : Trouble }

    private val pool = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0).apply { executor = pool; createContext("/") { x -> try { handle(x) } catch (e: java.io.IOException) { /* the app went away */ } finally { x.close() } }; start() }
    val root = "http://127.0.0.1:${server.address.port}"; val base = "$root/v1.0/me/drive/special/approot"
    override fun close() { server.stop(0); pool.shutdownNow() }

    private fun handle(x: HttpExchange) {
        requests.incrementAndGet(); val method = x.requestMethod; val uri = x.requestURI.rawPath; val what = "$method $uri"; log += what
        val t = trouble(what)
        if (t is Trouble.Slow) Thread.sleep(t.ms)
        if (t == Trouble.Silent) { Thread.sleep(120_000); return }
        if (t is Trouble.Answer) { t.retryAfter?.let { x.responseHeaders.add("Retry-After", "$it") }; return answer(x, t.code, "{}".toByteArray()) }
        if (t == Trouble.CutBefore) return
        val body = x.requestBody.readBytes(); val signIn = x.requestHeaders.getFirst("Authorization")
        val (code, bytes, header) = if (uri.startsWith("/login/")) { if ("client_id=00000000" in String(body)) Reply(400, """{"error":"unauthorized_client","error_description":"AADSTS700016: Application was not found in the directory."}""".toByteArray()) else Reply(200) } else if (uri.startsWith("/upload/") || uri.startsWith("/raw/")) { if (signIn != null) Reply(401) else other(x, method, uri, body) } else if (signIn != "Bearer $token") Reply(401) else graph(method, uri, x.requestURI.rawQuery.orEmpty(), body)
        if (t == Trouble.CutAfter) return
        if (header != null) x.responseHeaders.add("Location", header)
        if (t == Trouble.CutDuring && bytes.size > 1) { x.sendResponseHeaders(code, bytes.size.toLong()); x.responseBody.write(bytes, 0, bytes.size / 2); x.responseBody.flush(); return }
        if (t is Trouble.Drip && bytes.size > t.steps) { x.sendResponseHeaders(code, bytes.size.toLong()); for (p in bytes.toList().chunked(bytes.size / t.steps + 1)) { x.responseBody.write(p.toByteArray()); x.responseBody.flush(); Thread.sleep(t.ms) }; return }
        answer(x, code, bytes)
    }
    private data class Reply(val code: Int, val bytes: ByteArray = "{}".toByteArray(), val location: String? = null)
    private fun answer(x: HttpExchange, code: Int, b: ByteArray) { x.sendResponseHeaders(code, if (b.isEmpty()) -1 else b.size.toLong()); if (b.isNotEmpty()) x.responseBody.write(b) }

    private fun graph(method: String, uri: String, query: String, body: ByteArray): Reply {
        val rest = uri.removePrefix("/v1.0/me/drive/special/approot:/"); if (rest == uri) return Reply(404)
        val path = URLDecoder.decode(rest.substringBefore(':').replace("+", "%2B"), "UTF-8"); val end = rest.substringAfter(':', "")
        return when {
            method == "DELETE" && end == "" -> Reply(if (files.remove(path) != null) 204 else 404, ByteArray(0))
            method == "GET" && end == "/children" -> {
                val names = LinkedHashMap<String, Long?>(); for ((k, v) in files) if (k.startsWith("$path/")) { val n = k.removePrefix("$path/"); if ('/' in n) names[n.substringBefore('/')] = null else names[n] = v.size.toLong() }
                if (names.isEmpty()) return Reply(404)
                val from = Regex("skip=(\\d+)").find(query)?.groupValues?.get(1)?.toInt() ?: 0; val part = names.entries.drop(from).take(pageSize)
                val next = if (from + part.size < names.size) ""","@odata.nextLink":"$base:/$path:/children?skip=${from + part.size}"""" else ""
                Reply(200, """{"value":[${part.joinToString(",") { (n, s) -> if (s == null) """{"name":"$n","size":0,"folder":{"childCount":1}}""" else """{"name":"$n","size":$s,"file":{}}""" }}]$next}""".toByteArray())
            }
            method == "GET" && end == "/content" -> if (path in files) Reply(302, ByteArray(0), "$root/raw/" + path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }) else Reply(404)
            method == "PUT" && end == "/content" -> {
                if (body.size > 250_000_000) return Reply(413)
                if (files.values.sumOf { it.size.toLong() } + body.size > capacity) return Reply(507)
                if ("conflictBehavior=fail" in query && path in files) Reply(409) else { val new = path !in files; files[path] = body; Reply(if (new) 201 else 200) }
            }
            method == "POST" && end == "/createUploadSession" -> if ("conflictBehavior" !in String(body)) Reply(400) else if (path in files && "\"fail\"" in String(body)) Reply(409) else { val id = "s${sessions.size}"; sessions[id] = Session(path, "\"fail\"" in String(body)); Reply(200, """{"uploadUrl":"$root/upload/$id","expirationDateTime":"2030-01-01T00:00:00Z"}""".toByteArray()) }
            else -> Reply(400)
        }
    }

    private fun other(x: HttpExchange, method: String, uri: String, body: ByteArray): Reply {
        if (uri.startsWith("/raw/")) {
            val b = files[URLDecoder.decode(uri.removePrefix("/raw/").replace("+", "%2B"), "UTF-8")] ?: return Reply(404)
            val from = x.requestHeaders.getFirst("Range")?.let { Regex("bytes=(\\d+)-").find(it)!!.groupValues[1].toInt() } ?: return Reply(200, b)
            return if (from >= b.size) Reply(416) else Reply(206, b.copyOfRange(from, b.size))
        }
        val s = sessions[uri.removePrefix("/upload/")] ?: return Reply(404)
        fun next() = """{"expirationDateTime":"2030-01-01T00:00:00Z","nextExpectedRanges":["${s.data.size}-"]}""".toByteArray()
        if (method == "GET") return Reply(200, next())
        val (from, to, total) = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(x.requestHeaders.getFirst("Content-Range"))!!.destructured
        if (from.toInt() != s.data.size) return Reply(416)
        if (to.toLong() + 1 < total.toLong() && body.size % 327_680 != 0) return Reply(400)
        s.data += body; if (s.data.size.toLong() < total.toLong()) return Reply(202, next())
        sessions.values.remove(s); files[s.path] = s.data; return Reply(201)
    }
    fun forgetUploads() = sessions.clear()
}
