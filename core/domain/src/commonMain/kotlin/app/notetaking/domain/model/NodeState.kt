package app.notetaking.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/** One value of which the newest wins. */
@Serializable
data class Latest<T>(@ProtoNumber(1) val value: T, @ProtoNumber(2) val stamp: Stamp)

/** Protobuf cannot store a missing value inside a generic class, so optional texts are wrapped. */
@Serializable data class Maybe(@ProtoNumber(1) val value: String? = null)

internal fun <T> newer(old: Latest<T>?, value: T, stamp: Stamp): Latest<T> = if (old == null || stamp > old.stamp) Latest(value, stamp) else old

/** A text of which both devices may have made their own version (MERGE-5). */
@Serializable
data class TextState(
    /** Every version that no other version has replaced. More than one means that a choice is needed. */
    @ProtoNumber(1) val versions: Map<OpId, Latest<RichText>> = emptyMap(),
    @ProtoNumber(2) val replaced: Set<OpId> = emptySet(),
) {
    fun apply(op: OpId, text: RichText, stamp: Stamp, replaces: List<OpId>): TextState {
        val gone = replaced + replaces
        val all = if (op in gone) versions else versions + (op to Latest(text, stamp))
        return TextState(all.filterKeys { it !in gone }, gone)
    }
    /** Newest first. The same text written on both devices is not a conflict. */
    val sorted get() = versions.values.sortedByDescending { it.stamp }.distinctBy { it.value }
}

