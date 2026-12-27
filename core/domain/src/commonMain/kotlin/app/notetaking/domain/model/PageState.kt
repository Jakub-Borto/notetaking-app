package app.notetaking.domain.model

import app.notetaking.domain.Ranges
import app.notetaking.domain.edit.Edits
import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect
import app.notetaking.domain.ink.InkCodec
import app.notetaking.domain.ink.InkPoints
import app.notetaking.domain.shape.ShapeLibrary
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable data class RectSet(@ProtoNumber(1) val rect: IntRect, @ProtoNumber(2) val seen: Seen? = null)

@Serializable
data class PageState(
    @ProtoNumber(1) val id: Id,
    @ProtoNumber(2) val note: Id = "",
    @ProtoNumber(3) val made: Latest<Change.PageCreate>? = null,
    @ProtoNumber(4) val orderSet: Latest<String>? = null,
    @ProtoNumber(5) val typeSet: Latest<PageType>? = null,
    @ProtoNumber(6) val rectSet: Latest<RectSet>? = null,
    @ProtoNumber(7) val bin: Latest<Change.Bin>? = null,
    /** The size that is shown: what was set, plus writing that the other device had not seen. Kept up to date by the reducer. */
    @ProtoNumber(8) val rect: IntRect = IntRect(0, 0, 0, 0),
) {
    val exists get() = made != null
    val isBinned get() = bin?.value?.binned == true
    val isShown get() = exists && !isBinned
    val order get() = orderSet?.value ?: ""
    val type get() = if (isBoard) PageType.Custom else typeSet?.value ?: PageType.A4
    /**
     * A whiteboard: made with a size that no other page can have (PAGE-15). Version 0.11 shows it as a very large custom page.
     * Its size never changes, whatever another version of the app says.
     */
    val isBoard get() = made?.value?.rect == Edits.BOARD
    val slide get() = made?.value?.slide
    /** A page of an imported PDF, exactly as large as the PDF page was made (PDF-12). Slides from the slide panel have space around them, which can be changed. */
    val isFixed get() = slide != null && made?.value?.rect == slide?.rect
    /** The operation that set the size, for [Change.ObjectAdd.pageRect]. */
    val rectOp get() = rectSet?.stamp?.op

    fun apply(op: Op): PageState {
        val s = op.stamp
        val p = if (note.isEmpty() && op.note.isNotEmpty()) copy(note = op.note) else this
        return when (val c = op.change) {
            is Change.PageCreate -> p.copy(made = newer(made, c, s), orderSet = newer(orderSet, c.order, s), typeSet = newer(typeSet, c.type, s), rectSet = newer(rectSet, RectSet(c.rect), s))
            is Change.PageOrder -> p.copy(orderSet = newer(orderSet, c.order, s))
            is Change.PageKind -> p.copy(typeSet = newer(typeSet, c.type, s))
            is Change.PageRect -> p.copy(rectSet = newer(rectSet, RectSet(c.rect, c.seen), s))
            is Change.Bin -> p.copy(bin = newer(bin, c, s))
            else -> p
        }
    }

    /** True when [o] was placed without knowing the current size, by a device whose work that size did not know either. */
    fun isUnseen(o: ObjectState): Boolean {
        val set = rectSet ?: return false
        val placed = o.placed ?: return false
        return placed.stamp.op.device != set.stamp.op.device && placed.value != set.stamp.op.toString() && set.value.seen?.contains(placed.stamp.op) != true
    }

    /** MERGE-6 and PAGE-4: the size that was set, grown by unseen writing and never smaller than the slide. */
    fun withRect(objects: Iterable<ObjectState>): PageState {
        if (isBoard) return if (rect == Edits.BOARD) this else copy(rect = Edits.BOARD)
        var r = rectSet?.value?.rect ?: return this
        slide?.let { r = r.union(it.rect) }
        for (o in objects) if (o.isShown && isUnseen(o)) r = r.union(o.bounds)
        return if (r == rect) this else copy(rect = r)
    }

    companion object { val PAGE_ORDER = compareBy<PageState>({ it.order }, { it.id }) }
}

