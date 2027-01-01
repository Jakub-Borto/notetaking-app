package app.notetaking.testkit

import app.notetaking.domain.edit.Edits
import app.notetaking.domain.edit.toErase
import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.InkCodec
import app.notetaking.domain.ink.InkCut
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.merge.MemoryTables
import app.notetaking.domain.model.*
import app.notetaking.domain.shape.ShapeLibrary
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

fun stroke(vararg xyw: Int, color: Int = 1) = Content(ink = Ink(color, Bytes(InkCodec.encode(InkPoints.of(*xyw))), 0))
fun textBox(x: Int, y: Int, text: String, width: Int = 6000) = Content(text = TextBox(x, y, width, RichText(text)))

/** Does what a user could do, at random. */
class RandomUser(private val d: SimDevice, private val rnd: Random) {
    private fun <T> List<T>.any1(): T? = if (isEmpty()) null else this[rnd.nextInt(size)]
    private fun word() = "w" + rnd.nextInt(1000)

    private fun ink(r: IntRect): Content {
        var x = rnd.nextInt(r.x0, r.x1); var y = rnd.nextInt(r.y0, r.y1); val a = rnd.nextDouble(6.0)
        val n = rnd.nextInt(1, 14)
        return Content(ink = Ink(rnd.nextInt(3), Bytes(InkCodec.encode(InkPoints(
            IntArray(n) { x = (x + 300 * cos(a + it * .3)).toInt().coerceIn(r.x0, r.x1); x }, IntArray(n) { y = (y + 300 * sin(a + it * .3)).toInt().coerceIn(r.y0, r.y1); y }, IntArray(n) { rnd.nextInt(20, 90) }))), 0))
    }

    fun outside() {
        val nodes = d.nodes(); val folders = nodes.filter { it.type == NodeType.Folder }
        when (rnd.nextInt(20)) {
            in 16..19 -> study()
            0, 1 -> d.act(nodeDraft(d.newId(), Change.NodeCreate(NodeType.Folder, folders.any1()?.id, word(), "blue")))
            2 -> d.act(nodeDraft(d.newId(), Change.NodeCreate(NodeType.Lecture, folders.any1()?.id, word())))
            3, 4 -> { val id = d.newId(); d.act(nodeDraft(id, Change.NodeCreate(NodeType.Note, nodes.filter { it.type != NodeType.Note }.any1()?.id, word())), Draft(id, "p$id", "p$id", if (rnd.nextInt(5) == 0) Change.PageCreate("i", PageType.Custom, Edits.BOARD) else Change.PageCreate("i", PageType.A4, Edits.firstRect(PageType.A4)))) }
            5 -> nodes.any1()?.let { d.act(nodeDraft(it.id, Change.NodeName(word()))) }
            6, 7 -> nodes.any1()?.let { d.act(nodeDraft(it.id, Change.NodeMove(folders.any1()?.id))) }
            8 -> folders.any1()?.let { d.act(nodeDraft(it.id, Change.NodeColor(word()))) }
            9 -> nodes.any1()?.let { d.act(nodeDraft(it.id, Change.NodePrompt(if (rnd.nextBoolean()) word() else null))) }
            10, 11 -> nodes.any1()?.let { d.act(nodeDraft(it.id, Change.Bin(rnd.nextInt(3) > 0, 0))) }
            12 -> nodes.filter { it.type == NodeType.AiNote }.any1()?.let { d.act(nodeDraft(it.id, Change.TextSet(RichText(word()), it.text.versions.keys.toList()))) } ?: d.act(nodeDraft(d.newId(), Change.NodeCreate(NodeType.AiNote, folders.any1()?.id, word(), text = word())))
            13 -> purge()
            14 -> folders.any1()?.let { f -> val beside = folders.filter { it.parent == f.parent }.mapNotNull { it.order }.sorted(); val i = rnd.nextInt(beside.size + 1); val a = beside.getOrNull(i - 1); val b = beside.getOrNull(i); if (a == null || b == null || a < b) d.act(nodeDraft(f.id, Change.NodeOrder(f.parent, Order.between(a, b, d.name)))) }
            else -> inside()
        }
    }

