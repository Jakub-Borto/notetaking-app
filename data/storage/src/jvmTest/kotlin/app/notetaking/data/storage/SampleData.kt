package app.notetaking.data.storage

import app.notetaking.application.commit
import app.notetaking.application.newId
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.model.*
import app.notetaking.testkit.handwriting
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test

/** Large notes for measuring: `gradlew :data:storage:sampleData` writes a database that both apps can open. */
object SampleData {
    @JvmStatic fun main(a: Array<String>) { val f = File(a[0]); f.deleteRecursively(); val t = TestStore(f); try { runBlocking { fill(t.store) }; runBlocking { t.store.copyTo(File(f, "sample.db").path) } } finally { t.store.close(); t.writing.close(); t.reading.close() }; println("${File(f, "sample.db").length() / 1_000_000} MB") }

    /** Every stroke is an object of its own. */
    fun own(d: List<Draft>) = d.map { Draft(it.note, it.page, newId(), it.change) }
    suspend fun note(store: SqlStore, name: String, pages: Int, strokes: Int): Id {
        val n = newId(); store.commit(listOf(nodeDraft(n, Change.NodeCreate(NodeType.Note, null, name, createdMs = System.currentTimeMillis())))); var order: String? = null
        for (i in 0 until pages) {
            val p = newId(); order = Order.between(order, null, "s"); store.commit(listOf(Draft(n, p, p, Change.PageCreate(order, PageType.A4, Edits.firstRect(PageType.A4)))))
            var left = strokes; var seed = i; while (left > 0) { val d = own(handwriting(n, p, seed++, lines = 24, top = 1500 + seed % 5 * 180).take(left)); store.commit(d); left -= d.size }
        }
        return n
    }
    suspend fun fill(store: SqlStore) { note(store, "500 pages", 500, 60); note(store, "100 pages", 100, 250); note(store, "5000 strokes", 1, 5000); note(store, "Small", 1, 40); val look = note(store, "Look", 1, 0); store.commit(app.notetaking.testkit.lookPage(look, store.pages(look)[0].id)) }
}

class SpeedTest {
    /** A target of section 15. The limit is generous here, because other tests run at the same time; the measured value is in docs/performance.md. */
    @Test fun `SAVE-1 saving a stroke takes the same short time in a note with 500 pages`() = TestStore().use { t -> runBlocking {
        val small = SampleData.note(t.store, "Small", 1, 40); suspend fun measure(n: Id): List<Double> { val p = t.store.pages(n).last().id; return List(200) { i -> val d = SampleData.own(handwriting(n, p, 1000 + i).take(1)); val s = System.nanoTime(); t.store.commit(d); (System.nanoTime() - s) / 1e6 }.sorted() }
        val a = measure(small); val large = SampleData.note(t.store, "Large", 500, 60); val b = measure(large); println("RESULT saving a stroke, ms: small note ${a[100]} (95%: ${a[190]}), 500 pages ${b[100]} (95%: ${b[190]})"); kotlin.test.assertTrue(b[100] < 50, "${b[100]} ms")
    } }
}
