package app.notetaking.domain.model

import app.notetaking.domain.study.Outcome
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/** What the operations about one question or flashcard add up to, without its answers. */
@Serializable data class ItemState(
    @ProtoNumber(1) val id: Id, @ProtoNumber(2) val lecture: Id,
    @ProtoNumber(3) val made: Latest<ItemCreate>? = null, @ProtoNumber(4) val bin: Latest<ItemBin>? = null,
) {
    val exists get() = made != null
    val isBinned get() = bin?.value?.binned == true
    val deck get() = Deck.of(made!!.value.type)
    fun apply(op: Op): ItemState = when (val c = op.change) { is ItemCreate -> copy(made = newer(made, c, op.stamp)); is ItemBin -> copy(bin = newer(bin, c, op.stamp)); else -> this }
}

@Serializable data class ImportState(
    @ProtoNumber(1) val id: Id, @ProtoNumber(2) val lecture: Id,
    @ProtoNumber(3) val made: Latest<ImportCreate>? = null, @ProtoNumber(4) val bin: Latest<ImportBin>? = null,
) {
    val exists get() = made != null
    val isBinned get() = bin?.value?.binned == true
    fun apply(op: Op): ImportState = when (val c = op.change) { is ImportCreate -> copy(made = newer(made, c, op.stamp)); is ImportBin -> copy(bin = newer(bin, c, op.stamp)); else -> this }
}

@Serializable data class AnswerState(
    @ProtoNumber(1) val id: Id, @ProtoNumber(2) val item: Id, @ProtoNumber(3) val lecture: Id,
    @ProtoNumber(4) val made: Latest<AnswerAdd>? = null, @ProtoNumber(5) val grade: Latest<Grade>? = null, /** By the user. */ @ProtoNumber(6) val scoreSet: Latest<Int>? = null,
    @ProtoNumber(7) val waits: Boolean = false, /** The best score it ever had. What was done today stays done (TODAY-3). */ @ProtoNumber(8) val best: Int = -1,
) {
    val exists get() = made != null
    /** 0 to 10, or -1 while an open answer has none. */
    val score get() = scoreSet?.value ?: grade?.value?.score ?: made?.value?.score ?: -1
    val outcome get() = Outcome.of(made!!.value.result, score)
    /** Finishes the item for its day (TODAY-2). An answer that waits for its grade does so too, and a bad grade later does not take it back. */
    val isDone get() = outcome.isDone || waits || best >= Outcome.ENOUGH

    fun apply(op: Op): AnswerState = when (val c = op.change) {
        is AnswerAdd -> copy(made = newer(made, c, op.stamp), best = maxOf(best, c.score))
        is AnswerUpdate -> copy(
            grade = c.grade?.let { newer(grade, it, op.stamp) } ?: grade, scoreSet = if (c.score >= 0) newer(scoreSet, c.score, op.stamp) else scoreSet,
            waits = waits || c.waits, best = maxOf(best, c.score, c.grade?.score ?: -1),
        )
        else -> this
    }
}
