package app.notetaking.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.shortName
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Outcome
import app.notetaking.domain.study.Progress
import app.notetaking.ui.design.*

private val WIDE = 860.dp

/** A quiz or a deck over the whole window (PLACE-3). */
@Composable
fun StudyWindow(m: AppModel, s: SessionModel) {
    val focus = remember { FocusRequester() }; var typing by remember { mutableStateOf(false) }; val a = s.ask; val field = remember(s.turn) { FocusRequester() }
    // The keys work without pressing anything first. With a keyboard on the screen, the user opens it by pressing the field.
    LaunchedEffect(s.turn, a?.isChecked, a?.isTurned, a?.reading, m.dialog, m.menu, s.slides) { if (m.dialog == null && m.menu == null) { withFrameNanos {}; if (a != null && !a.isChecked && !a.isTurned && a.reading == null && a.type in TEXTS && s.slides == null && !m.s.platform.isTablet) field.requestFocus() else focus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Colors.Screen).testTag("study-window")
        .pointerInput(s) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); s.input() } } }
        .onPreviewKeyEvent { s.input(); if (it.type == KeyEventType.KeyDown && m.dialog == null && m.menu == null) studyKey(m, s, it, typing) else false }.focusRequester(focus).focusable()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Top(m, s); val tip = if (s.deck == Deck.Quiz) "quiz" else "cards"
            LaunchedEffect(s) { m.showTip(tip) }; DisposableEffect(s) { onDispose { if (m.tip == tip) m.tip = null } }; TipLine(m)
            if (a != null) key(s.turn) { if (a.type == ItemType.CARD) CardFace(m, s, a) else Question(m, s, a, field) { typing = it } }
        }
        s.slides?.let { SlidesWindow(m, it) { s.slides = null } }
    }
}
private val TEXTS = setOf(ItemType.TYPED, ItemType.OPEN)

@Composable
private fun Top(m: AppModel, s: SessionModel) = Column {
    Row(Modifier.fillMaxWidth().background(Colors.Sidebar).padding(horizontal = if (LocalRoom.current.tight) 10.dp else 16.dp, vertical = if (LocalRoom.current.low) 4.dp else 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Pressable(s::leave, Modifier.size(MinTouch), if (s.deck == Deck.Quiz) "Close the quiz" else "Close the flashcards", shortcut = "Escape", background = Colors.Card, border = BorderStroke(1.dp, Colors.Line)) { Icon(Icons.X, 20.dp, Colors.Quiet) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) { Label(s.title, weight = FontWeight.Bold, maxLines = 1); ProgressBar(if (s.total == 0) 0f else s.done.toFloat() / s.total, Modifier.fillMaxWidth()) }
        val place = if (s.deck == Deck.Quiz) "Question ${minOf(s.done + 1, s.total)} of ${s.total}" else "${s.done} of ${s.total} done"
        val time = "${s.todayMs / 60_000} of ${m.book?.goal ?: 30} min"
        if (LocalNarrow.current) Column(horizontalAlignment = Alignment.End) { Quiet(place); Label(time, size = 15.sp, weight = FontWeight.Bold, maxLines = 1) } else { Quiet(place); Label(time, weight = FontWeight.Bold, maxLines = 1) }
    }
    Line()
}

// ---- questions

@Composable
private fun ColumnScope.Question(m: AppModel, s: SessionModel, a: Ask, field: FocusRequester, onTyping: (Boolean) -> Unit) {
    val scroll = rememberScrollState()
    // The result appears below, and on a small screen nobody would see it.
    LaunchedEffect(a.isChecked, a.isTurned, a.reading) { if (a.isChecked || a.isTurned || a.reading != null) { withFrameNanos {}; withFrameNanos {}; scroll.animateScrollTo(scroll.maxValue) } }
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.TopCenter) { Column(Modifier.verticalScroll(scroll).widthIn(max = WIDE).fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp).testTag("question"), Arrangement.spacedBy(18.dp)) {
        About(m, s, a, typeName(a.type, a.content.options.size, a.content.fixedOrder).let { if (a.type == ItemType.MULTIPLE) "Choose all that apply" else it })
        StudyText(m, a.item, a.content.question, Modifier.fillMaxWidth(), 21.sp, FontWeight.Bold)
        when (a.type) {
            ItemType.SINGLE, ItemType.MULTIPLE -> Options(m, a); ItemType.ORDER -> Steps(m, a); ItemType.MATCH -> Pairs(m, a)
            ItemType.TYPED -> TextInput(a.text, { s.type(a, it) }, Modifier.widthIn(max = 420.dp).fillMaxWidth().focusRequester(field).onFocusChanged { onTyping(it.hasFocus) }, label = "Your answer", onEnter = s::check, numbers = (a.content.number?.value ?: -1.0) >= 0, enabled = !a.isChecked)
            else -> TextInput(a.text, { s.type(a, it) }, Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { onTyping(it.hasFocus) }, label = "Your answer", singleLine = false, minHeight = 130.dp, enabled = !a.isChecked && !a.isTurned && a.reading == null)
        }
        if (a.type == ItemType.OPEN) OpenResult(m, s, a) else if (a.isChecked) Result(m, s, a)
    } }
    // Always in the same place, so that it can be pressed without looking.
    Box(Modifier.fillMaxWidth(), Alignment.Center) { Row(Modifier.widthIn(max = WIDE).fillMaxWidth().padding(horizontal = 20.dp, vertical = if (LocalRoom.current.low) 6.dp else 14.dp), Arrangement.End, Alignment.CenterVertically) { MainButton(m, s, a) } }
}