/** Ink, a shape, an image or a text box. */
@Serializable
data class ObjectState(
    @ProtoNumber(1) val id: Id,
    @ProtoNumber(2) val note: Id = "",
    @ProtoNumber(3) val page: Id = "",
    @ProtoNumber(4) val z: Long = 0,
    /** The operation that holds the content. The content itself is stored once, in the log. */
    @ProtoNumber(5) val added: Stamp? = null,
    @Transient val content: Content? = null,
    @ProtoNumber(6) val move: Latest<Affine>? = null,
    @ProtoNumber(7) val shapeSet: Latest<Change.ObjectShape>? = null,
    /** Who placed it last, and which page size they knew. */
    @ProtoNumber(8) val placed: Latest<String>? = null,
    @ProtoNumber(9) val text: TextState = TextState(),
    /** Deletions with the text versions they knew, erased parts, and which of both were taken back. */
    @ProtoNumber(10) val deletes: Map<OpId, Texts> = emptyMap(),
    @ProtoNumber(11) val erases: Map<OpId, Ranges> = emptyMap(),
    @ProtoNumber(12) val restored: Set<OpId> = emptySet(),
) {
    @Serializable data class Texts(@ProtoNumber(1) val known: List<OpId> = emptyList())

    val transform get() = move?.value ?: Affine.IDENTITY
    val erased: Ranges by lazy(LazyThreadSafetyMode.PUBLICATION) { erases.filterKeys { it !in restored }.values.fold(Ranges.EMPTY, Ranges::union) }
    val shape: Shape? get() = shapeSet?.value?.shape ?: content?.shape

    /** Deleted, unless a text box was edited in a way the deleting device had not seen. */
    val isDeleted get() = deletes.any { (op, t) -> op !in restored && text.versions.keys.all { it in t.known } }
    val isShown get() = content != null && !isDeleted
    val activeDeletes get() = deletes.keys.filter { it !in restored }

    fun apply(op: Op): ObjectState {
        val s = op.stamp
        val o = if (page.isEmpty()) copy(note = op.note, page = op.page) else this
        fun rectName(id: OpId?) = id?.toString() ?: ""
        return when (val c = op.change) {
            is Change.ObjectAdd -> o.copy(
                z = if (added == null || s > added) c.z else z,
                content = if (added == null || s > added) c.content else content, added = if (added == null || s > added) s else added,
                move = newer(move, c.transform, s), placed = newer(placed, rectName(c.pageRect), s),
                erases = if (c.erased.isEmpty) erases else erases + (op.id to c.erased),
                text = c.content.text?.let { text.apply(op.id, it.text, s, c.replaces) } ?: text,
            )
            is Change.ObjectDelete -> o.copy(deletes = deletes + (op.id to Texts(c.texts)))
            is Change.ObjectErase -> o.copy(erases = erases + (op.id to c.ranges))
            is Change.ObjectRestore -> o.copy(restored = restored + c.ops)
            is Change.ObjectMove -> o.copy(move = newer(move, c.transform, s), placed = newer(placed, rectName(c.pageRect), s))
            is Change.ObjectShape -> o.copy(shapeSet = newer(shapeSet, c, s), placed = newer(placed, rectName(c.pageRect), s))
            is Change.TextSet -> o.copy(text = text.apply(op.id, c.text, s, c.replaces))
            else -> o
        }
    }

    // ---- what it looks like

    /** The points of ink, before the transform and without what was erased. */
    val inkPoints: InkPoints? by lazy(LazyThreadSafetyMode.PUBLICATION) { content?.ink?.let { InkCodec.decode(it.points.data) } }

    /** Every line of this object: ink has one, shapes can have several. Erased places refer to these, one after the other. */
    val lines: List<InkPoints> by lazy(LazyThreadSafetyMode.PUBLICATION) { inkPoints?.let(::listOf) ?: shape?.let(ShapeLibrary::lines) ?: emptyList() }

    /** Where a text box is and how wide, or where an image is. */
    val box: IntRect? get() = shapeSet?.value?.box ?: content?.image?.rect ?: content?.text?.let { IntRect(it.x, it.y, it.x + it.width, it.y + if (it.height > 0) it.height else textHeight(text.sorted.firstOrNull()?.value ?: it.text, it.width)) }

    /** The box around it on the page. For text it is an estimate until the screen has measured it. */
    val bounds: IntRect by lazy(LazyThreadSafetyMode.PUBLICATION) {
        // Two versions of a text stand next to each other.
        val versions = if (content?.text != null) text.sorted.size else 1
        val own = box?.let { if (versions > 1) it.copy(x1 = it.x0 + (it.width + VERSION_GAP) * versions - VERSION_GAP) else it } ?: lines.map { it.bounds }.reduceOrNull(IntRect::union) ?: IntRect(0, 0, 0, 0)
        transform.bounds(own)
    }

    /** Where it lines up with other things: the middle of its outline, not the outer edge of the line. */
    val snapBox: IntRect by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (shape == null) bounds else transform.bounds(IntRect(lines.minOf { it.x.min() }, lines.minOf { it.y.min() }, lines.maxOf { it.x.max() }, lines.maxOf { it.y.max() }))
    }

    override fun toString() = "Object $id${if (isDeleted) " deleted" else ""}"

    companion object {
        val DRAW_ORDER = compareBy<ObjectState>({ it.z }, { it.added?.time ?: 0 }, { it.id })
        const val VERSION_GAP = 300
        /** A careful guess: letters are about half as wide as high, lines 1.4 times as high as the letters. */
        fun textHeight(t: RichText, width: Int): Int {
            val perLine = maxOf(1, (width - 2 * TextBox.PAD_X) * 2 / t.size)
            return t.text.split('\n').sumOf { maxOf(1, (it.length + perLine - 1) / perLine) } * t.size * 7 / 5 + 2 * TextBox.PAD_Y
        }
    }
}