    /** What a user can do in Study. */
    private fun study() {
        val nodes = d.nodes(); val m = d.t as? MemoryTables ?: return; val now = d.clock(); val lecture = nodes.filter { it.type == NodeType.Lecture }.any1()
        val items = m.items.values.filter { it.exists }; val item = items.any1(); fun about(i: ItemState, c: StudyChange) = d.act(Draft(i.lecture, "", i.id, c))
        when (rnd.nextInt(16)) {
            0 -> nodes.filter { it.type == NodeType.Folder }.any1()?.let { d.act(nodeDraft(it.id, if (rnd.nextInt(3) > 0) SubjectMark(rnd.nextInt(4) > 0) else SubjectLimit(rnd.nextInt(100)))) }
            1 -> nodes.any1()?.let { d.act(nodeDraft(it.id, PromptOf(rnd.nextInt(1, 3), if (rnd.nextInt(3) > 0) word() else null)), nodeDraft(it.id, if (rnd.nextInt(3) > 0) PromptFile(rnd.nextInt(3), word() + ".md", word()) else PromptFile(rnd.nextInt(3)))) }
            2 -> lecture?.let { d.act(nodeDraft(it.id, QueueIn(rnd.nextInt(3) > 0, now, rnd.nextBoolean())), nodeDraft(it.id, QueuePlace(nodes.any1()!!.id, word()))) }
            3 -> lecture?.let { d.act(nodeDraft(it.id, QueueStart(now))) }
            4 -> lecture?.let { l -> val old = l.resets.values.toList().any1()?.value; d.act(nodeDraft(l.id, if (old != null && rnd.nextBoolean()) old.copy(undone = true) else DeckReset(d.newId(), rnd.nextInt(2), now))) }
            5 -> lecture?.let { d.act(nodeDraft(it.id, SourceKey("slides-${rnd.nextInt(3)}", listOf(KeyPart(word(), 0, rnd.nextInt(1, 9)))))) }
            6, 7 -> lecture?.let { l -> val id = d.newId(); d.act(listOf(Draft(l.id, "", id, ImportCreate(word(), now, 2))) + List(2) { k -> Draft(l.id, "", d.newId(), ItemCreate(id, rnd.nextInt(1, 8), word(), ItemContent(word(), word()), now, k, pictures = mapOf("img/a.png" to FileRef("pic${rnd.nextInt(5)}", 1, "png")))) }) }
            8, 9, 10 -> item?.let { about(it, AnswerAdd(d.newId(), now, 60, rnd.nextInt(5), if (rnd.nextInt(4) == 0) rnd.nextInt(11) else -1, word())) }
            11 -> m.answers.values.filter { it.exists }.any1()?.let { a -> d.act(Draft(a.lecture, "", a.item, when (rnd.nextInt(3)) { 0 -> AnswerUpdate(a.id, Grade(rnd.nextInt(11), model = word())); 1 -> AnswerUpdate(a.id, score = rnd.nextInt(11)); else -> AnswerUpdate(a.id, waits = true) })) }
            12 -> item?.let { about(it, ItemBin(rnd.nextInt(3) > 0, now)) }
            13 -> m.imports.values.filter { it.exists }.any1()?.let { d.act(Draft(it.lecture, "", it.id, ImportBin(rnd.nextInt(3) > 0, now))) }
            14 -> if (!d.seen.hasGaps) items.filter { it.isBinned }.any1()?.let { d.act(nodeDraft(it.id, Change.Purge(d.seen))) }
            else -> if (rnd.nextBoolean()) d.act(nodeDraft(d.newId(), StudyTime(lecture?.id ?: "gone", now, now + rnd.nextLong(100_000), 60, rnd.nextInt(-1, 2)))) else d.act(nodeDraft(StudyGoal.TARGET, StudyGoal(rnd.nextInt(1, 48) * 5)))
        }
    }

    /** What happens after 30 days: everything inside goes with it. */
    fun purge() {
        if (d.seen.hasGaps) return
        val nodes = d.nodes()
        val binned = nodes.filter { it.isBinned }.any1()
        if (binned != null && rnd.nextBoolean()) {
            val all = LinkedHashSet<Id>().apply { add(binned.id) }
            do { val more = nodes.filter { it.parent in all && it.id !in all }.map { it.id }; all += more } while (more.isNotEmpty())
            val seen = d.seen
            d.act(all.map { nodeDraft(it, Change.Purge(seen)) })
        } else nodes.filter { it.type == NodeType.Note }.flatMap { d.t.pagesOf(it.id) }.filter { it.exists && it.isBinned }.any1()?.let { d.act(pageDraft(it, Change.Purge(d.seen))) }
    }

