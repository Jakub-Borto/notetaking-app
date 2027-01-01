package app.notetaking.application

import app.notetaking.domain.merge.Changes
import app.notetaking.domain.model.*
import app.notetaking.domain.study.PastAnswer
import app.notetaking.domain.study.StudyItem
import app.notetaking.domain.study.StudyPiece
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** A point in the history of a note that can be shown and restored (SAVE-4). */
class HistoryPoint(val id: Long, val note: Id, val atMs: Long, val reason: Reason, val seen: Seen) {
    enum class Reason { SavedByUser, BeforeSync, SessionStart, BeforeRestore }
}

/** What a commit changed, for screens and open notes. */
class Committed(val changes: Changes, val fromOther: Boolean)

/** The database. Implemented in `data:storage`. Suspending functions never block the calling thread. */
interface Store {
    /** The ID of this device. It changes when this turns out to be a copy, see [newIdentity]. */
    val device: String
    /** Every folder, lecture, note and file entry, always up to date. */
    val library: StateFlow<Library>
    val commits: SharedFlow<Committed>
    /** Which operations this device has. */
    val seen: Seen

    /** Gives changes their number and time, without waiting for the disk. They count as saved only after [write]. */
    fun prepare(drafts: List<Draft>, group: Id = newId()): List<Op>
    /** Returns after the operations are safely on the disk. */
    suspend fun write(ops: List<Op>)
    /** Operations of the other device. Work that has to be brought back is written too (BIN-5). */
    suspend fun merge(ops: List<Op>): Changes

    suspend fun pages(note: Id): List<PageState>
    suspend fun page(id: Id): PageState?
    suspend fun objects(page: Id): List<ObjectState>
    /** Changes whenever anything on the page changes. */
    suspend fun pageVersion(page: Id): Long
    /** Deleted pages. A page whose adding was undone is only listed when something is on it. */
    suspend fun binnedPages(): List<PageState>

    /** This device's own operations with these numbers, for uploading. */
    suspend fun ownOps(fromSeq: Long, limit: Int): List<Op> = opsOf(device, fromSeq, limit)
    suspend fun opsOf(device: String, fromSeq: Long, limit: Int): List<Op>
    /** Own numbers of which it is certain that OneDrive has exactly these changes. Null: it was never checked. */
    suspend fun sent(): app.notetaking.domain.Ranges?
    suspend fun setSent(r: app.notetaking.domain.Ranges)
    /**
     * Another copy of these notes uses the same ID, because the folder was copied or an old copy was put back. From now
     * on this one has its own, and so do all changes that are not in [sent]: the other copy may have used their numbers.
     */
    suspend fun newIdentity()
    /** True when [op] belongs to something that was deleted for good, with this change in it. */
    suspend fun isVoid(op: Op): Boolean
    /** IDs that this device had before. */
    suspend fun former(): List<String>
    /** Operations of one note that [other] does not have yet, for quick sync. */
    suspend fun noteOps(note: Id, other: Seen): List<Op>
    /** The operations of a note as they were at a point in time. */
    suspend fun noteOpsAt(note: Id, at: Seen): List<Op>

    /** [atMs]: null for now. */
    suspend fun addHistory(note: Id, reason: HistoryPoint.Reason, seen: Seen = this.seen, atMs: Long? = null)
    suspend fun history(note: Id): List<HistoryPoint>

    suspend fun setting(key: String): String?
    suspend fun setSetting(key: String, value: String?)

    /** A complete copy in one new file. */
    suspend fun copyTo(path: String)
    /** All operations of all devices, in portions, for a snapshot. */
    suspend fun allOps(fromRow: Long, limit: Int): Pair<List<Op>, Long>
    /** Everything in [seen] counts as received from now on. What a snapshot does not contain was deleted for good. */
    suspend fun mergeSnapshot(ops: List<Op>, seen: Seen?): Changes
    /** Files that any operation still refers to. */
    suspend fun usedFiles(): Map<String, FileRef>
    // ---- Study
    /** Everything the numbers in Study are calculated from, without the contents of questions. */
    suspend fun study(): StudyData
    /** Questions and flashcards of a lecture with their contents, also those in the bin, in the order they were added. */
    suspend fun items(lecture: Id): List<ItemState>
    suspend fun item(id: Id): ItemState?
    suspend fun answers(item: Id): List<AnswerState>
    /** All answers to items of one type, the oldest first. */
    suspend fun answersOf(type: Int): List<AnswerState>
    suspend fun imports(): List<ImportState>
    /** Deleted by themselves, not with their import. */
    suspend fun binnedItems(): List<ItemState>

    /** Everything that was ever deleted for good. A snapshot from before one of these still has the deleted content. */
    suspend fun purges(): List<OpId>
}

/** [answers]: by item, in the order of their time. */
class StudyData(val items: List<StudyItem>, val answers: Map<Id, List<PastAnswer>>, val pieces: List<StudyPiece>, val goal: Int, /** By type: how many answers, and how long they took together. */ val speeds: Map<Int, Pair<Int, Long>> = emptyMap())

suspend fun Store.commit(drafts: List<Draft>): List<Op> = prepare(drafts).also { if (it.isNotEmpty()) write(it) }

/** 80 random bits. Two devices never choose the same one. */
fun newId(): Id = buildString(16) { repeat(16) { append(LETTERS[kotlin.random.Random.nextInt(32)]) } }
private const val LETTERS = "abcdefghijkmnpqrstuvwxyz23456789"
