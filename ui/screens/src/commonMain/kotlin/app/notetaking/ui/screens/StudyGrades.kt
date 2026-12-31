package app.notetaking.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Outcome
import app.notetaking.ui.design.*

// Open answers. With a key, Haiku reads them (GRADE-7, GRADE-8). Without one, the user compares and gives the score (GRADE-9).

fun checkOpen(s: SessionModel, a: Ask) { if (s.m.s.grading.key.value.isEmpty()) a.isTurned = true else s.send(a) }

/** What is at the place of "Check answer" until there is a score. */
@Composable
fun OpenButton(s: SessionModel, a: Ask) {
    if (a.reading == Reading.Later) AppButton("Next", s::goOn, Modifier.widthIn(min = 150.dp), kind = ButtonKind.Primary)
    else if (a.isTurned) Quiet("Give your answer a score to go on.", maxLines = 2)
}

@Composable
fun OpenResult(m: AppModel, s: SessionModel, a: Ask) {
    if (a.reading == null && !a.isTurned && !a.isChecked) return
    val key by m.s.grading.key.collectAsState(); val g = a.grade
    CardBox(Modifier.fillMaxWidth().testTag("result")) { Column(Modifier.padding(18.dp, 14.dp), Arrangement.spacedBy(12.dp)) {
        if (a.reading != null) {
            if (a.reading == Reading.Now) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Turning(Colors.Quiet); Label("Haiku is reading your answer…", lineHeight = 24.sp) }
            else { Label("Saved. It will be graded when you’re online.", weight = FontWeight.SemiBold, lineHeight = 24.sp); ModelAnswer(m, a.item); SourceButtons(m, s, a.item) }
            return@Column
        }
        a.said?.let { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.TriangleAlert, 20.dp); Label("$it Your answer is saved. Compare it yourself this time.", lineHeight = 23.sp) } }
        if (a.isChecked) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).widthIn(min = 220.dp)) { Label("${a.score} of 10", size = 22.sp, weight = FontWeight.Bold); Quiet((if (a.outcome == Outcome.Right) "Right. " else "8 or more counts as right. ") + comesBack(m, s, a), maxLines = 3) }
            if (g != null) NotFair(a.score, !a.busy) { s.rescore(a, it) }
        }
        if (g != null) GradeBoxes(g)
        ModelAnswer(m, a.item)
        if (g == null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("How many points is your answer worth?", weight = FontWeight.Bold); ScoreRow(a.score, !a.busy) { s.scoreAlone(a, it) }; if (!a.isChecked) Quiet("8 or more counts as right.")
            if (key.isEmpty()) Quiet("Haiku can grade this for you. Add a key in Settings, “Keys and IDs”.", maxLines = 2)
        }
        SourceButtons(m, s, a.item)
    } }
}

/** "Not fair? Change it" (GRADE-7). */
@Composable
private fun NotFair(score: Int, enabled: Boolean, change: (Int) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    Quiet("Not fair? Change it"); val line = BorderStroke(1.dp, Colors.Line)
    Pressable({ change(score - 1) }, Modifier.size(MinTouch), "One point less", enabled && score > 0, border = line) { Icon(Icons.Minus, 18.dp, if (score > 0) Colors.Text else Colors.Quiet) }
    Pressable({ change(score + 1) }, Modifier.size(MinTouch), "One point more", enabled && score < 10, border = line) { Icon(Icons.Plus, 18.dp, if (score < 10) Colors.Text else Colors.Quiet) }
}

/** Up to four boxes, two next to each other where there is room. */
@Composable
fun GradeBoxes(g: Grade) {
    val texts = listOf("Correct" to g.correct, "Could say more" to g.more, "Missed" to g.missed, "Wrong" to g.wrong).filter { it.second.isNotBlank() }; if (texts.isEmpty()) return
    BoxWithConstraints { val columns = if (maxWidth > 520.dp && texts.size > 1) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { for (row in texts.chunked(columns)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
            for ((title, text) in row) Column(Modifier.weight(1f).fillMaxHeight().border(1.dp, Colors.Line, RoundedCornerShape(10.dp)).padding(14.dp, 11.dp).testTag("grade-$title"), Arrangement.spacedBy(4.dp)) { Label(title, weight = FontWeight.Bold); Label(text, lineHeight = 23.sp) }
        } }
    }
}

@Composable
fun ModelAnswer(m: AppModel, item: ItemState) {
    val c = item.made!!.value.content; Label("Model answer", weight = FontWeight.Bold); StudyText(m, item, c.answer, Modifier.fillMaxWidth()); val all = c.points.sumOf { it.score }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (p in c.points) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Label("${((p.score / all) * 100).toInt() / 10.0}".removeSuffix(".0"), Modifier.widthIn(min = 30.dp), color = Colors.Quiet, weight = FontWeight.Bold, lineHeight = 23.sp); Label(p.text, Modifier.weight(1f), lineHeight = 23.sp) } }
}

/** 0 to 10. */
@Composable
private fun ScoreRow(score: Int, enabled: Boolean, onScore: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    for (n in 0..10) { val on = score == n; Pressable({ onScore(n) }, Modifier.size(MinTouch), "$n of 10 points", enabled = enabled, background = if (on) Colors.Active else Colors.Card, hover = if (on) Colors.Active else Colors.Hover, border = BorderStroke(if (n >= Outcome.ENOUGH) 1.5.dp else 1.dp, if (on) Colors.Highlight else if (n >= Outcome.ENOUGH) Colors.Ok else Colors.Line)) { Label("$n", weight = FontWeight.Bold) } }
}

// ---- answers that were graded later