/** As wide as an upright phone, so that a thumb reaches it from both sides. */
@Composable fun mainSize() = if (LocalRoom.current.tight) Modifier.fillMaxWidth() else Modifier.widthIn(min = 150.dp)

@Composable
private fun MainButton(m: AppModel, s: SessionModel, a: Ask) {
    val last = s.done + 1 >= s.total && a.isChecked && (a.outcome!!.isDone || !s.comesAgain)
    if (a.isChecked) AppButton(if (last) "Finish" else "Next", s::next, mainSize(), kind = ButtonKind.Primary, enabled = !a.busy, shortcut = "Enter")
    else if (a.isTurned || a.reading != null) OpenButton(s, a)
    else AppButton("Check answer", s::check, mainSize(), kind = ButtonKind.Primary, enabled = a.isAnswered && !a.busy, shortcut = if (a.type == ItemType.OPEN) "Ctrl+Enter" else "Enter")
}

/** "One answer, Lecture 8, Indexing", and what can be done with the question after it was answered. */
@Composable
private fun About(m: AppModel, s: SessionModel, a: Ask, kind: String) {
    Row(Modifier.heightIn(min = MinTouch), verticalAlignment = Alignment.CenterVertically) {
        Quiet(listOfNotNull(kind as String?, m.library.all[a.item.lecture]?.shortName, a.item.made!!.value.topic.ifBlank { null }).joinToString(", "), Modifier.weight(1f), 2)
        if (a.isChecked || a.isTurned) MoreForItem(m, s)
    }
}

@Composable
private fun MoreForItem(m: AppModel, s: SessionModel, modifier: Modifier = Modifier) { var at by remember { mutableStateOf(Rect.Zero) }; IconButton(Icons.Ellipsis, "More for this question", { m.menu = AppModel.Menu(at, listOf(MenuItem(Icons.Trash2, if (s.deck == Deck.Quiz) "Delete question" else "Delete flashcard", true, s::delete))) }, modifier.onGloballyPositioned { at = it.boundsInRoot() }, 20.dp) }

/** A row that can be chosen. The colors never speak alone: there is always a sign and a word too. */
@Composable
private fun Choice(on: Boolean, line: Color?, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, tag: String = "option", content: @Composable RowScope.() -> Unit) =
    Pressable(onClick, modifier.fillMaxWidth().heightIn(min = 54.dp).testTag(tag).semantics { selected = on }, enabled = enabled, round = 11.dp, background = if (on) Colors.Active else Colors.Card, hover = if (on) Colors.Active else Colors.Toolbar, border = BorderStroke(if (on || line != null) 2.dp else 1.dp, line ?: if (on) Colors.Highlight else Colors.Line), align = Alignment.CenterStart) {
        Row(Modifier.fillMaxWidth().padding(14.dp, 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically, content)
    }

@Composable
private fun Options(m: AppModel, a: Ask) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    a.options.forEachIndexed { place, k ->
        val on = k in a.chosen; val right = k in a.content.correct; val shape = if (a.type == ItemType.SINGLE) CircleShape else RoundedCornerShape(7.dp)
        val line = if (!a.isChecked) null else if (right) Colors.Ok else if (on) Colors.Bad else null
        Choice(on, line, !a.isChecked, { a.choose(k) }) {
            Box(Modifier.size(30.dp).border(1.5.dp, line ?: if (on) Colors.Highlight else Colors.Before, shape), Alignment.Center) {
                if (a.isChecked && right) Icon(Icons.Check, 18.dp, Colors.Ok) else if (a.isChecked && on) Icon(Icons.X, 18.dp, Colors.Bad) else if (on && a.type == ItemType.MULTIPLE) Icon(Icons.Check, 18.dp) else Label("${'A' + place}", size = 15.sp, weight = FontWeight.Bold)
            }
            StudyText(m, a.item, a.content.options[k], Modifier.weight(1f), small = true)
            if (a.isChecked && (right || on)) Label(if (right) "Right answer" else "Your answer", weight = FontWeight.Bold, color = line!!, maxLines = 1)
        }
    }
}

