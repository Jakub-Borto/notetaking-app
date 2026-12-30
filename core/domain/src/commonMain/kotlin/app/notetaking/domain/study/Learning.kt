package app.notetaking.domain.study

/** How an answer counts. The numbers are stored and never change. */
enum class Outcome(val code: Int) {
    /** An open answer without a score yet. */ Open(0), Wrong(1), Right(2), Hard(3), Easy(4);
    val isDone get() = this == Right || this == Hard || this == Easy

    companion object {
        /** From this many of 10 points an open answer is right (LEARN-5). */
        const val ENOUGH = 8
        fun of(code: Int, score: Int): Outcome = if (score >= 0) { if (score >= ENOUGH) Right else Wrong } else entries.firstOrNull { it.code == code } ?: Open
    }
}

/** Days go from 4:00 to 4:00. A study day is the number of days since 1970, where the user was. */
object StudyDay {
    const val MS = 86_400_000L; private const val START = 4 * 3_600_000L
    /** [zone]: minutes ahead of UTC at that moment. */
    fun of(atMs: Long, zone: Int): Int = (atMs + zone * 60_000L - START).floorDiv(MS).toInt()
    fun startMs(day: Int, zone: Int): Long = day * MS + START - zone * 60_000L
    fun monday(day: Int): Int = day - (day + 3).mod(7)
}

class PastAnswer(val atMs: Long, val zone: Int, val outcome: Outcome, /** Finishes the item for its day (TODAY-2). */ val isDone: Boolean = outcome.isDone) { val day = StudyDay.of(atMs, zone) }

/** What is known about an item after some answers. [due]: the study day it comes back, null when it is new or learned. */
data class Progress(val known: Boolean = false, val learned: Boolean = false, val right: Int = 0, val due: Int? = null, val isNew: Boolean = true) {
    /** Belongs to the work of [day] when nothing was answered on it yet (TODAY-1). */
    fun isWanted(day: Int) = isNew || due != null && due <= day
}

/** Section 8 of docs/STUDY.md. Right on two different days is learned. */
object Learning {
    /** [answers] in the order of their time, only those after the last reset. */
    fun of(answers: List<PastAnswer>): Progress {
        var known = false; var learned = false; var right = 0; var due: Int? = null; var last: Int? = null
        for (a in answers) {
            if (a.outcome == Outcome.Open) continue
            // Somebody who travels west can have the same day twice. Days never go back.
            val day = maxOf(a.day, last ?: a.day)
            // Only the first answer of a day counts, because the solution was just shown. A wrong one always does (LEARN-1).
            if (day == last && a.outcome != Outcome.Wrong) continue
            last = day
            when (a.outcome) {
                Outcome.Wrong -> { right = 0; learned = false; known = false; due = day + 1 }
                Outcome.Hard -> if (!learned) due = day + 1
                Outcome.Easy -> { learned = true; known = true }
                Outcome.Right -> { known = true; if (!learned) { if (right == 0) { right = 1; due = day + 2 } else if (day >= due!!) learned = true } }
                Outcome.Open -> {}
            }
            if (learned) due = null
        }
        return Progress(known, learned, right, due, last == null)
    }

    /** What an answer now would do, for the four buttons of a card and for "It comes back in 2 days". */
    fun after(answers: List<PastAnswer>, next: PastAnswer) = of(answers + next)
}
