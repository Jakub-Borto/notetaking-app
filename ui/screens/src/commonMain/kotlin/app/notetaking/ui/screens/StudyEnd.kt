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

// ---- the end, and the daily goal

/** A lecture has left the queue, because everything in it is learned (QUEUE-9). */
private fun learnedToast(m: AppModel, id: Id) { val n = m.library[id] ?: return; m.toasts.show("${n.shortName} is learned", "Keep it") { m.run("The lecture could not be kept.", "keeping a lecture in the queue") { m.s.study.putBack(id); m.toasts.show("${n.shortName} stays in the queue") } } }

private fun left(m: AppModel) = m.book?.let { b -> m.library.studied().map { it to b.today(it.id).left }.filter { it.second.isNotEmpty() } }.orEmpty()
/** The goal counts as done too when nothing is left (GOAL-6). */
private fun goalIsDue(m: AppModel, ms: Long): Boolean {
    val b = m.book ?: return false; if (m.s.prefs.settings.value.goalShown == b.today) return false
    val studied = m.library.studied(); return ms >= b.goal * 60_000L || studied.isNotEmpty() && left(m).isEmpty() && studied.any { b.today(it.id).let { t -> t.done + t.extraDone > 0 } }
}

/** After every item: the goal is only said when the current one is finished, and once a day (GOAL-5). */
fun afterItem(s: SessionModel) { val b = s.m.book ?: return; if (s.todayMs >= b.goal * 60_000L && s.m.s.prefs.settings.value.goalShown != b.today) goalDialog(s.m, s, s.todayMs) {} }

fun sessionEnded(s: SessionModel) { val m = s.m; m.run("The end of the ${if (s.deck == Deck.Quiz) "quiz" else "flashcards"} could not be shown.", "ending a session") {
    val learned = m.s.study.finish(); m.refreshStudy(); val b = m.book!!; val subject = (s.subject ?: s.lecture?.let { m.library[it] }?.takeIf { it.isQueued || it.id in learned }?.let { m.library.subjectOf(it)?.id })?.let { m.library[it] }
    /** The next lecture, unless the user said "Later" today (QUEUE-6). Never two windows at once. */
    fun offer(then: (wasShown: Boolean) -> Unit) { val o = subject?.let { b.offer(it.id, it.limit) }; if (o == null || m.s.prefs.settings.value.offerLater[subject.id] == b.today) then(false) else nextLectureDialog(m, subject, o.first.id, o.second.id) { then(true) } }
    val ms = b.ms(b.today)
    if (goalIsDue(m, ms)) goalDialog(m, null, ms) { offer {} }
    else offer { wasShown -> val others = left(m).filter { it.first.id != subject?.id }; if (subject != null && others.isNotEmpty() && b.today(subject.id).left.isEmpty()) subjectDoneDialog(m, subject, others.minBy { b.today(it.first.id).share.percent }.first) else if (!wasShown) endDialog(m, s, subject) }
    for (id in learned) learnedToast(m, id)
} }

/** "Goal done" with what is left and the table. [open]: a session that is still open below. [then]: what comes after the user has decided, unless they go on. */
private fun goalDialog(m: AppModel, open: SessionModel?, ms: Long, then: () -> Unit) {
    val b = m.book ?: return; m.launchHere { m.s.prefs.update { it.copy(goalShown = b.today) } }
    m.show { close ->
        val left = left(m); val subjects = m.library.studied(); val reached = ms >= b.goal * 60_000L; val count = left.sumOf { it.second.size }; val last = left.firstOrNull { it.first.id == b.lastSubject }?.first
        fun leave(to: app.notetaking.application.Place) { close(); open?.leave(); m.go(to); then() }
        AppDialog(if (reached) "Goal done: ${b.goal} minutes" else "All done for today, ${plural(minutes(ms).toInt(), "minute")}", { close(); if (open == null) then() }, 900.dp, buttons = {
            if (open == null && count == 0) AppButton("Done", { close(); then() }, kind = ButtonKind.Primary)
            else {
                AppButton("Stop", { leave(app.notetaking.application.Place.Home) }); AppButton("Pick a subject", { leave(app.notetaking.application.Place.Study) }, kind = if (open == null && last == null) ButtonKind.Primary else ButtonKind.Normal)
                if (open != null) AppButton("Continue ${open.title.substringBeforeLast(", ")}", close, icon = Icons.Play, kind = ButtonKind.Primary) else if (last != null) AppButton("Continue ${last.name}", { close(); startSubject(m, last.id) }, icon = Icons.Play, kind = ButtonKind.Primary)
            }
        }) {
            if (count > 0) Label("${plural(count, "question")} and cards left for today: ".let { if (count == 1) "1 item left for today: " else "$count questions and cards left for today: " } + left.joinToString(", ") { "${it.second.size} ${it.first.name}" } + ". Do you want to do them?", weight = FontWeight.SemiBold, lineHeight = 24.sp)
            if (subjects.isNotEmpty()) TodayTable(m, b, subjects)
            if (count > 0) Quiet("If you stop, they wait for tomorrow.")
        }
    }
}

