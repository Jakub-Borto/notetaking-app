package app.notetaking.domain.edit

import app.notetaking.domain.model.RichText

enum class ListKind { Bullets, Arrows, Numbers, Letters }

/** A text after a change, and what is selected in it. */
data class Edited(val text: RichText, val from: Int, val to: Int = from)

/**
 * Lists and indentation in a text box (TXT-4). Both are ordinary letters at the start of a line: one tab for every
 * level, then the marker and a space. So they are saved, synced and merged like any other text.
 */
object Lists {
    const val DEEPEST = 6
    const val EMPTY_BULLET = '◦'
    private val BULLETS = listOf("•", "$EMPTY_BULLET", "›")
    private const val ARROW = "→"
    private val START = Regex("""^(\t*)(?:([•◦›→]) |(\d{1,4}|[a-z]{1,6})([.)]) )?""")

    /** The start of a line. [length]: how many letters belong to it. [number]: its place in a numbered list. */
    data class Start(val level: Int, val kind: ListKind?, val number: Int, val length: Int)

    fun startOf(line: String): Start {
        val m = START.find(line)!!; val level = m.groupValues[1].length; val plain = Start(level, null, 0, level)
        val sign = m.groupValues[2]; val value = m.groupValues[3]
        if (sign.isNotEmpty()) return Start(level, if (sign == ARROW) ListKind.Arrows else if (sign == "•" || sign == BULLETS[level % 3]) ListKind.Bullets else return plain, 0, m.value.length)
        if (value.isEmpty()) return plain
        val kind = if (m.groupValues[4] == ".") ListKind.Numbers else ListKind.Letters
        val n = when (style(kind, level)) { 0 -> value.toIntOrNull(); 1 -> letters(value); else -> roman(value) } ?: return plain
        return Start(level, kind, n, m.value.length)
    }

    private fun marker(kind: ListKind, level: Int, n: Int): String = when (kind) {
        ListKind.Bullets -> BULLETS[level % 3]; ListKind.Arrows -> ARROW
        else -> when (style(kind, level)) { 0 -> "$n"; 1 -> letters(n); else -> roman(n) } + if (kind == ListKind.Numbers) "." else ")"
    } + " "

    /** 0: 1 2 3, 1: a b c, 2: i ii iii. Every level looks different. */
    private fun style(kind: ListKind, level: Int) = if (kind == ListKind.Numbers) level % 3 else intArrayOf(1, 0, 2)[level % 3]
    private fun letters(n: Int): String = if (n <= 26) "${'a' + (n - 1).coerceAtLeast(0)}" else letters((n - 1) / 26) + ('a' + (n - 1) % 26)
    private fun letters(s: String): Int? = if (s.length > 2 || s.any { it !in 'a'..'z' }) null else s.fold(0) { a, c -> a * 26 + (c - 'a' + 1) }
    private val ROMAN = listOf(100 to "c", 90 to "xc", 50 to "l", 40 to "xl", 10 to "x", 9 to "ix", 5 to "v", 4 to "iv", 1 to "i")
    private fun roman(n: Int): String { var left = n; return buildString { for ((v, s) in ROMAN) while (left >= v) { append(s); left -= v } } }
    private fun roman(s: String): Int? = (1..399).firstOrNull { roman(it) == s }

    // ---- changing the starts of lines

    private class Line(val at: Int, val text: String) { val start = startOf(text) }
    private fun lines(text: String): List<Line> { var at = 0; return text.split('\n').map { l -> Line(at, l).also { at += l.length + 1 } } }
    private fun prefix(level: Int, kind: ListKind?, n: Int) = "\t".repeat(level) + if (kind == null) "" else marker(kind, level, n)

    /** Gives every line a new start. Letters, looks and the selection stay with their text. */
    private fun rewrite(t: RichText, from: Int, to: Int, starts: List<String>): Edited {
        var out = t; var a = from; var b = to; var shift = 0
        for ((l, new) in lines(t.text).zip(starts)) {
            val old = l.start.length; val at = l.at + shift; if (l.text.substring(0, old) == new) continue
            fun moved(p: Int) = if (p >= at + old) p + new.length - old else if (p >= at) at + new.length else p
            out = TextEdits.replace(out, at, at + old, new); a = moved(a); b = moved(b); shift += new.length - old
        }
        return Edited(out, a, b)
    }

    /** The first numbers of all numbered lists, to tell a list that begins with 5 from one that lost its first four. */
    private fun firsts(text: String): Set<Triple<Int, ListKind, Int>> { val found = HashSet<Triple<Int, ListKind, Int>>(); numbers(lines(text)) { s -> found += Triple(s.level, s.kind!!, s.number); s.number }; return found }

