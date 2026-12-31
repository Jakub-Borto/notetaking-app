package app.notetaking.data.grading

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.*
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

object FakeHaikuMain { @JvmStatic fun main(args: Array<String>) { val f = FakeHaiku(args[0].toInt()); println("Pretended Haiku at ${f.base}"); Thread.sleep(Long.MAX_VALUE) } }

/** A small Anthropic on this computer. It accepts [key], gives "full" for a point whose first word is in the answer, and can make trouble. */
class FakeHaiku(port: Int = 0, @Volatile var key: String = "invented-key-for-tests-0a1b") : AutoCloseable {
    class Asked(val method: String, val path: String, val headers: Map<String, String>, val body: JsonObject?)
    class Trouble(val code: Int, val body: String, val headers: Map<String, String> = emptyMap())
    val asked = ConcurrentLinkedQueue<Asked>(); @Volatile var trouble: (Int) -> Trouble? = { null }; @Volatile var slowMs = 0L
    /** Another reply for the whole message. */ @Volatile var reply: ((JsonObject) -> String)? = null
    private val pool = Executors.newCachedThreadPool { Thread(it, "haiku").apply { isDaemon = true } }
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0).apply { executor = pool; createContext("/") { x -> try { handle(x) } catch (e: java.io.IOException) { /* the app went away */ } finally { x.close() } }; start() }
    val base = "http://127.0.0.1:${server.address.port}"
    override fun close() { server.stop(0); pool.shutdownNow() }

    private fun handle(x: HttpExchange) {
        val text = x.requestBody.readBytes().decodeToString(); val body = if (text.isEmpty()) null else Json.parseToJsonElement(text).jsonObject
        asked += Asked(x.requestMethod, x.requestURI.path, x.requestHeaders.entries.associate { it.key.lowercase() to it.value.first() }, body); val n = asked.size
        if (slowMs > 0) Thread.sleep(slowMs)
        trouble(n)?.let { t -> t.headers.forEach { (k, v) -> x.responseHeaders.add(k, v) }; return x.answer(t.code, t.body) }
        if (x.requestHeaders.getFirst("x-api-key") != key) return x.answer(401, error("authentication_error", "invalid x-api-key"))
        if (x.requestMethod == "GET") return x.answer(200, """{"type":"model","id":"claude-haiku-5-5","display_name":"Claude Haiku 5.5"}""")
        x.answer(200, reply?.invoke(body!!) ?: message(grade(body!!)))
    }
    private fun HttpExchange.answer(code: Int, text: String) { val b = text.encodeToByteArray(); responseHeaders.add("content-type", "application/json"); sendResponseHeaders(code, b.size.toLong()); responseBody.write(b) }

    private fun grade(body: JsonObject): JsonObject {
        val q = Json.parseToJsonElement(body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content).jsonObject; val given = q["students_answer"]!!.jsonPrimitive.content.lowercase()
        val marks = q["points"]!!.jsonObject.mapValues { (_, p) -> if (p.jsonPrimitive.content.lowercase().split(' ').first { it.length > 2 } in given) "Full" else "none" }
        return buildJsonObject { putJsonObject("points") { marks.forEach { (k, v) -> put(k, v) } }; put("correct", if ("Full" in marks.values) "You name the main idea." else ""); put("could_say_more", ""); put("missed", if ("none" in marks.values) "Something is missing." else ""); put("wrong", "") }
    }
    companion object {
        fun message(grade: JsonObject, stop: String = "end_turn", tokensIn: Int = 700, tokensOut: Int = 120) = buildJsonObject {
            put("id", "msg_1"); put("type", "message"); put("role", "assistant"); put("model", "claude-haiku-5-5"); put("stop_reason", stop)
            putJsonArray("content") { addJsonObject { put("type", "thinking"); put("thinking", ""); put("signature", "abc") }; addJsonObject { put("type", "text"); put("text", grade.toString()) } }
            putJsonObject("usage") { put("input_tokens", tokensIn); put("output_tokens", tokensOut) }
        }.toString()
        fun error(type: String, message: String, code: String? = null) = buildJsonObject { put("type", "error"); putJsonObject("error") { put("type", type); put("message", message); if (code != null) putJsonObject("details") { put("error_code", code) } }; put("request_id", "req_1") }.toString()
    }
}