    fun inside(only: Id? = null) {
        val note = only ?: d.nodes().filter { it.type == NodeType.Note }.any1()?.id ?: return
        val pages = d.pages(note); val page = pages.any1()
        if (page == null) { val id = d.newId(); d.act(Draft(note, id, id, Change.PageCreate(Order.between(null, null, d.name), PageType.Custom, Edits.firstRect(PageType.Custom))), note = note); return }
        val objects = d.objects(page.id); val o = objects.any1()
        val settle = Edits.settle(page, d.seen)
        fun add(c: Content) = d.act(settle + Draft(note, page.id, d.newId(), Change.ObjectAdd(rnd.nextLong(1000), c, pageRect = page.rectOp)), note)
        val r = page.rect
        when (rnd.nextInt(22)) {
            0, 1, 2, 3, 4 -> add(ink(r))
            5 -> add(Content(shape = Shape(ShapeLibrary.SETS.flatMap { it.shapes }.any1()!!.let { it.key }, emptyList(), 1, 40).let { s -> s.copy(corners = ShapeLibrary.place(ShapeLibrary.kind(s.kind)!!, r.x0 + 500, r.y0 + 500, r.x0 + 1900, r.y0 + 1500)) }))
            6 -> add(textBox(rnd.nextInt(r.x0, r.x1), rnd.nextInt(r.y0, r.y1), word()))
            7 -> { val x = rnd.nextInt(r.x0, r.x1); val y = rnd.nextInt(r.y0, r.y1); add(Content(image = Image(FileRef("h", 1, "png"), IntRect(x, y, x + 3000, y + 2000)))) }
            8, 9, 10 -> { // the eraser
                val x = o?.bounds?.centerX?.toDouble() ?: return; val y = o.bounds.centerY.toDouble(); val radius = rnd.nextDouble(50.0, 900.0)
                val eraser = InkCut.eraser(x, y, x + 200, y, radius)
                d.act(objects.filter { it.box == null }.flatMap { Edits.erase(it, it.toErase(radius / 3, eraser)) }.ifEmpty { return }, note)
            }
            11 -> o?.let { d.act(listOf(Edits.delete(it)), note) }
            12, 13 -> o?.let { d.act(Edits.transform(objects.filter { rnd.nextInt(3) == 0 } + it, if (rnd.nextBoolean()) Affine.move(rnd.nextInt(-3000, 3000).toDouble(), rnd.nextInt(-3000, 3000).toDouble()) else Affine.rotate(rnd.nextDouble(6.0), 3000.0, 3000.0), page).distinctBy { it.target }, note) }
            14 -> objects.filter { it.content?.text != null }.any1()?.let { d.act(listOf(objectDraft(it, Change.TextSet(RichText(word()), it.text.versions.keys.toList()))), note) }
            15, 16 -> if (page.type == PageType.Custom) { // resizing, from any side
                val to = Edits.dragged(page, listOf("n", "s", "e", "w", "ne", "sw", "nw", "se").any1()!!, rnd.nextInt(-9000, 9000), rnd.nextInt(-9000, 9000))
                d.act(Edits.resize(page, objects, to, d.seen), note)
            } else d.act(Edits.changeType(page, objects, PageType.Custom, d.seen), note)
            17 -> { val id = d.newId(); val i = pages.indexOf(page); d.act(listOf(Draft(note, id, id, Change.PageCreate(Order.between(page.order, pages.getOrNull(i + 1)?.order?.takeIf { it > page.order }, d.name), PageType.entries[rnd.nextInt(3)], Edits.firstRect(PageType.A4)))), note) }
            18 -> d.act(listOf(pageDraft(page, Change.PageOrder(Order.between(pages.last().order, null, d.name)))), note)
            19 -> if (pages.size > 1) d.act(listOf(pageDraft(page, Change.Bin(true, 0))), note)
            20 -> d.undo(note)
            21 -> d.redo(note)
        }
    }
}