    /** Counts through all lists. [first] says with which number a list begins. */
    private fun numbers(all: List<Line>, first: (Start) -> Int): List<Int> {
        val count = IntArray(100); val kinds = arrayOfNulls<ListKind>(100)
        return all.map { l ->
            val s = l.start; val level = s.level.coerceAtMost(99)
            for (d in level + (if (s.kind == null) 0 else 1) until 100) { count[d] = 0; kinds[d] = null }
            if (s.kind != ListKind.Numbers && s.kind != ListKind.Letters) { kinds[level] = s.kind; count[level] = 0; return@map 0 }
            count[level] = if (kinds[level] == s.kind) count[level] + 1 else first(s); kinds[level] = s.kind; count[level]
        }
    }

    private fun renumber(e: Edited, before: String): Edited {
        val all = lines(e.text.text); val known = firsts(before)
        val n = numbers(all) { s -> if (Triple(s.level, s.kind!!, s.number) in known) s.number else 1 }
        return rewrite(e.text, e.from, e.to, all.mapIndexed { i, l -> if (n[i] == 0) l.text.substring(0, l.start.length) else prefix(l.start.level, l.start.kind, n[i]) })
    }

    private fun touched(l: Line, from: Int, to: Int) = l.at <= to && l.at + l.text.length >= from

    /** One level deeper or back. A new level begins at its first number. */
    fun indent(t: RichText, from: Int, to: Int, by: Int): Edited {
        val e = rewrite(t, from, to, lines(t.text).map { l -> val s = l.start; if (touched(l, from, to)) prefix((s.level + by).coerceIn(0, DEEPEST), s.kind, 1) else l.text.substring(0, s.length) })
        return renumber(e, t.text)
    }

    /** The Tab key: in a list and at the start of a line it changes the level, elsewhere it leaves a gap. */
    fun tab(t: RichText, from: Int, to: Int, back: Boolean, look: Look): Edited {
        val hit = lines(t.text).filter { touched(it, from, to) }; val one = hit.singleOrNull()
        if (back) return indent(t, from, to, -1)
        if (one == null || one.start.kind != null || from <= one.at + one.start.length) return indent(t, from, to, 1)
        return Edited(TextEdits.typed(t, t.text.replaceRange(from, to, "\t"), look), from + 1)
    }

    /** Turns the lines of the selection into a list of that kind, or back into ordinary lines. */
    fun toggle(t: RichText, from: Int, to: Int, kind: ListKind): Edited {
        val all = lines(t.text); val off = all.filter { touched(it, from, to) }.all { it.start.kind == kind }
        return renumber(rewrite(t, from, to, all.map { l -> if (touched(l, from, to)) prefix(l.start.level, if (off) null else kind, 1) else l.text.substring(0, l.start.length) }), t.text)
    }
    fun kindAt(text: String, position: Int): ListKind? = lines(text).last { it.at <= position }.start.kind

    /** What the user typed, with everything a list does by itself. [text] and [cursor]: what the field contains now. */
    fun typed(old: RichText, text: String, cursor: Int, look: Look): Edited {
        val plain = Edited(TextEdits.typed(old, text, look), cursor); val was = old.text
        if (text.length == was.length + 1 && cursor > 0 && text.removeRange(cursor - 1, cursor) == was) when (text[cursor - 1]) {
            '\n' -> {
                val l = lines(text).last { it.at + it.text.length < cursor }; val s = l.start; val rest = text.substring(cursor).substringBefore('\n')
                if (l.text.length >= s.length && s.length > 0) {
                    // Enter in an empty item goes back one level, and ends the list on the first one.
                    if (s.kind != null && l.text.length == s.length && rest.isEmpty()) return if (s.level > 0) indent(old, cursor - 1, cursor - 1, -1) else renumber(Edited(TextEdits.replace(old, l.at, l.at + s.length, ""), l.at), was)
                    val new = prefix(s.level, s.kind, s.number + 1); return renumber(Edited(TextEdits.replace(plain.text, cursor, cursor, new), cursor + new.length), was)
                }
            }
            // As in Word: a minus or a star and a space begin a list.
            ' ' -> { val l = lines(text).last { it.at <= cursor - 1 }; val s = l.start; if (s.kind == null && cursor == l.at + s.length + 2 && text[cursor - 2] in "-*") { val new = marker(ListKind.Bullets, s.level, 1); return Edited(TextEdits.replace(plain.text, cursor - 2, cursor, new), cursor - 2 + new.length) } }
        }
        // Backspace directly after the marker takes the whole marker away, or goes back one level.
        if (text.length == was.length - 1 && was.removeRange(cursor, cursor + 1) == text) {
            val l = lines(was).last { it.at <= cursor }; val s = l.start
            if (s.kind != null && cursor == l.at + s.length - 1) return if (s.level > 0) indent(old, cursor + 1, cursor + 1, -1) else renumber(Edited(TextEdits.replace(old, l.at, l.at + s.length, ""), l.at), was)
        }
        return if (text.count { it == '\n' } != was.count { it == '\n' }) renumber(plain, was) else plain
    }
}
