package app.notetaking.domain.model

import app.notetaking.domain.Ranges
import app.notetaking.domain.geometry.Affine
import app.notetaking.domain.geometry.IntRect
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import kotlinx.serialization.protobuf.ProtoPacked

typealias Id = String

/** Which device made an operation, and its number there. Unique for all time. */
@Serializable
data class OpId(@ProtoNumber(1) val device: String, @ProtoNumber(2) val seq: Long) {
    override fun toString() = "$device:$seq"
}

/**
 * Orders everything that happened, the same way on every device: by hybrid logical clock, then by device, then by number.
 * The clock is never earlier than anything the device had already seen, even when its wall clock is wrong.
 */
@Serializable
data class Stamp(@ProtoNumber(1) val time: Long, @ProtoNumber(2) val op: OpId) : Comparable<Stamp> {
    override fun compareTo(other: Stamp): Int {
        if (time != other.time) return time.compareTo(other.time)
        if (op.device != other.op.device) return op.device.compareTo(other.op.device)
        return op.seq.compareTo(other.op.seq)
    }
}

/** The hybrid logical clock: milliseconds in the upper bits and a counter in the lower 16. */
class HybridClock(private val nowMs: () -> Long, start: Long = 0) {
    var last = start; private set
    fun next(): Long { last = maxOf(last + 1, nowMs() shl 16); return last }
    fun saw(time: Long) { if (time > last) last = time }
    companion object { fun ms(time: Long) = time ushr 16 }
}

/**
 * One change. Everything in the app is made of these: they are written to the log, sent to the other device
 * and combined there. An operation never changes after it was made.
 */
@Serializable
class Op(
    @ProtoNumber(1) val id: OpId,
    @ProtoNumber(2) val time: Long,
    /** All operations of one user action share it. */
    @ProtoNumber(3) val group: Id,
    /** The note this belongs to, or empty for folders, lectures and everything outside notes. Quick sync sends one note only. */
    @ProtoNumber(4) val note: Id,
    @ProtoNumber(5) val target: Id,
    @ProtoNumber(6) val kind: Int,
    @ProtoNumber(7) val payload: ByteArray,
    @ProtoNumber(8) val version: Int = 1,
    /** The page this belongs to, for everything on a page and for the page itself. */
    @ProtoNumber(9) val page: Id = "",
) {
    val stamp get() = Stamp(time, id)

    /** Null when a newer app made this operation. It is kept and passed on, but cannot be shown. */
    @Transient val change: Change? by lazy(LazyThreadSafetyMode.PUBLICATION) { Change.decode(kind, payload) }

    override fun toString() = "$id@$time ${change ?: "kind $kind"} -> $target"
}

@Serializable class OpBatch(@ProtoNumber(1) val ops: List<Op> = emptyList())

enum class NodeType { Folder, Lecture, Note, Pdf, Recording, AiNote, Shape }
enum class PageType { A4, Endless, Custom, Slide }

/** An imported file, named by its content. The original is never changed. */
@Serializable
data class FileRef(
    @ProtoNumber(1) val hash: String, @ProtoNumber(2) val size: Long, @ProtoNumber(3) val extension: String,
    /** PDF pages */ @ProtoNumber(4) val pages: Int = 0,
    /** Recording length */ @ProtoNumber(5) val durationMs: Long = 0,
)

@Serializable
data class SlideRef(@ProtoNumber(1) val file: String, @ProtoNumber(2) val index: Int, @ProtoNumber(3) val width: Int, @ProtoNumber(4) val height: Int) {
    val rect get() = IntRect(0, 0, width, height)
}

/** Part of a text with one look. Lists are ordinary lines that start with a bullet or a number. */
@Serializable
data class Span(@ProtoNumber(1) val from: Int, @ProtoNumber(2) val to: Int, @ProtoNumber(3) val bold: Boolean = false, @ProtoNumber(4) val italic: Boolean = false, @ProtoNumber(5) val color: Int = 0, @ProtoNumber(6) val size: Int = 0)