@Composable
private fun Steps(m: AppModel, a: Ask) {
    fun move(i: Int, d: Int) { val l = a.steps.toMutableList(); if (i + d in l.indices) { l.add(i + d, l.removeAt(i)); a.steps = l } }
    DragColumn(a.steps, { it }, m.s.platform.isTablet, !a.isChecked, { a.steps = it }, gap = 10.dp) { i, k, dragged ->
        val right = k == i; val line = if (!a.isChecked) (if (dragged) Colors.Highlight else Colors.Line) else if (right) Colors.Ok else Colors.Bad
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).background(if (dragged) Colors.Active else Colors.Card, RoundedCornerShape(11.dp)).border(if (a.isChecked || dragged) 2.dp else 1.dp, line, RoundedCornerShape(11.dp)).padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp).testTag("step"), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Label("${i + 1}", weight = FontWeight.Bold); if (!a.isChecked) Icon(Icons.GripVertical, 18.dp, Colors.Quiet)
            StudyText(m, a.item, a.content.steps[k], Modifier.weight(1f), small = true)
            if (a.isChecked) { if (right) Icon(Icons.Check, 20.dp, Colors.Ok) else Label("should be ${k + 1}", weight = FontWeight.Bold, color = Colors.Bad); Spacer(Modifier.width(8.dp)) }
            else { IconButton(Icons.ArrowUp, "Move up", { move(i, -1) }, enabled = i > 0, size = 19.dp); IconButton(Icons.ArrowDown, "Move down", { move(i, 1) }, enabled = i < a.steps.size - 1, size = 19.dp) }
        }
    }
}

@Composable
private fun Pairs(m: AppModel, a: Ask) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (!a.isChecked) Quiet("Press a term, then its meaning. The letters show what belongs together.", maxLines = 3)
    fun letter(meaning: Int) = "${'A' + a.meanings.indexOf(meaning)}"
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) { a.content.pairs.forEachIndexed { t, p ->
            val now = a.matched[t]; val right = now == t; Choice(a.term == t && !a.isChecked, if (!a.isChecked) null else if (right) Colors.Ok else Colors.Bad, !a.isChecked, { a.term = t }, tag = "term") {
                StudyText(m, a.item, p.term, Modifier.weight(1f), small = true); if (now != null) Label(letter(now), weight = FontWeight.Bold)
                if (a.isChecked) if (right) Icon(Icons.Check, 18.dp, Colors.Ok) else Label("should be ${letter(t)}", weight = FontWeight.Bold, color = Colors.Bad)
            }
        } }
        Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) { for (k in a.meanings) Choice(false, if (a.matched.containsValue(k) && !a.isChecked) Colors.Before else null, !a.isChecked, { a.match(k) }, tag = "meaning") { Label(letter(k), weight = FontWeight.Bold); StudyText(m, a.item, a.content.pairs[k].meaning, Modifier.weight(1f), small = true) } }
    }
}

/** "tomorrow" or "in 2 days" */
private fun inDays(m: AppModel, due: Int) = (due - m.s.study.day()).let { if (it <= 1) "tomorrow" else "in $it days" }
/** When the item comes back, calculated from the real rules. */
fun comesBack(m: AppModel, s: SessionModel, a: Ask): String {
    val p = a.after ?: return ""; val again = a.outcome == Outcome.Wrong && s.comesAgain
    return if (p.learned) "It is learned." else if (again) "It comes back at the end of this session and tomorrow." else p.due?.let { "It comes back ${inDays(m, it)}." }.orEmpty()
}

