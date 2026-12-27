package app.notetaking.testkit

import app.notetaking.domain.edit.Restoring
import app.notetaking.domain.merge.MemoryTables
import app.notetaking.domain.merge.Reducer
import app.notetaking.domain.model.*
import kotlin.random.Random
import kotlin.test.*

class RestoringTest {
    @Test fun `SAVE-4 going back to any point restores exactly that state, and undo exactly the newer one`() = manyTimes(1500) { rnd: Random ->
        val d = SimDevice("d", { 1_800_000_000_000 }); val user = RandomUser(d, rnd)
        while (d.nodes().none { it.type == NodeType.Note }) user.outside()
        val note = d.nodes().first { it.type == NodeType.Note }.id
        repeat(rnd.nextInt(1, 25)) { user.inside(note) }
        val then = d.seen; val before = d.notePicture(note)
        repeat(rnd.nextInt(1, 25)) { user.inside(note) }
        val now = d.notePicture(note)
        val old = MemoryTables().also { t -> Reducer(t, "h", { 0 }).apply(d.made.filter { it.id in then }) }
        fun all(t: app.notetaking.domain.merge.Tables) = t.pagesOf(note).filter { it.exists }.map { Restoring.PageThen(it, t.objectsOn(it.id)) }
        val used = Restoring.drafts(all(d.t), all(old), 0, d.seen).joinToString("\n") { it.target + " " + it.change.toString().take(150) }
        if (used.isEmpty()) { assertEquals(before, now); return@manyTimes }
        d.act(Restoring.drafts(all(d.t), all(old), 0, d.seen), note)
        assertEquals(before, d.notePicture(note), "after going back\n$used\n"); d.undo(note); assertEquals(now, d.notePicture(note), "after undo\n$used\n"); d.redo(note); assertEquals(before, d.notePicture(note), "after redo")
    }
}