@Serializable
data class RichText(
    @ProtoNumber(1) val text: String = "", @ProtoNumber(2) val spans: List<Span> = emptyList(),
    /** Letter height in 1/100 mm */ @ProtoNumber(3) val size: Int = 430, @ProtoNumber(4) val color: Int = 0xFF1B2233.toInt(),
)

/** What an object is. It never changes; everything that can change has its own operation. */
@Serializable
data class Content(
    @ProtoNumber(1) val ink: Ink? = null, @ProtoNumber(2) val shape: Shape? = null,
    @ProtoNumber(3) val image: Image? = null, @ProtoNumber(4) val text: TextBox? = null,
)
@Serializable data class Ink(@ProtoNumber(1) val color: Int, @ProtoNumber(2) val points: Bytes, @ProtoNumber(3) val writtenMs: Long)
/** [corners]: x, y pairs. What they mean depends on [kind], see ShapeLibrary. */
@Serializable data class Shape(@ProtoNumber(1) val kind: String, @ProtoNumber(2) @ProtoPacked val corners: List<Int>, @ProtoNumber(3) val color: Int, @ProtoNumber(4) val width: Int)
@Serializable data class Image(@ProtoNumber(1) val file: FileRef, @ProtoNumber(2) val rect: IntRect)
/** [height]: as measured on the screen, or 0 when nobody has measured it yet. */
@Serializable data class TextBox(@ProtoNumber(1) val x: Int, @ProtoNumber(2) val y: Int, @ProtoNumber(3) val width: Int, @ProtoNumber(4) val text: RichText, @ProtoNumber(5) val height: Int = 0) {
    companion object { /** Space between the edge of the box and the text. */ const val PAD_X = 330; const val PAD_Y = 280; const val DEFAULT_WIDTH = 7400 }
}

/** Bytes that are compared by content. */
@Serializable
class Bytes(@ProtoNumber(1) val data: ByteArray) {
    override fun equals(other: Any?) = other is Bytes && data.contentEquals(other.data)
    override fun hashCode() = data.contentHashCode()
    override fun toString() = "${data.size} bytes"
}

@Serializable class Seen(@ProtoNumber(1) val devices: Map<String, Ranges> = emptyMap()) {
    operator fun contains(op: OpId) = devices[op.device]?.contains(op.seq) == true
    /** With gaps, a device knows for example that something was restored but not that it had been deleted. It must not purge then. */
    val hasGaps get() = devices.values.any { it.count > 1 || (it.count == 1 && it.ends[0] != 1L) }
    fun union(o: Seen) = Seen((devices.keys + o.devices.keys).associateWith { (devices[it] ?: Ranges.EMPTY).union(o.devices[it] ?: Ranges.EMPTY) })
}

/** The kinds of operations. Numbers and fields may be added but never changed: old logs must stay readable. */
@Serializable
sealed interface Change {
    // ---- folders, lectures, notes, PDFs, recordings, AI notes, saved shapes
    @Serializable data class NodeCreate(
        @ProtoNumber(1) val type: NodeType, @ProtoNumber(2) val parent: Id?, @ProtoNumber(3) val name: String, @ProtoNumber(4) val color: String? = null,
        @ProtoNumber(5) val prompt: String? = null, @ProtoNumber(6) val file: FileRef? = null, @ProtoNumber(7) val createdMs: Long = 0,
        @ProtoNumber(8) val text: String? = null, /** Saved shapes */ @ProtoNumber(9) val objects: List<Content> = emptyList(),
    ) : Change
    @Serializable data class NodeName(@ProtoNumber(1) val name: String) : Change
    @Serializable data class NodeMove(@ProtoNumber(1) val parent: Id?) : Change
    @Serializable data class NodeColor(@ProtoNumber(1) val color: String) : Change
    /** Null removes the prompt. */
    @Serializable data class NodePrompt(@ProtoNumber(1) val prompt: String?) : Change

    /** The place of a folder among the others in [parent] (ORG-7). It no longer counts when the folder is moved somewhere else. */
    @Serializable data class NodeOrder(@ProtoNumber(1) val parent: Id?, @ProtoNumber(2) val order: String) : Change

