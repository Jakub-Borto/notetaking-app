package app.notetaking.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.shortName
import app.notetaking.domain.model.*
import app.notetaking.domain.study.Outcome
import app.notetaking.ui.design.*

internal fun things(deck: Deck, n: Int) = plural(n, if (deck == Deck.Quiz) "question" else "flashcard")

// ---- starting and resetting

fun nothingDue(m: AppModel, n: NodeState, deck: Deck, all: Int): Unit = m.show { close ->
    AppDialog("Nothing is due today", close, buttons = { AppButton("Close", close); AppButton("Practice all $all", { close(); startLecture(m, n, deck, true) }, icon = Icons.Play, kind = ButtonKind.Primary) }) {
        Label("Everything here waits for its day. You can practice anyway: right answers before their day change nothing, wrong ones count.", lineHeight = 24.sp)
    }
}

/** All items are new again. Questions and study time stay (RESET-1). */
fun resetDialog(m: AppModel, n: NodeState, deck: Deck): Unit = m.show { close ->
    fun name(d: Deck) = if (d == Deck.Quiz) "quiz" else "flashcards"
    val other = if (deck == Deck.Quiz) Deck.Cards else Deck.Quiz; val hasOther = m.book?.items(n.id)?.any { it.deck == other } == true; var both by remember { mutableStateOf(false) }
    fun reset() { close(); m.run("The progress could not be reset.", "resetting progress") {
        val left = m.library[n.id]?.queueSet?.value?.let { !it.on && it.learned } == true
        val done = m.s.study.reset(n.id, if (both) setOf(deck, other) else setOf(deck)); m.toasts.show("Progress was reset", "Undo") { m.run("The reset could not be undone.", "undoing a reset") { m.s.study.undoReset(n.id, done); m.toasts.show("Your progress is back") } }
        if (left) againDialog(m, n)
    } }
    AppDialog("Reset progress of the ${name(deck)}?", close, buttons = { AppButton("Cancel", close); AppButton("Reset progress", ::reset, icon = Icons.RotateCcw, kind = ButtonKind.Primary) }) {
        Label("All its items become new again. The questions stay, and so does your study time.", lineHeight = 24.sp)
        if (hasOther) CheckRow("Also reset the ${name(other)}", both, { both = it })
    }
}

private fun againDialog(m: AppModel, n: NodeState): Unit = m.show { close ->
    AppDialog("Study ${n.shortName} again?", close, buttons = { AppButton("Not now", close); AppButton("Add to Study", { close(); m.run("The lecture could not be added to Study.", "adding a lecture to Study") { m.s.study.putBack(n.id); m.toasts.show("${n.shortName} is in Study again") } }, kind = ButtonKind.Primary) }) { Label("It had left the queue, because everything was learned.", lineHeight = 24.sp) }
}

// ---- open answers without a key: the user compares and gives the score (GRADE-9)

fun checkOpen(s: SessionModel, a: Ask) { a.isTurned = true }

@Composable
fun OpenButton(m: AppModel, s: SessionModel, a: Ask) = Quiet("Give your answer a score to go on.", maxLines = 2)

@Composable
fun OpenResult(m: AppModel, s: SessionModel, a: Ask) {
    if (!a.isTurned && !a.isChecked) return
    CardBox(Modifier.fillMaxWidth().testTag("result")) { Column(Modifier.padding(18.dp, 14.dp), Arrangement.spacedBy(12.dp)) {
        if (a.isChecked) Column { Label("${a.score} of 10", size = 22.sp, weight = FontWeight.Bold); Quiet((if (a.outcome == Outcome.Right) "Right. " else "8 or more counts as right. ") + comesBack(m, s, a), maxLines = 3) }
        ModelAnswer(m, a)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Label("How many points is your answer worth?", weight = FontWeight.Bold); ScoreRow(a) { s.scoreAlone(a, it) }; if (!a.isChecked) Quiet("8 or more counts as right.") }
        SourceButtons(m, s, a.item)
    } }
}

@Composable
fun ModelAnswer(m: AppModel, a: Ask) {
    Label("Model answer", weight = FontWeight.Bold); StudyText(m, a.item, a.content.answer, Modifier.fillMaxWidth())
    val all = a.content.points.sumOf { it.score }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (p in a.content.points) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Label("${((p.score / all) * 100).toInt() / 10.0}".removeSuffix(".0"), Modifier.widthIn(min = 30.dp), color = Colors.Quiet, weight = FontWeight.Bold, lineHeight = 23.sp); Label(p.text, Modifier.weight(1f), lineHeight = 23.sp) } }
}

/** 0 to 10. */
@Composable
private fun ScoreRow(a: Ask, onScore: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    for (n in 0..10) { val on = a.score == n; Pressable({ onScore(n) }, Modifier.size(MinTouch), "$n of 10 points", enabled = !a.busy, background = if (on) Colors.Active else Colors.Card, hover = if (on) Colors.Active else Colors.Hover, border = BorderStroke(if (n >= Outcome.ENOUGH) 1.5.dp else 1.dp, if (on) Colors.Highlight else if (n >= Outcome.ENOUGH) Colors.Ok else Colors.Line)) { Label("$n", weight = FontWeight.Bold) } }
}

// ---- the end

fun sessionEnded(s: SessionModel) { val m = s.m; m.run("The end of the ${if (s.deck == Deck.Quiz) "quiz" else "flashcards"} could not be shown.", "ending a session") {
    val learned = m.s.study.finish(); m.refreshStudy(); endDialog(m, s); for (id in learned) learnedToast(m, id)
} }

/** A lecture has left the queue, because everything in it is learned (QUEUE-9). */
fun learnedToast(m: AppModel, id: Id) { val n = m.library[id] ?: return; m.toasts.show("${n.shortName} is learned", "Keep it") { m.run("The lecture could not be kept.", "keeping a lecture in the queue") { m.s.study.putBack(id); m.toasts.show("${n.shortName} stays in the queue") } } }

private fun endDialog(m: AppModel, s: SessionModel): Unit = m.show { close ->
    val n = s.lecture?.let { m.library[it] }; val other = if (s.deck == Deck.Quiz) Deck.Cards else Deck.Quiz; val more = if (n != null) m.book?.due(n.id, other)?.size ?: 0 else 0
    AppDialog(if (s.deck == Deck.Quiz) "Quiz done" else "Flashcards done", close, buttons = {
        if (more > 0) { AppButton("Close", close); AppButton("Start ${things(other, more)}", { close(); startLecture(m, n!!, other) }, icon = Icons.Play, kind = ButtonKind.Primary) } else AppButton("Close", close, kind = ButtonKind.Primary)
    }) { Label("You did ${things(s.deck, s.total)}. ${if (s.atOnce == s.total) "All of them were right at once" else "${s.atOnce} of them ${if (s.atOnce == 1) "was" else "were"} right at once"}.", lineHeight = 24.sp) }
}
