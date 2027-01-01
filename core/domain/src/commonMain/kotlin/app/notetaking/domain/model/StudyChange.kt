package app.notetaking.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/**
 * Operations of the Study module (docs/STUDY.md). None of them names another operation, only IDs, so a device that
 * changes its name does not have to change them. Numbers instead of enums: a later version can add one without
 * making the operation unreadable for this one (decision 9).
 */
@Serializable sealed interface StudyChange : Change

// ---- on a folder

/** The folder is a subject (SUB-1). */
@Serializable data class SubjectMark(@ProtoNumber(1) val on: Boolean) : StudyChange
/** From how many percent known the next lecture is offered (QUEUE-8). */
@Serializable data class SubjectLimit(@ProtoNumber(1) val percent: Int) : StudyChange
/** A prompt besides the one for notes (PROMPT-1). Null removes it. */
@Serializable data class PromptOf(@ProtoNumber(1) val use: Int, @ProtoNumber(2) val prompt: String? = null) : StudyChange { companion object { /** Only for [PromptFile], the prompt for notes is a [Change.NodePrompt]. */ const val NOTES = 0; const val QUIZ = 1; const val MORE = 2 } }
/**
 * The MD file of a prompt (AI-8). Its text is in here and not in a file of its own, so it is synced, backed up and restored like the prompt,
 * and no older version can take it for a file that nobody needs (decision 14). Without a name it was removed.
 */
@Serializable data class PromptFile(@ProtoNumber(1) val use: Int, @ProtoNumber(2) val name: String? = null, @ProtoNumber(3) val text: String = "") : StudyChange

// ---- on a lecture

/** In the queue or not. [learned]: it left by itself, because everything in it is learned (QUEUE-9). */
@Serializable data class QueueIn(@ProtoNumber(1) val on: Boolean, @ProtoNumber(2) val atMs: Long, @ProtoNumber(3) val learned: Boolean = false) : StudyChange
/** The place in the queue of [subject]. In the queue of another subject it does not count, then the lecture is at the end. */
@Serializable data class QueuePlace(@ProtoNumber(1) val subject: Id, @ProtoNumber(2) val order: String) : StudyChange
@Serializable data class QueueStart(@ProtoNumber(1) val atMs: Long) : StudyChange
/** All items of one deck are new again (RESET-1). Answers from before [atMs] do not count while it is not [undone]. */
@Serializable data class DeckReset(@ProtoNumber(1) val id: Id, @ProtoNumber(2) val deck: Int, @ProtoNumber(3) val atMs: Long, @ProtoNumber(4) val undone: Boolean = false) : StudyChange
/** Which file a key such as "slides-1" stood for in the files that the user got (FILE-6). */
@Serializable data class SourceKey(@ProtoNumber(1) val key: String, @ProtoNumber(2) val parts: List<KeyPart>) : StudyChange
/** Pages of an original PDF in a file that was split or combined. Pages count from 0. [at]: the first of them in that file. */
@Serializable data class KeyPart(@ProtoNumber(1) val file: Id, @ProtoNumber(2) val from: Int, @ProtoNumber(3) val pages: Int, @ProtoNumber(4) val at: Int = 0)

// ---- questions and flashcards. All belong to a lecture, which is in [Op.note], and go with it when it is deleted for good.

/** One question or flashcard. It never changes. */
@Serializable data class ItemCreate(
    @ProtoNumber(1) val import: Id, @ProtoNumber(2) val type: Int, @ProtoNumber(3) val topic: String, @ProtoNumber(4) val content: ItemContent, @ProtoNumber(5) val atMs: Long,
    /** Its place in the file it came from. */ @ProtoNumber(6) val place: Int = 0,
    @ProtoNumber(7) val sources: List<Source> = emptyList(),
    /** What the names of pictures in the texts stand for (PIC-7). */ @ProtoNumber(8) val pictures: Map<String, FileRef> = emptyMap(),
    /** SRC-5 */ @ProtoNumber(9) val onlyInNotes: Boolean = false,
) : StudyChange
@Serializable data class ItemBin(@ProtoNumber(1) val binned: Boolean, @ProtoNumber(2) val atMs: Long) : StudyChange
@Serializable data class ImportCreate(@ProtoNumber(1) val name: String, @ProtoNumber(2) val atMs: Long, @ProtoNumber(3) val items: Int) : StudyChange
/** Taking back an import takes all its items along, as one entry in the bin (DEL-1). */
@Serializable data class ImportBin(@ProtoNumber(1) val binned: Boolean, @ProtoNumber(2) val atMs: Long) : StudyChange

