package app.notetaking.application

import app.notetaking.domain.model.Id
import app.notetaking.domain.model.NodeState
import app.notetaking.domain.model.NodeType
import app.notetaking.domain.model.PromptOf

/** All folders, lectures, notes and files, ready for the screens. Never changes; every commit makes a new one. */
class Library(nodes: Collection<NodeState>) {
    val all: Map<Id, NodeState> = nodes.filter { it.exists }.associateBy { it.id }
    private val byParent: Map<Id?, List<NodeState>> = all.values.groupBy { parentOf(it)?.id }

    /** Where it is. Something whose folder is gone for good shows up at the top level instead of disappearing. */
    fun parentOf(n: NodeState): NodeState? = n.parent?.let(all::get)

    fun path(n: NodeState): List<NodeState> = buildList { var at: NodeState? = n; while (at != null && size < 1000) { add(0, at); at = parentOf(at) } }

    /** In the bin, by itself or because of a folder above it. */
    fun isBinned(n: NodeState) = path(n).any { it.isBinned }
    operator fun get(id: Id?): NodeState? = id?.let(all::get)?.takeIf { !isBinned(it) }

    /** What is directly inside, without the bin: first the folders that were placed by hand (ORG-7), then by name (numbers by value: Lecture 2 before Lecture 10). */
    fun children(parent: Id?, vararg types: NodeType): List<NodeState> =
        byParent[parent].orEmpty().filter { !it.isBinned && (types.isEmpty() || it.type in types) }.sortedWith(PLACED)

    fun inside(n: NodeState): List<NodeState> = byParent[n.id].orEmpty().flatMap { listOf(it) + inside(it) }

    val recentNotes: List<NodeState> by lazy(LazyThreadSafetyMode.PUBLICATION) { all.values.filter { it.type == NodeType.Note && !isBinned(it) }.sortedByDescending { it.changed } }

    /** Everything that opens as a PDF for reading: slides and AI notes of lectures. PDFs inside a note only belong to that note. */
    val pdfs: List<NodeState> by lazy(LazyThreadSafetyMode.PUBLICATION) { all.values.filter { (it.type == NodeType.Pdf || it.type == NodeType.AiNote) && it.file != null && parentOf(it)?.type == NodeType.Lecture && !isBinned(it) }.sortedByDescending { it.changed } }

    /** The prompt that applies here: its own, or the closest one above it (ORG-4). */
    fun promptFor(n: NodeState): NodeState? = path(n).lastOrNull { it.hasPrompt(PromptOf.NOTES) }

    /** Where the prompt for [use] comes from, each on its own. Without one for more questions, the one for the quiz counts (PROMPT-1). */
    fun quizPromptFor(n: NodeState, use: Int): NodeState? = (if (use == PromptOf.MORE) path(n).lastOrNull { it.hasPrompt(PromptOf.MORE) } else null) ?: path(n).lastOrNull { it.hasPrompt(PromptOf.QUIZ) }

    /** The closest marked folder above a lecture (SUB-2). */
    fun subjectOf(lecture: NodeState): NodeState? = path(lecture).lastOrNull { it.isSubject }
    val subjects: List<NodeState> by lazy(LazyThreadSafetyMode.PUBLICATION) { all.values.filter { it.isSubject && !isBinned(it) }.sortedWith(BY_NAME) }

    /** The queue of a subject. A lecture that came from another subject has no place yet and is at the end (Q2). */
    fun queue(subject: Id): List<NodeState> = lecturesOf(subject).filter { it.isQueued }.sortedWith(compareBy<NodeState, String?>(nullsLast()) { it.placeIn(subject) }.thenBy { it.queueSet?.value?.atMs ?: 0 }.thenBy { it.id })
    private val lecturesBySubject: Map<Id, List<NodeState>> by lazy(LazyThreadSafetyMode.PUBLICATION) { all.values.filter { it.type == NodeType.Lecture && !isBinned(it) }.mapNotNull { l -> subjectOf(l)?.let { it.id to l } }.groupBy({ it.first }, { it.second }).mapValues { (_, l) -> l.sortedWith(BY_NAME) } }
    fun lecturesOf(subject: Id): List<NodeState> = lecturesBySubject[subject].orEmpty()

    /** Everything that was deleted by itself. Things inside a deleted folder are listed with it. */
    val bin: List<NodeState> by lazy(LazyThreadSafetyMode.PUBLICATION) { all.values.filter { it.isBinned }.sortedByDescending { it.bin!!.value.atMs } }

    companion object {
        /** Only a place that was given in this queue counts. */
        fun NodeState.placeIn(subject: Id) = placeSet?.value?.takeIf { it.subject == subject }?.order
        private val NodeState.place get() = if (type == NodeType.Folder) order else null
        private val PLACED = Comparator<NodeState> { a, b ->
            val x = a.place; val y = b.place
            if (x != null && y != null) compareValuesBy(a, b, { it.place }, { it.id }) else if (x != null) -1 else if (y != null) 1 else BY_NAME.compare(a, b)
        }
        private val PARTS = Regex("""\d+|\D+""")
        val BY_NAME = Comparator<NodeState> { a, b ->
            val x = PARTS.findAll(a.name.lowercase()).map { it.value }.toList(); val y = PARTS.findAll(b.name.lowercase()).map { it.value }.toList()
            for (i in 0 until minOf(x.size, y.size)) {
                val m = x[i].toBigNumber(); val n = y[i].toBigNumber()
                val c = if (m != null && n != null) m.compareTo(n) else x[i].compareTo(y[i])
                if (c != 0) return@Comparator c
            }
            if (x.size != y.size) x.size - y.size else a.id.compareTo(b.id)
        }
        private fun String.toBigNumber() = if (first().isDigit()) take(18).toLongOrNull() else null
    }
}
