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

    /** Puts other letters in a place. They look like what follows them, and everything else keeps its look. */
    fun replace(t: RichText, from: Int, to: Int, with: String): RichText {
        val l = looks(t).toList(); val look = l.getOrNull(to)?.takeIf { t.text[to] != '\n' } ?: l.getOrNull(from - 1)?.takeIf { t.text[from - 1] != '\n' } ?: Look()
        return build(t, t.text.replaceRange(from, to, with), l.take(from) + List(with.length) { look } + l.drop(to))
    }
}