    /** To the bin and back, for nodes and pages. [atMs] is only for showing. [quiet]: an undone "add page", not listed while empty.
     * [seen]: what the deleting device knew. A device with work in it that is not in there asks its user (SYNC3-9). Null before version 3.1. */
    @Serializable data class Bin(@ProtoNumber(1) val binned: Boolean, @ProtoNumber(2) val atMs: Long, @ProtoNumber(3) val quiet: Boolean = false, @ProtoNumber(4) val seen: Seen? = null) : Change
    /**
     * Gone for good. Every operation in [seen] that belongs to the target is void from now on, on every device.
     * [seen] must not have gaps. Work that is not in [seen] was unknown to the deleting device; its author brings the item back (BIN-5).
     */
    @Serializable data class Purge(@ProtoNumber(1) val seen: Seen = Seen()) : Change

    // ---- pages
    @Serializable data class PageCreate(
        @ProtoNumber(1) val order: String, @ProtoNumber(2) val type: PageType, @ProtoNumber(3) val rect: IntRect, @ProtoNumber(4) val slide: SlideRef? = null,
    ) : Change
    @Serializable data class PageOrder(@ProtoNumber(1) val order: String) : Change
    @Serializable data class PageKind(@ProtoNumber(1) val type: PageType) : Change
    /** [seen]: which operations this device knew, so that unseen writing outside can make the page grow again (MERGE-6). */
    @Serializable data class PageRect(@ProtoNumber(1) val rect: IntRect, @ProtoNumber(2) val seen: Seen = Seen()) : Change

    // ---- objects on a page
    /** The page is in [Op.page]. [pageRect]: the operation that had set the size of the page when this was made, or null for its first size. */
    @Serializable data class ObjectAdd(
        /** Drawing order */ @ProtoNumber(2) val z: Long, @ProtoNumber(3) val content: Content,
        @ProtoNumber(4) val transform: Affine = Affine.IDENTITY, @ProtoNumber(5) val erased: Ranges = Ranges.EMPTY, @ProtoNumber(6) val pageRect: OpId? = null,
        /** Versions of the text that this one stands for, when something purged is brought back. */ @ProtoNumber(7) val replaces: List<OpId> = emptyList(),
    ) : Change
    /** [texts]: the versions of the text that this device knew. A newer one survives (MERGE-5). */
    @Serializable data class ObjectDelete(@ProtoNumber(1) val texts: List<OpId> = emptyList()) : Change
    /** Takes back deletions and erasures. Only undo and version history make this. */
    @Serializable data class ObjectRestore(@ProtoNumber(1) val ops: List<OpId>) : Change
    @Serializable data class ObjectErase(@ProtoNumber(1) val ranges: Ranges) : Change
    @Serializable data class ObjectMove(@ProtoNumber(1) val transform: Affine, @ProtoNumber(2) val pageRect: OpId? = null) : Change
    /** New corners, color or thickness of a shape, or a new place and width of a text box. Null keeps the old value. */
    @Serializable data class ObjectShape(@ProtoNumber(1) val shape: Shape? = null, @ProtoNumber(2) val box: IntRect? = null, @ProtoNumber(3) val pageRect: OpId? = null) : Change
    /** [replaces]: the versions this one was made from. Text boxes and AI notes. */
    @Serializable data class TextSet(@ProtoNumber(1) val text: RichText, @ProtoNumber(2) val replaces: List<OpId> = emptyList()) : Change

