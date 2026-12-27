package app.notetaking.testkit

import app.notetaking.domain.edit.*
import app.notetaking.domain.geometry.*
import app.notetaking.domain.ink.*
import app.notetaking.domain.model.*
import kotlin.random.Random
import kotlin.test.*

/** The situations that SPEC section 11 describes, exactly as written there. */
class ScenarioTest {
    private var now = 1_800_000_000_000
    private val tablet = SimDevice("tablet", { now }); private val laptop = SimDevice("laptop", { now })
    private val note = "note"; private val p1 = "page1"

    /** A "Sync note" on one device: first it gets what the other has uploaded, then it uploads its own. */
    private val cloud = ArrayList<Op>()
    private fun sync(d: SimDevice) { now += 1000; d.receive(cloud.filter { it.id !in d.seen }); cloud += d.made.filter { it !in cloud } }

    private fun start() {
        tablet.act(nodeDraft("math", Change.NodeCreate(NodeType.Folder, null, "Math", "blue")), nodeDraft(note, Change.NodeCreate(NodeType.Note, "math", "Eigenvalues")), Draft(note, p1, p1, Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom))))
        sync(tablet); sync(laptop)
    }
    private fun SimDevice.page() = t.page(p1)!!
    private fun SimDevice.add(id: Id, c: Content) { now += 10; act(listOf(Draft(note, p1, id, Change.ObjectAdd(now, c, pageRect = page().rectOp))), note) }
    private fun SimDevice.line(id: Id, y: Int, x0: Int = 1000, x1: Int = 9000) = add(id, stroke(*(x0..x1 step 200).flatMap { listOf(it, y, 40) }.toIntArray()))
    private fun SimDevice.obj(id: Id) = t.obj(id)!!
    private fun SimDevice.delete(id: Id) { now += 10; act(listOf(Edits.delete(obj(id))), note) }
    private fun SimDevice.erase(id: Id, x: Int, y: Int) { now += 10; act(Edits.erase(obj(id), obj(id).toErase(100.0, InkCut.eraser(x.toDouble(), y.toDouble(), x.toDouble(), y.toDouble(), 300.0))), note) }
    private fun SimDevice.write(id: Id, text: String) { now += 10; act(listOf(objectDraft(obj(id), Change.TextSet(RichText(text), obj(id).text.versions.keys.toList()))), note) }
    private fun SimDevice.shown() = objects(p1).map { it.id }
    private fun same() = assertEquals(tablet.picture(), laptop.picture())

    @Test fun `BIN-3 a stroke that arrived before its page is gone too when the note is deleted for good`() {
        val a = SimDevice("a", { 1_800_000_000_000 }); val b = SimDevice("b", { 1_800_000_000_000 })
        a.act(nodeDraft("n", Change.NodeCreate(NodeType.Note, null, "Note"))); a.act(Draft("n", "p", "p", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4)))); val line = a.act(Draft("n", "p", "old", Change.ObjectAdd(1, stroke(0, 0, 40, 100, 0, 40))))
        // Only the note and the stroke get through, then the note is deleted for good.
        b.receive(listOf(a.made[0])); b.receive(line); val purge = a.act(nodeDraft("n", Change.Purge(a.seen))); b.receive(purge)
        // Somebody brings the note and the page back.
        val again = a.act(nodeDraft("n", Change.NodeCreate(NodeType.Note, null, "Note")), Draft("n", "p", "p", Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4)))); b.receive(again); b.receive(a.made)
        assertEquals(emptyList(), b.objects("p")); assertEquals(a.picture(), b.picture())
    }

    @Test fun `MERGE-7 a folder that comes back inside a folder that is now inside it does not make a circle`() {
        val a = SimDevice("a", { 1_800_000_000_000 }); val b = SimDevice("b", { 1_800_000_000_000 })
        a.act(nodeDraft("y", Change.NodeCreate(NodeType.Folder, "x", "Y"))); a.act(nodeDraft("x", Change.NodeCreate(NodeType.Folder, "y", "X"))); a.made.reversed().forEach { b.receive(listOf(it)) }
        for (d in listOf(a, b)) for (n in d.nodes()) { val seen = HashSet<Id>(); var at: Id? = n.id; while (at != null) { assertTrue(seen.add(at), "${n.id} is inside itself"); at = d.t.node(at)?.parent } }
        assertEquals(a.picture(), b.picture())
    }

    @Test fun `ORG-7 MERGE-7 both devices change the order of folders, and a folder that moves away loses its place`() {
        val names = listOf("a", "b", "c", "d"); tablet.act(*names.map { nodeDraft(it, Change.NodeCreate(NodeType.Folder, null, it)) }.toTypedArray()); sync(tablet); sync(laptop)
        fun order(d: SimDevice, id: Id, x: String?, y: String?, parent: Id? = null) { now += 10; d.act(nodeDraft(id, Change.NodeOrder(parent, Order.between(x, y, d.name)))) }
        order(tablet, "d", null, null); order(laptop, "c", null, null); order(laptop, "d", laptop.t.node("c")!!.order, null); sync(tablet); sync(laptop); sync(tablet); same()
        assertNotNull(tablet.t.node("c")!!.order); assertTrue(tablet.t.node("c")!!.order!! < tablet.t.node("d")!!.order!!, "The later one counts")
        // One device moves it into another folder while the other one gives it a new place here.
        now += 10; tablet.act(nodeDraft("d", Change.NodeMove("a"))); order(laptop, "d", null, laptop.t.node("c")!!.order); sync(laptop); sync(tablet); sync(laptop); same()
        assertEquals("a", tablet.t.node("d")!!.parent); assertNull(tablet.t.node("d")!!.order, "A place among other folders does not count there")
    }

    @Test fun `PAGE-15 MERGE-6 nothing changes the size of a whiteboard, and work from both devices is on it`() {
        start(); tablet.act(Draft(note, "b", "b", Change.PageCreate("a", PageType.Custom, Edits.BOARD))); sync(tablet); sync(laptop); fun SimDevice.far(id: Id, x: Int) { now += 10; act(listOf(Draft(note, "b", id, Change.ObjectAdd(now, stroke(x, x, 40, x + 900, x, 40), pageRect = t.page("b")!!.rectOp))), note) }
        tablet.far("t", -4_000_000); laptop.far("l", 4_000_000)
        // What version 0.11 would do when somebody drags an edge or changes the type of that large page.
        now += 10; laptop.act(Draft(note, "b", "b", Change.PageRect(IntRect(0, 0, 21000, 29700), laptop.seen)), Draft(note, "b", "b", Change.PageKind(PageType.A4))); sync(laptop); sync(tablet); sync(laptop); same()
        for (d in listOf(tablet, laptop)) { val p = d.t.page("b")!!; assertTrue(p.isBoard); assertEquals(Edits.BOARD, p.rect); assertEquals(PageType.Custom, p.type); assertEquals(setOf("t", "l"), d.objects("b").map { it.id }.toSet()) }
        // It can be brought back from the bin of a device that was offline, and copied, and still is one.
        val again = Edits.revive(null, listOf(tablet.t.page("b")!! to tablet.objects("b")), now); assertEquals(Edits.BOARD, (again[0].change as Change.PageCreate).rect); assertEquals(IntRect(-4_001_020, -4_001_020, 4_001_920, 4_001_020), Edits.used(tablet.objects("b")))
    }

    @Test fun `MERGE-10 the user's own case, with both devices changing the same page`() {
        start()
        tablet.line("old1", 1000); tablet.line("old2", 2000); tablet.line("old3", 3000); tablet.add("text", textBox(1000, 9000, "old")); sync(tablet); sync(laptop); same()
        // Both write, erase and delete at the same time, without quick sync.
        tablet.line("t1", 4000); tablet.delete("old1"); tablet.erase("old3", 3000, 3000); tablet.act(Draft(note, "tp", "tp", Change.PageCreate("m", PageType.A4, Edits.firstRect(PageType.A4))))
        laptop.line("l1", 5000); laptop.delete("old2"); laptop.erase("old3", 7000, 3000); laptop.act(Draft(note, "lp", "lp", Change.PageCreate("k", PageType.Endless, Edits.firstRect(PageType.Endless))))
        sync(tablet); sync(laptop)
        // The laptop now has everything from both, including the deletions.
        assertEquals(listOf("old3", "text", "t1", "l1"), laptop.shown())
        assertEquals(3, laptop.obj("old3").visibleLines().size, "Erased in two different places: three pieces are left")
        assertEquals(listOf(p1, "lp", "tp"), laptop.pages(note).map { it.id })
        sync(tablet); same()
    }

    @Test fun `MERGE-3 erased on one device and moved on the other stays erased`() {
        start(); tablet.line("a", 1000); sync(tablet); sync(laptop)
        tablet.delete("a"); now += 5000
        laptop.act(Edits.transform(listOf(laptop.obj("a")), Affine.move(500.0, 0.0), laptop.page()), note)
        sync(tablet); sync(laptop); sync(tablet); same(); assertEquals(emptyList(), tablet.shown())
    }

    @Test fun `MERGE-3 what one device erased never comes back through the other`() {
        start(); tablet.line("a", 1000); sync(tablet); sync(laptop)
        tablet.erase("a", 3000, 1000); laptop.erase("a", 3300, 1000)
        sync(tablet); sync(laptop); sync(tablet); same()
        assertTrue(laptop.obj("a").visibleLines().all { l -> l.x.none { it in 2720..3580 } })
    }

    @Test fun `MERGE-4 the most recent move wins`() {
        start(); tablet.line("a", 1000); sync(tablet); sync(laptop)
        laptop.act(Edits.transform(listOf(laptop.obj("a")), Affine.move(1.0, 0.0), laptop.page())); now += 10
        tablet.act(Edits.transform(listOf(tablet.obj("a")), Affine.move(2.0, 0.0), tablet.page()))
        sync(laptop); sync(tablet); sync(laptop); same(); assertEquals(2.0, laptop.obj("a").transform.e)
    }

    @Test fun `MERGE-5 the same text box edited on both devices keeps both versions until one is chosen`() {
        start(); tablet.add("t", textBox(1000, 1000, "start")); sync(tablet); sync(laptop)
        tablet.write("t", "from the tablet"); tablet.write("t", "from the tablet, longer"); laptop.write("t", "from the laptop")
        sync(tablet); sync(laptop); sync(tablet); same()
        assertEquals(setOf("from the tablet, longer", "from the laptop"), laptop.obj("t").text.sorted.map { it.value.text }.toSet())
        assertEquals(setOf("tablet", "laptop"), laptop.obj("t").text.sorted.map { it.stamp.op.device }.toSet())
        laptop.write("t", "from the laptop"); sync(laptop); sync(tablet); same()
        assertEquals(listOf("from the laptop"), tablet.obj("t").text.sorted.map { it.value.text })
    }

    @Test fun `MERGE-5 a text box deleted on one device but edited on the other stays`() {
        start(); tablet.add("t", textBox(1000, 1000, "start")); sync(tablet); sync(laptop)
        laptop.write("t", "new"); now += 1000; tablet.delete("t")
        sync(tablet); sync(laptop); sync(tablet); same(); assertEquals(listOf("t"), tablet.shown()); assertEquals("new", tablet.obj("t").text.sorted.single().value.text)
        tablet.delete("t"); sync(tablet); sync(laptop); same(); assertEquals(emptyList(), laptop.shown())
    }

    @Test fun `MERGE-6 a page made smaller keeps new writing outside its edge and grows`() {
        start(); tablet.line("old", 25000); sync(tablet); sync(laptop)
        tablet.act(Edits.resize(tablet.page(), tablet.objects(p1), IntRect(0, 0, 21000, 10000), tablet.seen), note)
        laptop.line("new", 20000)
        sync(tablet); sync(laptop); sync(tablet); same()
        assertEquals(listOf("new"), tablet.shown()); assertEquals(IntRect(0, 0, 21000, 20020), tablet.page().rect)
        // Working on it again keeps that size, also when the line is erased later.
        tablet.act(Edits.settle(tablet.page(), tablet.seen)); tablet.delete("new"); sync(tablet); sync(laptop); same()
        assertEquals(20020, laptop.page().rect.y1)
    }

    @Test fun `MERGE-7 two folders moved into each other`() {
        start(); tablet.act(nodeDraft("a", Change.NodeCreate(NodeType.Folder, null, "A", "red")), nodeDraft("b", Change.NodeCreate(NodeType.Folder, null, "B", "red"))); sync(tablet); sync(laptop)
        tablet.act(nodeDraft("a", Change.NodeMove("b"))); now += 10; laptop.act(nodeDraft("b", Change.NodeMove("a")))
        sync(tablet); sync(laptop); sync(tablet); same()
        assertEquals("b", laptop.t.node("a")!!.parent); assertNull(laptop.t.node("b")!!.parent)
    }

    @Test fun `BIN-1 BIN-4 a note deleted on one device and edited on the other is in the bin on both, with the new work`() {
        start(); tablet.act(nodeDraft(note, Change.Bin(true, now))); laptop.line("new", 1000)
        sync(tablet); sync(laptop); sync(tablet); same()
        assertTrue(tablet.t.node(note)!!.isBinned); assertEquals(listOf("new"), tablet.shown())
        laptop.act(nodeDraft(note, Change.Bin(false, now))); sync(laptop); sync(tablet); same(); assertFalse(tablet.t.node(note)!!.isBinned)
    }

    @Test fun `BIN-5 new work in something that was permanently deleted brings it back into the bin`() {
        start(); tablet.line("old", 1000); sync(tablet); sync(laptop)
        tablet.act(nodeDraft(note, Change.Bin(true, now))); laptop.line("new", 2000)
        now += 31L * 86_400_000; tablet.act(nodeDraft(note, Change.Purge(tablet.seen)))
        assertNull(tablet.t.node(note)); assertTrue(tablet.t.opsIn(note).isEmpty(), "Nothing of it may be left")
        sync(tablet); sync(laptop); sync(tablet); same()
        assertTrue(tablet.t.node(note)!!.isBinned); assertTrue(now - tablet.t.node(note)!!.bin!!.value.atMs < 5000, "It stays for another 30 days"); assertEquals(setOf("old", "new"), tablet.shown().toSet())
    }

    @Test fun `BIN-3 a purged note is gone on both devices`() {
        start(); tablet.act(nodeDraft(note, Change.Bin(true, now))); sync(tablet); sync(laptop)
        laptop.act(nodeDraft(note, Change.Purge(laptop.seen))); sync(laptop); sync(tablet); same()
        for (d in listOf(tablet, laptop)) { assertNull(d.t.node(note)); assertTrue(d.t.opsIn(note).isEmpty()) }
    }

    @Test fun `MERGE-1 the same changes arriving twice, by quick sync and OneDrive, appear once`() {
        start(); tablet.line("a", 1000); val ops = tablet.made.toList(); laptop.receive(ops.takeLast(1)); laptop.receive(ops); laptop.receive(ops); same()
        assertEquals(1, laptop.shown().size)
    }

    @Test fun `MERGE-1 wrong clocks lose nothing`() {
        val ahead = SimDevice("tablet", { now + 86_400_000 }); val behind = SimDevice("laptop", { now - 365 * 86_400_000L })
        ahead.act(nodeDraft(note, Change.NodeCreate(NodeType.Note, null, "x")), Draft(note, p1, p1, Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom))))
        behind.receive(ahead.made); ahead.line("a", 1000); behind.line("b", 2000)
        behind.receive(ahead.made); ahead.receive(behind.made); assertEquals(ahead.picture(), behind.picture()); assertEquals(setOf("a", "b"), ahead.shown().toSet())
        // Seen first, changed later: the later change wins although that clock is a year behind.
        behind.act(nodeDraft(note, Change.NodeName("newer"))); ahead.receive(behind.made); assertEquals("newer", ahead.t.node(note)!!.name)
    }

    // ---- pages and ink

    @Test fun `PAGE-3 PAGE-5 PAGE-6 resizing from every edge and corner cuts, keeps and brings back`() {
        for (sides in listOf("n", "s", "e", "w", "nw", "ne", "sw", "se")) for (smaller in listOf(true, false)) {
            val d = SimDevice("d", { now })
            d.act(nodeDraft(note, Change.NodeCreate(NodeType.Note, null, "x")), Draft(note, p1, p1, Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom))))
            d.line("across", 15000, 200, 20800); d.add("down", stroke(*(200..29400 step 200).flatMap { listOf(10000, it, 40) }.toIntArray()))
            d.add("square", Content(shape = Shape("rectangle", listOf(500, 500, 20500, 500, 20500, 29200, 500, 29200), 1, 40)))
            for ((i, c) in listOf(0 to 0, 18000 to 0, 0 to 27700, 18000 to 27700).withIndex()) { d.add("image$i", Content(image = Image(FileRef("h", 1, "png"), IntRect(c.first, c.second, c.first + 3000, c.second + 2000)))); d.add("text$i", textBox(c.first, c.second, "t", 3000)) }
            val before = d.notePicture(note); val old = d.page().rect
            fun by(plus: Char, minus: Char, amount: Int) = when { minus in sides -> amount; plus in sides -> -amount; else -> 0 }
            val step = if (smaller) 5000 else -5000
            val to = Edits.dragged(d.page(), sides, by('e', 'w', step), by('s', 'n', step))
            if ('w' !in sides) assertEquals(old.x0, to.x0); if ('n' !in sides) assertEquals(old.y0, to.y0); if ('e' !in sides) assertEquals(old.x1, to.x1); if ('s' !in sides) assertEquals(old.y1, to.y1)
            d.act(Edits.resize(d.page(), d.objects(p1), to, d.seen), note)
            val r = d.page().rect; assertEquals(to, r)
            for (o in d.objects(p1)) if (o.box == null) assertTrue(o.visibleLines().all { l -> l.x.all { it in r.x0..r.x1 } && l.y.all { it in r.y0..r.y1 } }, "Ink is cut exactly at the edge") else assertTrue(o.bounds.overlaps(r))
            if (smaller) assertTrue(d.objects(p1).size < 11, "Images and texts that are completely outside are deleted, $sides") else assertEquals(11, d.objects(p1).size)
            d.undo(note); assertEquals(before, d.notePicture(note), "One undo brings everything back, $sides")
        }
    }

    @Test fun `PAGE-5 an image stays while any part of it is visible`() {
        val d = SimDevice("d", { now })
        d.act(nodeDraft(note, Change.NodeCreate(NodeType.Note, null, "x")), Draft(note, p1, p1, Change.PageCreate("i", PageType.Custom, Edits.firstRect(PageType.Custom))))
        d.add("i", Content(image = Image(FileRef("h", 1, "png"), IntRect(5000, 5000, 8000, 7000))))
        d.act(Edits.resize(d.page(), d.objects(p1), IntRect(0, 0, 21000, 5001), d.seen)); assertEquals(listOf("i"), d.shown())
        d.act(Edits.resize(d.page(), d.objects(p1), IntRect(0, 0, 21000, 5000), d.seen)); assertEquals(emptyList(), d.shown())
    }

    @Test fun `PAGE-4 a slide can never be cut off`() {
        val d = SimDevice("d", { now }); val slide = SlideRef("f", 3, 14300, 8044); val rnd = Random(4)
        d.act(nodeDraft(note, Change.NodeCreate(NodeType.Note, null, "x")), Draft(note, p1, p1, Change.PageCreate("i", PageType.Slide, Edits.firstRect(PageType.Slide, slide), slide)))
        assertEquals(IntRect(-3100, -600, 17400, 18044), d.page().rect)
        repeat(3000) {
            val sides = listOf("n", "s", "e", "w", "nw", "ne", "sw", "se").random(rnd)
            val to = Edits.dragged(d.page(), sides, rnd.nextInt(-90000, 90000), rnd.nextInt(-90000, 90000)); assertTrue(to.contains(slide.rect), "$sides gives $to")
            if (it % 10 == 0) { d.act(Edits.resize(d.page(), emptyList(), to, d.seen)); assertTrue(d.page().rect.contains(slide.rect)) }
        }
        d.act(Draft(note, p1, p1, Change.PageRect(IntRect(100, 100, 200, 200), d.seen))); assertTrue(d.page().rect.contains(slide.rect), "Not even a wrong operation can do it")
    }

    @Test fun `PAGE-2 an endless page grows when something is written near the bottom`() {
        val p = PageState("p", "n").apply(tablet.act(Draft("n", "p", "p", Change.PageCreate("i", PageType.Endless, Edits.firstRect(PageType.Endless))))[0]).withRect(emptyList())
        assertNull(Edits.grown(p, 10000)); assertEquals(A4_HEIGHT + A4_HEIGHT / 2, Edits.grown(p, 29000)!!.y1)
    }

    @Test fun `PAGE-9 positions between others always exist and never repeat`() {
        val rnd = Random(3); val list = ArrayList<String>()
        repeat(3000) { i -> val at = if (i % 3 == 0) list.size else rnd.nextInt(list.size + 1); val s = Order.between(list.getOrNull(at - 1), list.getOrNull(at), "x"); list.add(at, s) }
        assertEquals(list.sorted(), list); assertEquals(list.size, list.toSet().size)
        assertTrue(list.maxOf { it.length } < 60, "Texts stay short: ${list.maxOf { it.length }}")
    }
}