/** GOAL-7 */
private fun subjectDoneDialog(m: AppModel, done: NodeState, next: NodeState): Unit = m.show { close ->
    val b = m.book!!; val t = b.today(done.id); val ids = b.today(next.id).left; val cards = ids.count { id -> b.lecturesOf(next.id).any { l -> b.items(l).any { it.id == id && it.deck == Deck.Cards } } }; val quiz = ids.size - cards
    AppDialog("${done.name} is done for today", close, 640.dp, buttons = { AppButton("Stop", { close(); m.go(app.notetaking.application.Place.Home) }); AppButton("Pick a subject", { close(); m.go(app.notetaking.application.Place.Study) }); AppButton("Go on with ${next.name}", { close(); startSubject(m, next.id) }, icon = Icons.Play, kind = ButtonKind.Primary) }) {
        Label("${t.done} of ${t.all} done, ${b.ofSubject(done.id).known.percent}% known. Go on with ${next.name}?", lineHeight = 24.sp)
        CardBox(Modifier.fillMaxWidth(), Colors.Screen) { Column(Modifier.padding(16.dp, 12.dp)) { Label(next.name, weight = FontWeight.Bold); Quiet(listOfNotNull(if (quiz > 0) things(Deck.Quiz, quiz) else null, if (cards > 0) things(Deck.Cards, cards) else null).joinToString(" and ") + " left, about ${b.minutes(ids)} min", maxLines = 2) } }
    }
}

private fun nextLectureDialog(m: AppModel, subject: NodeState, next: Id, ready: Id, then: () -> Unit) {
    val n = m.library[next] ?: return then(); val r = m.library[ready] ?: return then(); val b = m.book ?: return then(); val items = b.items(next)
    fun later() { m.launchHere { m.s.prefs.update { it.copy(offerLater = it.offerLater + (subject.id to b.today)) } } }
    m.show { close -> AppDialog("Ready for ${n.shortName}?", { close(); later(); then() }, 620.dp, buttons = {
        AppButton("Later", { close(); later(); then() })
        if (items.isEmpty()) AppButton("Get files for AI", { close(); m.go(app.notetaking.application.Place.Inside(n.id)); aiFilesDialog(m, n, PromptUse.Quiz) }, icon = Icons.Sparkles, kind = ButtonKind.Primary)
        else AppButton("Start ${n.shortName}", { close(); m.run("The lecture could not be started.", "starting a lecture") { m.s.study.start(n.id); m.refreshStudy(); m.toasts.show("${n.shortName} is started. Its questions are there today."); then() } }, icon = Icons.Play, kind = ButtonKind.Primary)
    }) {
        val l = b.lecture(ready)!!; Label("${r.name} is ${b.ofLecture(ready).known.percent}% known.", weight = FontWeight.SemiBold, lineHeight = 24.sp)
        CardBox(Modifier.fillMaxWidth(), Colors.Screen) { Column(Modifier.padding(16.dp, 12.dp)) { Label(n.name, weight = FontWeight.Bold); Quiet(if (items.isEmpty()) "No questions yet" else "${plural(items.size, "new item")}, about ${b.minutes(items.map { it.id })} min") } }
        if (l.inQueue) Quiet("${r.shortName} stays in the queue. Its last questions still come back on their days.", maxLines = 3)
    } }
}

private fun endDialog(m: AppModel, s: SessionModel, subject: NodeState?): Unit = m.show { close ->
    // What is left of the same: the other deck of the lecture, or of the subject.
    val b = m.book; val other = if (s.deck == Deck.Quiz) Deck.Cards else Deck.Quiz; val n = s.lecture?.let { m.library[it] }; val more = (if (n != null) b?.due(n.id, other)?.size else subject?.let { b?.today(it.id, other)?.left?.size }) ?: 0
    AppDialog(if (s.deck == Deck.Quiz) "Quiz done" else "Flashcards done", close, buttons = {
        if (more > 0) { AppButton("Close", close); AppButton("Start ${things(other, more)}", { close(); if (n != null) startLecture(m, n, other) else startSubject(m, subject!!.id, other) }, icon = Icons.Play, kind = ButtonKind.Primary) } else AppButton("Close", close, kind = ButtonKind.Primary)
    }) { Label("You did ${things(s.deck, s.total)}. ${if (s.atOnce == s.total) (if (s.total == 1) "It was right at once" else "All of them were right at once") else "${s.atOnce} of them ${if (s.atOnce == 1) "was" else "were"} right at once"}.", lineHeight = 24.sp) }
}