    companion object {
        private class Kind<T : Change>(val number: Int, val type: kotlin.reflect.KClass<T>, val serializer: KSerializer<T>) {
            @Suppress("UNCHECKED_CAST") fun encode(c: Change) = ProtoBuf.encodeToByteArray(serializer, c as T)
        }
        private val KINDS: List<Kind<*>> = listOf(
            Kind(1, NodeCreate::class, NodeCreate.serializer()), Kind(2, NodeName::class, NodeName.serializer()), Kind(3, NodeMove::class, NodeMove.serializer()),
            Kind(4, NodeColor::class, NodeColor.serializer()), Kind(5, NodePrompt::class, NodePrompt.serializer()), Kind(6, Bin::class, Bin.serializer()),
            Kind(7, Purge::class, Purge.serializer()), Kind(8, NodeOrder::class, NodeOrder.serializer()),
            Kind(10, PageCreate::class, PageCreate.serializer()), Kind(11, PageOrder::class, PageOrder.serializer()), Kind(12, PageKind::class, PageKind.serializer()), Kind(13, PageRect::class, PageRect.serializer()),
            Kind(20, ObjectAdd::class, ObjectAdd.serializer()), Kind(21, ObjectDelete::class, ObjectDelete.serializer()), Kind(22, ObjectRestore::class, ObjectRestore.serializer()),
            Kind(23, ObjectErase::class, ObjectErase.serializer()), Kind(24, ObjectMove::class, ObjectMove.serializer()), Kind(25, ObjectShape::class, ObjectShape.serializer()), Kind(26, TextSet::class, TextSet.serializer()),
            Kind(9, SubjectMark::class, SubjectMark.serializer()), Kind(14, SubjectLimit::class, SubjectLimit.serializer()), Kind(15, PromptOf::class, PromptOf.serializer()),
            Kind(16, QueueIn::class, QueueIn.serializer()), Kind(17, QueuePlace::class, QueuePlace.serializer()), Kind(18, QueueStart::class, QueueStart.serializer()), Kind(19, DeckReset::class, DeckReset.serializer()), Kind(27, SourceKey::class, SourceKey.serializer()), Kind(28, PromptFile::class, PromptFile.serializer()),
            Kind(30, ItemCreate::class, ItemCreate.serializer()), Kind(31, ItemBin::class, ItemBin.serializer()), Kind(32, ImportCreate::class, ImportCreate.serializer()), Kind(33, ImportBin::class, ImportBin.serializer()),
            Kind(34, AnswerAdd::class, AnswerAdd.serializer()), Kind(35, AnswerUpdate::class, AnswerUpdate.serializer()), Kind(36, StudyTime::class, StudyTime.serializer()), Kind(37, StudyGoal::class, StudyGoal.serializer()),
        )
        private val byNumber = KINDS.associateBy { it.number }
        private val byType = KINDS.associateBy { it.type }

        fun kindOf(c: Change) = byType.getValue(c::class).number
        fun encode(c: Change) = byType.getValue(c::class).encode(c)
        fun decode(kind: Int, payload: ByteArray): Change? = byNumber[kind]?.let { ProtoBuf.decodeFromByteArray(it.serializer, payload) }
        val TREE_KINDS = setOf(1, 3)
        /** What belongs to questions, answers and time, not to a folder, lecture or page. */
        val STUDY_KINDS = 30..37
        /** Not work that would bring back a lecture that was deleted for good elsewhere (BIN-5): its place in the queue, answers and such, but new questions are. */
        val QUIET_KINDS = setOf(16, 17, 18, 19, 27) + STUDY_KINDS - 30
        val KNOWN: Set<Int> = byNumber.keys
        /** Kinds that came after version 0.11. An older version keeps such operations without understanding them, so they are looked at again after an update. */
        val LATER = setOf(8, 9, 14, 15, 16, 17, 18, 19, 27, 28) + STUDY_KINDS
    }
}

/** A change that has not been given a number and a time yet. */
class Draft(val note: Id, val page: Id, val target: Id, val change: Change)

fun nodeDraft(target: Id, change: Change) = Draft("", "", target, change)
fun pageDraft(p: PageState, change: Change) = Draft(p.note, p.id, p.id, change)
fun objectDraft(o: ObjectState, change: Change) = Draft(o.note, o.page, o.id, change)

/** Gives drafts their number and time. There is exactly one per device. */
class OpMaker(val device: String, private val clock: HybridClock, nextSeq: Long) {
    var nextSeq = nextSeq; private set
    fun make(drafts: List<Draft>, group: Id): List<Op> = drafts.map { Op(OpId(device, nextSeq++), clock.next(), group, it.note, it.target, Change.kindOf(it.change), Change.encode(it.change), page = it.page) }
    fun saw(ops: List<Op>) { for (o in ops) clock.saw(o.time) }
}