/** A small line in Study (GRADE-8). */
@Composable
fun GradedLine(m: AppModel) {
    val news by m.s.grading.news.collectAsState(); val unscored by m.s.grading.unscored.collectAsState(); val waiting by m.s.grading.waiting.collectAsState(); val problem by m.s.grading.problem.collectAsState(); val key by m.s.grading.key.collectAsState()
    val waits = waiting > 0; val mine = problem.takeIf { waits && it !is app.notetaking.application.study.GradeProblem.Temporary }
    if (news.isEmpty() && unscored.isEmpty() && !waits) return
    CardBox(Modifier.fillMaxWidth().testTag("graded")) { FlowRow(Modifier.fillMaxWidth().padding(16.dp, 10.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).widthIn(min = 240.dp)) {
            if (news.isNotEmpty()) Label(if (news.size == 1) "1 answer was graded" else "${news.size} answers were graded", weight = FontWeight.SemiBold)
            if (unscored.isNotEmpty()) Label(if (unscored.size == 1) "1 answer needs a score from you" else "${unscored.size} answers need a score from you", weight = FontWeight.SemiBold)
            if (waits) Quiet(plural(waiting, "answer") + (if (waiting == 1) " waits" else " wait") + " for a grade. " + (if (key.isEmpty()) "Add a key in Settings, “Keys and IDs”, or give the score yourself." else mine?.text ?: "It comes when you’re online."), maxLines = 4)
        }
        if (waits && mine != null && key.isNotEmpty()) AppButton("Try again", { m.s.grading.wake() }, icon = Icons.RefreshCw)
        AppButton("Show", { m.run("The answers could not be read.", "showing graded answers") { gradedDialog(m, m.s.grading.toShow()) } })
    } }
}

private fun gradedDialog(m: AppModel, all: List<Pair<ItemState, AnswerState>>): Unit = m.show { close ->
    fun done() { close(); m.run("It could not be saved that you saw the grades.", "closing graded answers") { m.s.grading.seen() } }
    AppDialog("Your open answers", ::done, 820.dp, buttons = { AppButton("Done", ::done, kind = ButtonKind.Primary) }) {
        for ((item, first) in all) { var a by remember(first.id) { mutableStateOf(first) }; var busy by remember(first.id) { mutableStateOf(false) }; val g = a.grade?.value
            fun score(n: Int) { busy = true; m.run("The score could not be changed.", "changing a score") { try { m.s.study.score(item, a.id, n); m.s.grading.scored(a.id); a = m.store.answers(item.id).first { it.id == a.id } } finally { busy = false } } }
            CardBox(Modifier.fillMaxWidth().testTag("graded-answer"), Colors.Screen) { Column(Modifier.padding(16.dp, 13.dp), Arrangement.spacedBy(10.dp)) {
                StudyText(m, item, item.made!!.value.content.question, Modifier.fillMaxWidth(), 17.sp, FontWeight.Bold); Column { Quiet("Your answer"); Label(a.made!!.value.given, lineHeight = 23.sp) }
                if (a.score >= 0) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), itemVerticalAlignment = Alignment.CenterVertically) { Label("${a.score} of 10", Modifier.weight(1f), 20.sp, FontWeight.Bold); if (g != null) NotFair(a.score, !busy, ::score) }
                if (g != null) GradeBoxes(g); ModelAnswer(m, item)
                if (g == null) { Label("How many points is your answer worth?", weight = FontWeight.Bold); ScoreRow(a.score, !busy, ::score) }
            } }
        }
    }
}

// ---- the key (GRADE-2)

@Composable
fun HaikuKey(m: AppModel) {
    val g = m.s.grading; val saved by g.key.collectAsState(); var text by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    fun act(block: suspend () -> Unit) { if (busy) return; busy = true; m.run("The key could not be saved.", "saving the key") { try { block() } finally { busy = false } } }
    val month by produceState<Pair<Int, Double>?>(null, saved) { value = m.read { g.since(monthStart(m.s.study.nowMs())) } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextInput(text, { text = it; result = null }, Modifier.fillMaxWidth(), label = "Anthropic key, for grading open answers", placeholder = saved.ifEmpty { "sk-ant-…" }, monospace = true)
        Quiet("Encrypted and saved only on this device. It is only ever sent to Anthropic, and only when an open answer is graded.", maxLines = 3)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (text.isNotBlank()) AppButton("Save key", { act { g.setKey(text); text = ""; result = true to "Saved. Only the last four characters are shown from now on." } })
            if (saved.isNotEmpty() || text.isNotBlank()) AppButton(if (busy) "Testing…" else "Test key", { act { if (text.isNotBlank()) { g.setKey(text); text = "" }; val p = g.test(); result = (p == null) to (p?.text ?: "The key works.") } })
            if (saved.isNotEmpty()) AppButton("Remove key", { act { g.removeKey(); result = true to "The key was removed from this device." } })
        }
        result?.let { (ok, t) -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (ok) Icons.CircleCheck else Icons.TriangleAlert, 20.dp, if (ok) Colors.Ok else Colors.Text); Label(t, lineHeight = 22.sp) } }
        month?.takeIf { it.first > 0 }?.let { (n, cost) -> Quiet("This month: ${plural(n, "answer")} graded, about ${dollars(cost)}.") }
    }
}

/** Small amounts need more digits: "$0.0005", "$0.12". */
fun dollars(d: Double): String { val digits = if (d < 0.01) 4 else if (d < 0.1) 3 else 2; var p = 1L; repeat(digits) { p *= 10 }; val n = kotlin.math.round(d * p).toLong(); return "\$${n / p}.${(n % p).toString().padStart(digits, '0')}" }
