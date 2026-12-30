package app.notetaking.domain.study

import app.notetaking.domain.model.NumberAnswer
import kotlin.math.abs
import kotlin.math.max

/** Whether what the user typed or chose is right (LEARN-5). */
object Checking {
    /** All right options and no wrong one. Also for one answer. */
    fun options(chosen: Set<Int>, correct: List<Int>) = chosen == correct.toSet()

    fun number(typed: String, answer: NumberAnswer): Boolean = numbers(typed).any { abs(it - answer.value) <= answer.tolerance + max(abs(answer.value), 1.0) * 1e-9 }
    fun text(typed: String, accept: List<String>): Boolean { val t = plain(typed); return t.isNotEmpty() && accept.any { plain(it) == t || numbers(it).let { a -> a.isNotEmpty() && a.any { x -> numbers(typed).any { y -> x == y } } } } }

    private fun plain(s: String) = s.trim().lowercase().replace(SPACES, " ")
    private val SPACES = Regex("[\\s\u00A0\u202F]+"); private val NUMBER = Regex("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)(e[+-]?\\d+)?")

    /** What a number can mean. "4,902" is 4902 for some and 4.902 for others, so both count. */
    fun numbers(typed: String): Set<Double> {
        val s = typed.trim().lowercase().replace('\u2212', '-').replace(SPACES, " ")
        // Spaces only between groups of three digits, not "1 2".
        val t = if (' ' in s) { if (!Regex("[+-]?\\d{1,3}( \\d{3})+([.,]\\d+)?").matches(s)) return emptySet(); s.replace(" ", "") } else s
        val out = LinkedHashSet<Double>(); fun add(x: String) { if (NUMBER.matches(x)) x.toDoubleOrNull()?.let(out::add) }
        add(t)
        if (t.count { it == ',' } == 1 && '.' !in t) add(t.replace(',', '.'))
        if (Regex("[+-]?\\d{1,3}(,\\d{3})+(\\.\\d+)?").matches(t)) add(t.replace(",", ""))
        if (Regex("[+-]?\\d{1,3}(\\.\\d{3})+(,\\d+)?").matches(t) && (',' in t || t.count { it == '.' } > 1)) add(t.replace(".", "").replace(',', '.'))
        return out
    }
}