@Composable
private fun Result(m: AppModel, s: SessionModel, a: Ask) = CardBox(Modifier.fillMaxWidth().testTag("result")) { Column(Modifier.padding(18.dp, 14.dp), Arrangement.spacedBy(10.dp)) {
    val right = a.outcome == Outcome.Right
    Column { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (right) Icons.Check else Icons.X, 20.dp, if (right) Colors.Ok else Colors.Bad); Label(if (right) "Right" else "Not right", size = 18.sp, weight = FontWeight.Bold, color = if (right) Colors.Ok else Colors.Bad) }; Quiet(comesBack(m, s, a), maxLines = 2) }
    if (a.type == ItemType.TYPED && !right) Label("Right answer: " + (a.content.number?.let { plain(it.value) } ?: a.content.accept.first()), weight = FontWeight.SemiBold, lineHeight = 24.sp)
    if (a.content.explanation.isNotBlank()) StudyText(m, a.item, a.content.explanation, Modifier.fillMaxWidth())
    SourceButtons(m, s, a.item)
} }

/** The pages that help, the most helpful one first. Only after answering (SRC-2). */
@Composable
fun SourceButtons(m: AppModel, s: SessionModel, i: ItemState) {
    val x = i.made!!.value; if (x.onlyInNotes || x.sources.isEmpty()) return Quiet(if (x.onlyInNotes) "Only in your handwritten notes" else "No source found")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { x.sources.forEachIndexed { n, p -> AppButton(sourceName(m, p).let { if (it.startsWith("Slide")) "Show slide ${p.page + 1}" else it }, { s.slides = SlidesOver(i.lecture, x.sources, n) }, icon = if (isAi(m, p)) Icons.Sparkles else Icons.Presentation, shortcut = if (n == 0) "S" else null) } }
}
fun isAi(m: AppModel, p: Source) = m.library.all[p.file]?.type == NodeType.AiNote
fun sourceName(m: AppModel, p: Source) = if (isAi(m, p)) "AI note, page ${p.page + 1}" else "Slide ${p.page + 1}"

// ---- flashcards