/** A folder, lecture, note, PDF, recording, AI note or saved shape. */
@Serializable
data class NodeState(
    @ProtoNumber(1) val id: Id,
    @ProtoNumber(2) val made: Latest<Change.NodeCreate>? = null,
    @ProtoNumber(3) val nameSet: Latest<String>? = null,
    @ProtoNumber(4) val colorSet: Latest<String>? = null,
    @ProtoNumber(5) val promptSet: Latest<Maybe>? = null,
    @ProtoNumber(6) val bin: Latest<Change.Bin>? = null,
    @ProtoNumber(7) val text: TextState = TextState(),
    /** Where it is, after ignoring moves that would make a loop. Kept up to date by the reducer. */
    @ProtoNumber(8) val parent: Id? = null,
    /** The newest change to it or, for a note, inside it. */
    @ProtoNumber(9) val changed: Long = 0,
    @ProtoNumber(10) val orderSet: Latest<Change.NodeOrder>? = null,
    // ---- Study. Of a folder:
    @ProtoNumber(11) val subjectSet: Latest<SubjectMark>? = null,
    @ProtoNumber(12) val limitSet: Latest<SubjectLimit>? = null,
    // Of a folder or lecture:
    @ProtoNumber(13) val quizPromptSet: Latest<PromptOf>? = null,
    @ProtoNumber(14) val morePromptSet: Latest<PromptOf>? = null,
    // Of a lecture:
    @ProtoNumber(15) val queueSet: Latest<QueueIn>? = null,
    @ProtoNumber(16) val placeSet: Latest<QueuePlace>? = null,
    @ProtoNumber(17) val startSet: Latest<QueueStart>? = null,
    @ProtoNumber(18) val resets: Map<Id, Latest<DeckReset>> = emptyMap(),
    /** Every meaning that a key ever had. More than one: both devices gave it away without knowing of each other. */
    @ProtoNumber(19) val keys: Set<SourceKey> = emptySet(),
    /** Of a folder or lecture: the MD file of each prompt. */
    @ProtoNumber(20) val promptFiles: Map<Int, Latest<PromptFile>> = emptyMap(),
) {
    val exists get() = made != null
    val isBinned get() = bin?.value?.binned == true
    val type get() = made!!.value.type
    val name get() = nameSet?.value ?: ""
    val color get() = colorSet?.value
    val prompt get() = promptSet?.value?.value
    val file get() = made?.value?.file
    /** Null: not placed by hand, so its name decides. */
    val order get() = orderSet?.value?.takeIf { it.parent == parent }?.order

    val isSubject get() = type == NodeType.Folder && subjectSet?.value?.on == true
    val limit get() = limitSet?.value?.percent ?: DEFAULT_LIMIT
    val quizPrompt get() = quizPromptSet?.value?.prompt
    val morePrompt get() = morePromptSet?.value?.prompt
    /** [use]: see [PromptOf]. */
    fun promptFile(use: Int): PromptFile? = promptFiles[use]?.value?.takeIf { it.name != null }
    fun promptText(use: Int): String? = when (use) { PromptOf.NOTES -> prompt; PromptOf.QUIZ -> quizPrompt; PromptOf.MORE -> morePrompt; else -> null }
    /** A text, a file or both. Together they are one prompt (ORG-4). */
    fun hasPrompt(use: Int) = promptText(use) != null || promptFile(use) != null
    val isQueued get() = queueSet?.value?.on == true
    /** When a deck was reset, without what was undone. */
    fun resetTimes(deck: Deck): List<Long> = resets.values.map { it.value }.filter { !it.undone && it.deck == deck.ordinal }.map { it.atMs }.sorted()

    /** Gives the same result in any order and any number of times. */
    fun apply(op: Op): NodeState {
        val s = op.stamp
        val next = when (val c = op.change) {
            is Change.NodeCreate -> copy(
                made = newer(made, c, s), nameSet = newer(nameSet, c.name, s), colorSet = c.color?.let { newer(colorSet, it, s) } ?: colorSet,
                promptSet = c.prompt?.let { newer(promptSet, Maybe(it), s) } ?: promptSet,
                text = c.text?.let { text.apply(op.id, RichText(it), s, emptyList()) } ?: text,
            )
            is Change.NodeName -> copy(nameSet = newer(nameSet, c.name, s))
            is Change.NodeColor -> copy(colorSet = newer(colorSet, c.color, s))
            is Change.NodePrompt -> copy(promptSet = newer(promptSet, Maybe(c.prompt?.ifBlank { null }), s))
            is Change.TextSet -> copy(text = text.apply(op.id, c.text, s, c.replaces))
            is Change.Bin -> copy(bin = newer(bin, c, s))
            is Change.NodeOrder -> copy(orderSet = newer(orderSet, c, s))
            is SubjectMark -> copy(subjectSet = newer(subjectSet, c, s))
            is SubjectLimit -> copy(limitSet = newer(limitSet, c, s))
            is PromptOf -> c.copy(prompt = c.prompt?.ifBlank { null }).let { p -> when (p.use) { PromptOf.QUIZ -> copy(quizPromptSet = newer(quizPromptSet, p, s)); PromptOf.MORE -> copy(morePromptSet = newer(morePromptSet, p, s)); else -> this } }
            is PromptFile -> copy(promptFiles = promptFiles + (c.use to newer(promptFiles[c.use], c, s)))
            is QueueIn -> copy(queueSet = newer(queueSet, c, s))
            is QueuePlace -> copy(placeSet = newer(placeSet, c, s))
            is QueueStart -> copy(startSet = newer(startSet, c, s))
            is DeckReset -> copy(resets = resets + (c.id to newer(resets[c.id], c, s)))
            is SourceKey -> copy(keys = keys + c)
            else -> this
        }
        return if (op.time > next.changed) next.copy(changed = op.time) else next
    }

    /** What Study knows about it, for bringing it back after it was deleted for good. */
    fun studyDrafts(): List<Draft> = (listOfNotNull(subjectSet?.value, limitSet?.value, quizPromptSet?.value, morePromptSet?.value, queueSet?.value, placeSet?.value, startSet?.value) + promptFiles.values.map { it.value } + resets.values.map { it.value } + keys).map { nodeDraft(id, it) }

    companion object { const val DEFAULT_LIMIT = 80 }
}

object Tree {
    /**
     * Where everything is. Moves are replayed in the order of their stamps, and a move that would put a folder
     * into itself is ignored, on every device in the same way (MERGE-7).
     */
    fun parents(ops: Collection<Op>): Map<Id, Id?> {
        val parent = HashMap<Id, Id?>()
        for (op in ops.sortedBy { it.stamp }) {
            val to = when (val c = op.change) { is Change.NodeCreate -> c.parent; is Change.NodeMove -> c.parent; else -> continue }
            var up = to; var loop = false; var steps = 0
            while (up != null && steps++ <= parent.size) { if (up == op.target) { loop = true; break }; up = parent[up] }
            // Also an ignored placement counts as known: otherwise the old parent would stay, and with it the circle.
            if (!loop) parent[op.target] = to else if (op.target !in parent) parent[op.target] = null
        }
        return parent
    }
}
