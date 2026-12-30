package app.notetaking.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.notetaking.ui.design.Colors
import app.notetaking.ui.design.textStyle
import io.ratex.DisplayList
import io.ratex.RaTeXEngine
import io.ratex.RaTeXException
import io.ratex.RaTeXFontLoader
import io.ratex.compose.RaTeX
import io.ratex.measure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.math.max

/** Formulas in LaTeX, drawn by RaTeX (MATH-1, decision 11). What it does not know is shown as it was written (MATH-3). */
object Formulas {
    private class Read(val list: DisplayList?, val problem: String?)
    private val lock = Any(); private val read = object : LinkedHashMap<Pair<String, Boolean>, Read>(64, .75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, Boolean>, Read>) = size > 500 }

    private fun get(tex: String, big: Boolean): Read = synchronized(lock) { read.getOrPut(tex to big) {
        try { Read(RaTeXEngine.parseBlocking(tex, big, Colors.Text), null) } catch (e: RaTeXException) { Read(null, e.message?.substringAfterLast("position ")?.substringAfter(": ")?.trim() ?: "It is not valid LaTeX") }
    } }
    fun of(tex: String, big: Boolean): DisplayList? = get(tex, big).list
    /** Why it cannot be drawn, or null. */
    fun problem(tex: String): String? = get(tex, true).problem

    /** The letters are there. Without them RaTeX would draw only lines, so until then a formula is shown as it is written. */
    var isReady by mutableStateOf(false); private set
    /** Reads the fonts and the native library before the first formula needs them. */
    suspend fun prepare() {
        if (isReady) return
        // It says how many were read now, so the second time it is none. Not stopped halfway, or nobody would know that they are there.
        withContext(Dispatchers.Default + NonCancellable) { if (RaTeXFontLoader.ensureLoaded() > 0) wereRead = true; check(wereRead) { "The letters for formulas could not be read" }; of("x^2", false) }
        isReady = true
    }
    @kotlin.concurrent.Volatile private var wereRead = false
}

@Composable
fun FormulaView(tex: String, size: TextUnit, big: Boolean) {
    if (!Formulas.isReady) LaunchedEffect(Unit) { Formulas.prepare() }
    val list = if (Formulas.isReady) Formulas.of(tex, big) else null
    if (list == null) AsWritten(tex, size) else Box(Modifier.semantics { contentDescription = tex }) { RaTeX(list, fontSize = size) }
}

/** Never an empty place. */
@Composable
private fun AsWritten(tex: String, size: TextUnit) = BasicText(tex, style = textStyle(size, color = Colors.Quiet).copy(fontFamily = FontFamily.Monospace))

/** A formula in a line of text whose letters are [size] high. Null: it cannot be drawn. */
fun inlineFormula(tex: String, size: TextUnit, density: Density): InlineTextContent? {
    val list = Formulas.of(tex, false) ?: return null
    return with(density) {
        val letters = size.toPx(); val m = list.measure(letters); val down = m.depthPx; val up = m.totalHeightPx - down
        // Text lines are centered around the middle of small letters; the formula is moved so that both stand on one line.
        val half = max(up - letters * .3f, down + letters * .3f)
        InlineTextContent(Placeholder((m.widthPx + 2).toSp(), (half * 2).toSp(), PlaceholderVerticalAlign.TextCenter)) {
            Box(Modifier.size((m.widthPx + 2).toDp(), (half * 2).toDp()).semantics { contentDescription = tex }) { Box(Modifier.offset(1.dp, (half + letters * .3f - up).toDp())) { RaTeX(list, fontSize = size) } }
        }
    }
}