@Composable
private fun ColumnScope.CardFace(m: AppModel, s: SessionModel, a: Ask) {
    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp).padding(top = if (LocalRoom.current.low) 8.dp else 20.dp), Alignment.Center) {
        Pressable(s::turn, Modifier.widthIn(max = WIDE).fillMaxSize().testTag("card"), enabled = !a.isTurned, round = 16.dp, background = Colors.Card, hover = Colors.Card, border = BorderStroke(1.dp, Colors.Line)) {
            Column(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().padding(28.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
                // In the middle like everything else on a card. The menu is in its corner.
                Quiet(listOfNotNull(m.library.all[a.item.lecture]?.shortName, a.item.made!!.value.topic.ifBlank { null }).joinToString(", "), maxLines = 2); Middle { StudyText(m, a.item, a.content.question, size = 23.sp, weight = FontWeight.Bold) }
                if (a.isTurned) { Box(Modifier.width(56.dp).height(2.dp).background(Colors.Before)); Middle { StudyText(m, a.item, a.content.explanation, size = 18.sp) } } else Quiet("Press to see the answer")
            }
            if (a.isTurned) MoreForItem(m, s, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
    }
    Box(Modifier.fillMaxWidth(), Alignment.Center) { Column(Modifier.widthIn(max = WIDE).fillMaxWidth().padding(horizontal = 20.dp, vertical = if (LocalRoom.current.low) 6.dp else 14.dp), Arrangement.spacedBy(if (LocalRoom.current.low) 6.dp else 12.dp), Alignment.CenterHorizontally) {
        if (!a.isTurned) AppButton("Show answer", s::turn, Modifier.fillMaxWidth(), kind = ButtonKind.Primary, shortcut = "Space")
        else {
            SourceButtons(m, s, a.item)
            @Composable fun rate(n: Int, name: String, o: Outcome, modifier: Modifier) {
                val p = s.preview(a, o); val back = if (p == null) "" else if (o == Outcome.Wrong) (if (s.comesAgain) "This session, tomorrow" else "Tomorrow") else if (p.learned) "Learned" else p.due?.let { inDays(m, it).replaceFirstChar(Char::uppercase) }.orEmpty()
                Pressable({ s.rate(o) }, modifier.heightIn(min = if (LocalRoom.current.low) 60.dp else if (LocalRoom.current.tight) 92.dp else 72.dp).testTag("rate-$n"), "$n $name", enabled = !a.busy, round = 12.dp, background = Colors.Toolbar, border = BorderStroke(1.dp, Colors.LineStrong)) { Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) { Label("$n", size = 18.sp, weight = FontWeight.Bold); Label(name, weight = FontWeight.Bold, maxLines = 1); if (LocalRoom.current.let { it.tight || it.low }) Label(back, size = 13.sp, color = Colors.Quiet, maxLines = if (LocalRoom.current.low) 1 else 2, align = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 17.sp) else Quiet(back) } }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) { val four = maxWidth > 640.dp; val rates = RATES; Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) { for (row in rates.withIndex().chunked(if (four) 4 else 2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { for ((i, r) in row) rate(i + 1, r.first, r.second, Modifier.weight(1f)) } }
                IconButton(Icons.CircleQuestionMark, "What do the four buttons mean?", { ratingHelp(m, s) }, shortcut = "?")
            } }
        }
    } }
}
private val RATES = listOf("Didn’t know it" to Outcome.Wrong, "Hard" to Outcome.Hard, "Knew it" to Outcome.Right, "Easy" to Outcome.Easy)

/** Short texts in the middle of the card, longer ones as wide as they need. */
@Composable private fun Middle(content: @Composable () -> Unit) = Box(contentAlignment = Alignment.Center) { content() }

/** What the buttons mean (CARD-1). It says exactly what the rules do. */
fun ratingHelp(m: AppModel, s: SessionModel): Unit = m.show { close ->
    val a = s.ask; val missed = a != null && s.preview(a, Outcome.Easy)?.learned == false
    AppDialog("The four buttons", close, 860.dp, buttons = { AppButton("Back to the card", close, kind = ButtonKind.Primary) }) {
        for ((n, r) in listOf(
            Triple("Didn’t know it", "You couldn’t say it, or it was wrong", "Shows it again in this session and tomorrow. You start over"), Triple("Hard", "You got it, but slowly, unsure, or a part was missing", "Shows it again tomorrow. Counts as neither right nor wrong"),
            Triple("Knew it", "You said it correctly without much trouble", "First time: back in 2 days. Right again then or later: learned"), Triple("Easy", "You knew it at once and would know it in the exam", "Learned right away. It doesn’t come back"),
        ).withIndex()) Column { Line(); FlowRow(Modifier.padding(top = 12.dp), Arrangement.spacedBy(16.dp), Arrangement.spacedBy(4.dp)) { Label("${n + 1} ${r.first}", Modifier.width(150.dp), weight = FontWeight.Bold, lineHeight = 23.sp); Label(r.second, Modifier.width(270.dp), lineHeight = 23.sp); Label(r.third, Modifier.width(300.dp), color = Colors.Quiet, lineHeight = 23.sp) } }
        if (missed) Label("You already missed this card today, so it comes back tomorrow, whichever button you press now.", weight = FontWeight.SemiBold, lineHeight = 24.sp)
        Label("Say the answer in your head before you turn the card. Not sure between two? Take the lower one.", lineHeight = 24.sp)
    }
}

// ---- keys (laptop)

private fun studyKey(m: AppModel, s: SessionModel, e: KeyEvent, typing: Boolean): Boolean {
    val a = s.ask ?: return false; val c = e.utf16CodePoint.takeIf { it in 32..126 }?.toChar()?.lowercaseChar()
    if (e.key == Key.Escape) { s.close(); return true }
    if (s.slides != null) return false
    if (e.key == Key.Enter || e.key == Key.NumPadEnter) {
        // In a field with several lines, Enter is a new line.
        if (typing && a.type == ItemType.OPEN && !e.isCtrlPressed) return false
        if (a.type == ItemType.CARD) s.turn() else if (a.isChecked) s.next() else s.check(); return true
    }
    if (typing || e.isCtrlPressed || e.isAltPressed) return false
    if (a.type == ItemType.CARD) {
        if (e.key == Key.Spacebar) { s.turn(); return true }; if (!a.isTurned) return false
        if (c == '?') { ratingHelp(m, s); return true }; RATES.getOrNull((c ?: '0') - '1')?.let { s.rate(it.second); return true }
    } else if (!a.isChecked && a.options.isNotEmpty()) { val n = if (c in '1'..'6') c!! - '1' else if (c in 'a'..'f') c!! - 'a' else -1; a.options.getOrNull(n)?.let { a.choose(it); return true } }
    if (c == 's' && (a.isChecked || a.isTurned) && a.item.made!!.value.sources.isNotEmpty()) { s.slides = SlidesOver(a.item.lecture, a.item.made!!.value.sources, 0); return true }
    return false
}
