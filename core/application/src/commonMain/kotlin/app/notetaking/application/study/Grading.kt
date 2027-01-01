package app.notetaking.application.study

import app.notetaking.application.SecretNames
import app.notetaking.application.Secrets
import app.notetaking.application.Store
import app.notetaking.application.masked
import app.notetaking.application.setText
import app.notetaking.application.text
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Outcome
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Everything that is sent, and nothing else (GRADE-4). */
class OpenAnswer(val question: String, val answer: String, val points: List<ScoredPoint>, val context: String, val given: String)

/** Reads an open answer and says what is right in it (GRADE-3). */
interface Grader {
    /** Throws a [GradeProblem] when there is no grade. */
    suspend fun grade(key: String, a: OpenAnswer): Grade
    /** Asks whether the key is accepted, without using any tokens. */
    suspend fun test(key: String)
}
object NoGrader : Grader { override suspend fun grade(key: String, a: OpenAnswer): Grade = throw GradeProblem.Offline(); override suspend fun test(key: String): Unit = throw GradeProblem.Offline() }

/** Why there is no grade. [text] is for the user (GRADE-10). */
sealed class GradeProblem(val text: String, cause: Throwable? = null) : Exception(text, cause) {
    /** Goes away by itself. */
    sealed class Temporary(text: String, val waitMs: Long = 0, cause: Throwable? = null) : GradeProblem(text, cause)
    class Offline(cause: Throwable? = null) : Temporary("Anthropic can’t be reached right now.", 0, cause)
    class Busy(waitMs: Long = 0) : Temporary("Too many requests right now.", waitMs)
    class WrongKey : GradeProblem("Anthropic doesn’t accept the key. Check it in Settings, “Keys and IDs”.")
    /** Another Windows user or a new installation cannot decrypt it. */
    class NoKey : GradeProblem("The key can’t be read on this device any more. Add it again in Settings, “Keys and IDs”.")
    class NoCredit : GradeProblem("There is no credit left for this key, or its limit is reached. Add credit in the Claude Console.")
    /** [said]: Anthropic's own words. */
    class Rejected(said: String) : GradeProblem("Anthropic didn’t accept the request: $said")
    /** Only this answer cannot be graded. Asking again would not help. */
    class NotThisOne(text: String) : GradeProblem(text)
}

/** Open answers and their grades. One answer is never sent again after it has a grade (GRADE-10). */
class Grading(private val store: Store, private val study: Study, private val grader: Grader, private val secrets: Secrets, /** Between tries of the same answer. */ private val pauses: List<Long> = listOf(1_000, 4_000)) {
    private val _key = MutableStateFlow(""); /** Only its last four characters, or empty. */ val key: StateFlow<String> = _key.asStateFlow()
    private val _problem = MutableStateFlow<GradeProblem?>(null); /** Why waiting answers are not graded. */ val problem: StateFlow<GradeProblem?> = _problem.asStateFlow()
    private val _waiting = MutableStateFlow(0); val waiting: StateFlow<Int> = _waiting.asStateFlow()
    private val _news = MutableStateFlow<List<Id>>(emptyList()); /** Graded later, and not looked at yet (GRADE-8). */ val news: StateFlow<List<Id>> = _news.asStateFlow()
    private val _unscored = MutableStateFlow<List<Id>>(emptyList()); /** Cannot be graded, so the user has to give the score. */ val unscored: StateFlow<List<Id>> = _unscored.asStateFlow()
    private val sending = HashSet<Id>(); private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Reading the key at the start must not finish after a key that was entered meanwhile, and hide it. */
    private val keyLock = Mutex()

    suspend fun load() { keyLock.withLock { _key.value = withContext(Dispatchers.Default) { masked(secrets.text(SecretNames.HAIKU)) } }; _news.value = ids(NEWS); _unscored.value = ids(UNSCORED); count() }
    private suspend fun ids(name: String) = store.setting(name).orEmpty().split(',').filter { it.isNotEmpty() }
    private suspend fun keep(name: String, l: List<Id>) = store.setSetting(name, l.joinToString(",").ifEmpty { null })

    suspend fun setKey(text: String) { keyLock.withLock { withContext(Dispatchers.Default) { secrets.setText(SecretNames.HAIKU, text.trim()) }; _key.value = masked(text.trim()) }; _problem.value = null; wake() }
    suspend fun removeKey() { keyLock.withLock { withContext(Dispatchers.Default) { secrets.set(SecretNames.HAIKU, null) }; _key.value = "" }; _problem.value = null }
    /** Null when it works, or what is wrong. */
    suspend fun test(): GradeProblem? = try { grader.test(theKey()); _problem.value = null; wake(); null } catch (e: GradeProblem) { e }
    private suspend fun theKey() = withContext(Dispatchers.Default) { secrets.text(SecretNames.HAIKU) } ?: run { _key.value = ""; throw GradeProblem.NoKey() }

