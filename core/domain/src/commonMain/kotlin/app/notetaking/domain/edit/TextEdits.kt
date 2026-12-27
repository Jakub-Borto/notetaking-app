package app.notetaking.domain.edit

import app.notetaking.domain.model.RichText
import app.notetaking.domain.model.Span

/** The look of a letter. Color and size 0 mean "as in the whole box". */
data class Look(val bold: Boolean = false, val italic: Boolean = false, val color: Int = 0, val size: Int = 0) {
    val isPlain get() = this == Look()
}

object TextEdits {
    private fun looks(t: RichText): Array<Look> {
        val a = Array(t.text.length) { Look() }
        for (s in t.spans) for (i in s.from.coerceIn(0, a.size) until s.to.coerceIn(0, a.size)) a[i] = Look(s.bold, s.italic, s.color, s.size)
        return a
    }
    private fun build(t: RichText, text: String, looks: List<Look>): RichText {
        val spans = ArrayList<Span>(); var i = 0
        while (i < looks.size) { var j = i; while (j < looks.size && looks[j] == looks[i]) j++; val l = looks[i]; if (!l.isPlain) spans += Span(i, j, l.bold, l.italic, l.color, l.size); i = j }
        return t.copy(text = text, spans = spans)
    }

    fun lookAt(t: RichText, position: Int): Look { val a = looks(t); return a.getOrNull(position - 1) ?: a.getOrNull(position) ?: Look() }

    /** The user typed, deleted or pasted: [text] is what the field contains now. New letters get the look [typed]. */
    fun typed(old: RichText, text: String, typed: Look): RichText {
        val a = old.text; var start = 0; while (start < a.length && start < text.length && a[start] == text[start]) start++
        var end = 0; while (end < a.length - start && end < text.length - start && a[a.length - 1 - end] == text[text.length - 1 - end]) end++
        val l = looks(old)
        return build(old, text, l.take(start) + List(text.length - start - end) { typed } + l.takeLast(end))
    }

    /** Changes the look of the selected letters. */
    fun style(t: RichText, from: Int, to: Int, change: (Look) -> Look): RichText = build(t, t.text, looks(t).mapIndexed { i, l -> if (i in from until to) change(l) else l })

    const val BULLET = "• "
    private val NUMBER = Regex("""^(\d+)\. """)
    private fun marker(line: String) = when { line.startsWith(BULLET) -> BULLET; else -> NUMBER.find(line)?.value }

    /** Enter in a list begins the next item. Enter in an empty item ends the list. Returns the new text and cursor. */
    fun afterEnter(text: String, cursor: Int): Pair<String, Int> {
        if (cursor == 0 || text[cursor - 1] != '\n') return text to cursor
        val lineStart = text.lastIndexOf('\n', cursor - 2) + 1; val line = text.substring(lineStart, cursor - 1); val m = marker(line) ?: return text to cursor
        if (line == m) return text.removeRange(lineStart, cursor) to lineStart
        val next = NUMBER.find(m)?.let { "${it.groupValues[1].toInt() + 1}. " } ?: m
        return text.substring(0, cursor) + next + text.substring(cursor) to cursor + next.length
    }

    /** Turns the lines of the selection into a list, or back into ordinary lines. */
    fun toggleList(text: String, from: Int, to: Int, numbers: Boolean): Pair<String, Int> {
        val start = text.lastIndexOf('\n', from - 1) + 1; val end = text.indexOf('\n', maxOf(to, start)).let { if (it < 0) text.length else it }
        val lines = text.substring(start, end).split('\n'); val isList = lines.all { l -> marker(l)?.let { (it == BULLET) != numbers } == true }
        val done = lines.mapIndexed { i, l -> val bare = l.removePrefix(marker(l) ?: ""); if (isList) bare else (if (numbers) "${i + 1}. " else BULLET) + bare }.joinToString("\n")
        return text.replaceRange(start, end, done) to start + done.length
    }
}