/** [result]: see [ItemType] and Outcome. [score]: of an open answer, or -1 while there is none. The target is the item. */
@Serializable data class AnswerAdd(
    @ProtoNumber(1) val id: Id, @ProtoNumber(2) val atMs: Long, /** Minutes ahead of UTC where it was given. */ @ProtoNumber(3) val zone: Int, @ProtoNumber(4) val result: Int,
    @ProtoNumber(5) val score: Int = -1, @ProtoNumber(6) val given: String = "", @ProtoNumber(7) val tookMs: Long = 0,
) : StudyChange
/** What became of an open answer later. [score]: set by the user. [waits]: the user went on before there was a grade. */
@Serializable data class AnswerUpdate(@ProtoNumber(1) val answer: Id, @ProtoNumber(2) val grade: Grade? = null, @ProtoNumber(3) val score: Int = -1, @ProtoNumber(4) val waits: Boolean = false) : StudyChange

// ---- on their own

/** Time in a quiz or a deck (GOAL-2). It stays when the lecture is deleted. [deck]: which of both, or -1 from version 2.0.1 and before, which did not say it (PROG-8). */
@Serializable data class StudyTime(@ProtoNumber(1) val lecture: Id, @ProtoNumber(2) val fromMs: Long, @ProtoNumber(3) val toMs: Long, @ProtoNumber(4) val zone: Int, @ProtoNumber(5) val deck: Int = -1) : StudyChange
/** Minutes per day (GOAL-1). */
@Serializable data class StudyGoal(@ProtoNumber(1) val minutes: Int) : StudyChange { companion object { const val DEFAULT = 30; const val TARGET = "study" } }

// ---- what they hold

object ItemType { const val SINGLE = 1; const val MULTIPLE = 2; const val ORDER = 3; const val MATCH = 4; const val TYPED = 5; const val OPEN = 6; const val CARD = 7 }
enum class Deck { Quiz, Cards; companion object { fun of(type: Int) = if (type == ItemType.CARD) Cards else Quiz } }

@Serializable data class Pairing(@ProtoNumber(1) val term: String, @ProtoNumber(2) val meaning: String)
@Serializable data class ScoredPoint(@ProtoNumber(1) val text: String, @ProtoNumber(2) val score: Double)
@Serializable data class NumberAnswer(@ProtoNumber(1) val value: Double, @ProtoNumber(2) val tolerance: Double = 0.0)

/** The texts are Markdown with pictures and formulas. Only the fields of the type are filled. */
@Serializable data class ItemContent(
    /** Or the front of a card. */ @ProtoNumber(1) val question: String = "",
    /** The explanation, or the back of a card. */ @ProtoNumber(2) val explanation: String = "",
    @ProtoNumber(3) val options: List<String> = emptyList(), @ProtoNumber(4) val correct: List<Int> = emptyList(), @ProtoNumber(5) val fixedOrder: Boolean = false,
    /** In the right order. */ @ProtoNumber(6) val steps: List<String> = emptyList(), @ProtoNumber(7) val pairs: List<Pairing> = emptyList(),
    @ProtoNumber(8) val number: NumberAnswer? = null, @ProtoNumber(9) val accept: List<String> = emptyList(),
    /** Of an open question. */ @ProtoNumber(10) val answer: String = "", @ProtoNumber(11) val points: List<ScoredPoint> = emptyList(), @ProtoNumber(12) val context: String = "",
)

/** A page of a PDF of the lecture, counted from 0 in the original file. */
@Serializable data class Source(@ProtoNumber(1) val file: Id, @ProtoNumber(2) val page: Int, @ProtoNumber(3) val main: Boolean = false)

/** [marks]: 2 full, 1 partly, 0 none, one per point. */
@Serializable data class Grade(
    @ProtoNumber(1) val score: Int, @ProtoNumber(2) val marks: List<Int> = emptyList(), @ProtoNumber(3) val correct: String = "", @ProtoNumber(4) val more: String = "",
    @ProtoNumber(5) val missed: String = "", @ProtoNumber(6) val wrong: String = "", @ProtoNumber(7) val model: String = "", @ProtoNumber(8) val tokensIn: Int = 0, @ProtoNumber(9) val tokensOut: Int = 0, @ProtoNumber(10) val atMs: Long = 0,
)