    /** Grades an answer that is saved already, and saves the grade. A few tries, but only for problems that go away. */
    suspend fun grade(item: ItemState, answer: Id, given: String): Grade {
        check(sending.add(answer)) { "This answer is being graded already" }
        try {
            val c = item.made!!.value.content; val a = OpenAnswer(c.question, c.answer, c.points, c.context, given); val key = theKey(); var tries = 0
            while (true) try {
                val g = grader.grade(key, a)
                // A grade that came is kept, also when nobody waits for it any more.
                withContext(NonCancellable) { study.grade(item, answer, g) }; _problem.value = null; return g
            } catch (e: GradeProblem.Temporary) { val pause = pauses.getOrNull(tries++)?.let { maxOf(it, e.waitMs) }; if (pause == null || pause > LONGEST_PAUSE) throw e; withContext(Dispatchers.Default) { delay(pause) } }
        } catch (e: GradeProblem) { if (e is GradeProblem.NotThisOne) { _unscored.value += answer; keep(UNSCORED, _unscored.value) } else _problem.value = e; throw e }
        finally { sending.remove(answer) }
    }

    /** Answers of this device that have no score yet. The other device takes care of its own. */
    private suspend fun open(): List<AnswerState> = store.answersOf(ItemType.OPEN).filter { it.score < 0 && it.made!!.stamp.op.device == store.device && it.id !in _unscored.value }
    private suspend fun count() { _waiting.value = open().size }

    /** Runs as long as the app is open: grades what is waiting, with growing pauses. */
    suspend fun keepTrying(unexpected: (Exception) -> Unit) {
        var pause = 0
        while (true) {
            val e = try { retry(); null } catch (e: CancellationException) { throw e } catch (e: GradeProblem) { e } catch (e: Exception) { unexpected(e); e }
            count()
            // Without a key, or when only the user can help, it waits until something changes.
            if (e is GradeProblem.Temporary) { val ms = maxOf(LATER[minOf(pause++, LATER.lastIndex)], e.waitMs); withContext(Dispatchers.Default) { withTimeoutOrNull(ms) { wake.receive() } } } else { pause = 0; wake.receive() }
        }
    }
    private suspend fun retry() {
        if (_key.value.isEmpty()) return
        for (a in open()) {
            if (a.id in sending) continue; val item = store.item(a.item) ?: continue; if (item.isBinned || store.library.value[item.lecture] == null) continue
            try { grade(item, a.id, a.made!!.value.given) } catch (e: GradeProblem.NotThisOne) { continue }
            isNew(a.id)
        }
    }
    /** The app is used again, or there is a new answer: try now. */
    fun wake() { wake.trySend(Unit) }

    /** A grade that came after the user had gone on. */
    suspend fun isNew(answer: Id) { _news.value += answer; keep(NEWS, _news.value); count() }
    suspend fun looked(answer: Id) { _news.value -= answer; keep(NEWS, _news.value) }
    /** The new grades, and what still has no score. */
    suspend fun toShow(): List<Pair<ItemState, AnswerState>> { val all = store.answersOf(ItemType.OPEN); val want = _news.value + _unscored.value + open().map { it.id }; return all.filter { it.id in want }.mapNotNull { a -> store.item(a.item)?.let { it to a } } }
    suspend fun seen() { _news.value = emptyList(); keep(NEWS, emptyList()) }
    /** The user gave the score. */
    suspend fun scored(answer: Id) { if (answer in _unscored.value) { _unscored.value -= answer; keep(UNSCORED, _unscored.value) }; count() }

    /** How many answers were graded since [ms], and what that cost in dollars (GRADE-11). */
    suspend fun since(ms: Long): Pair<Int, Double> { val g = store.answersOf(ItemType.OPEN).mapNotNull { it.grade?.value }.filter { it.atMs >= ms }; return g.size to g.sumOf { it.tokensIn * DOLLARS_IN + it.tokensOut * DOLLARS_OUT } / 1e6 }

    companion object {
        /** The only place with the name of the model and its price per million tokens (platform.claude.com, December 2026). */
        const val MODEL = "claude-haiku-5-5"; const val DOLLARS_IN = 0.10; const val DOLLARS_OUT = 0.50
        private const val NEWS = "graded-news"; private const val UNSCORED = "graded-not"; private const val LONGEST_PAUSE = 15_000L; private val LATER = listOf(30_000L, 120_000L, 600_000L, 1_800_000L)
    }
}
