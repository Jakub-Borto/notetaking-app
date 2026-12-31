package app.notetaking.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.Library
import app.notetaking.application.Place
import app.notetaking.application.shortName
import app.notetaking.domain.model.*
import app.notetaking.domain.study.*
import app.notetaking.ui.design.*

// ---- what is needed in several places

/** Subjects with lectures in their queue, as they are in the hierarchy (PLACE-1). */
fun Library.studied(): List<NodeState> = subjects.filter { queue(it.id).isNotEmpty() }
/** "18 of 30 min" for whole minutes. */
fun minutes(ms: Long) = ms / 60_000
fun hours(ms: Long): String { val min = minutes(ms); return if (min < 60) "$min min" else "${min / 60} h ${min % 60} min" }
/** "8 questions, 3 lectures" */
private fun StudyBook.describe(ids: List<Id>, deck: Deck): String { val lectures = lectures.count { l -> items(l.id).any { it.id in ids } }; return plural(ids.size, if (deck == Deck.Quiz) "question" else "card") + ", " + plural(lectures, "lecture") }

/** Goes on with a subject: its quiz first, then its flashcards. */
fun startSubject(m: AppModel, subject: Id, deck: Deck? = null) { m.run("The quiz could not be opened.", "opening a quiz") {
    val b = m.book ?: return@run; val s = m.library[subject] ?: return@run; val d = deck ?: Deck.entries.firstOrNull { b.today(subject, it).left.isNotEmpty() } ?: return@run
    m.openSession("${s.name}, ${if (d == Deck.Quiz) "quiz" else "flashcards"}", d, null, subject, b.today(subject, d).left)
} }

/** The subject to go on with: the one studied last, or the first one with work. */
fun nextSubject(m: AppModel): NodeState? { val b = m.book ?: return null; val open = m.library.studied().filter { b.today(it.id).left.isNotEmpty() }; return open.firstOrNull { it.id == b.lastSubject } ?: open.firstOrNull() }

/** Changes a number in steps of 5. The number follows every press at once, also when the one before is not saved yet. */
@Composable
private fun Stepper(m: AppModel, value: Int, range: IntRange, unit: String, down: String, up: String, save: suspend (Int) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    var wanted by remember { mutableStateOf<Int?>(null) }; var waiting by remember { mutableStateOf(0) }; val saved by rememberUpdatedState(value); val now = wanted ?: value
    fun change(d: Int) { val n = ((wanted ?: saved) + 5 * d).coerceIn(range); wanted = n; waiting++; m.run("The number could not be saved.", "changing a number in steps") { try { save(n) } finally { if (--waiting == 0) wanted = null } } }
    val text = "$now$unit"; val canDown = now > range.first; val canUp = now < range.last
    val line = BorderStroke(1.dp, Colors.Line)
    Pressable({ change(-1) }, Modifier.size(MinTouch), down, canDown, background = Colors.Card, border = line) { Icon(Icons.Minus, 18.dp, if (canDown) Colors.Text else Colors.Quiet) }
    Label(text, Modifier.widthIn(min = 58.dp), weight = FontWeight.Bold, maxLines = 1)
    Pressable({ change(1) }, Modifier.size(MinTouch), up, canUp, background = Colors.Card, border = line) { Icon(Icons.Plus, 18.dp, if (canUp) Colors.Text else Colors.Quiet) }
}

/** Minutes per day for everything together, the same on both devices (GOAL-1). */
@Composable
fun GoalStepper(m: AppModel) { val g = m.book?.goal ?: StudyGoal.DEFAULT; Stepper(m, g, 5..240, " min", "Five minutes less", "Five minutes more") { m.s.study.goal(it); m.refreshStudy() } }

@Composable
fun LimitStepper(m: AppModel, s: NodeState) = Stepper(m, s.limit, 50..100, "%", "Less for ${s.name}", "More for ${s.name}") { m.s.study.limit(s.id, it) }

// ---- on Home

/** Above Recent, always. While nothing is in Study, it says how to begin (TODAY-4). */
@Composable
fun StudyCard(m: AppModel, library: Library) {
    val b = m.book ?: return; val subjects = library.studied(); val open = Deck.entries.associateWith { d -> subjects.count { b.today(it.id, d).left.isNotEmpty() } }; val quizzes = open.getValue(Deck.Quiz); val decks = open.getValue(Deck.Cards)
    if (subjects.isEmpty()) return CardBox(Modifier.fillMaxWidth().testTag("study-card")) { FlowRow(Modifier.fillMaxWidth().padding(18.dp, 14.dp), Arrangement.spacedBy(20.dp), Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).widthIn(min = 260.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).background(Colors.Line, RoundedCornerShape(11.dp)), Alignment.Center) { Icon(Icons.BookOpen, 24.dp) }
            Column { Label("Nothing is in Study yet", size = 17.sp, weight = FontWeight.Bold); Quiet("Open a lecture with questions and press “Add to Study”.", maxLines = 3) }
        }
        AppButton("Open", { m.go(Place.Study) })
    } }
    val nothing = subjects.all { s -> b.queue(s.id).all { b.items(it.id).isEmpty() } }
    val text = if (nothing) "No questions yet" else if (quizzes + decks == 0) "All done for today" else listOfNotNull(if (quizzes > 0) if (quizzes == 1) "1 quiz" else "$quizzes quizzes" else null, if (decks > 0) plural(decks, "flashcard deck") else null).joinToString(" and ") + " for today"
    CardBox(Modifier.fillMaxWidth().testTag("study-card")) { FlowRow(Modifier.fillMaxWidth().padding(18.dp, 14.dp), Arrangement.spacedBy(20.dp), Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1.4f).widthIn(min = 260.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).background(Colors.Line, RoundedCornerShape(11.dp)), Alignment.Center) { Icon(Icons.BookOpen, 24.dp) }
            Column { Label(text, size = 17.sp, weight = FontWeight.Bold); Quiet(subjects.joinToString(", ") { it.name }) }
        }
        Column(Modifier.weight(1f).widthIn(min = 180.dp), Arrangement.spacedBy(8.dp)) { val ms = b.ms(b.today); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Label("${minutes(ms)} of ${b.goal} min", weight = FontWeight.Bold, maxLines = 1); Quiet("studied today") }; ProgressBar(ms / (b.goal * 60_000f), Modifier.fillMaxWidth()) }
        AppButton("Open", { m.go(Place.Study) }, kind = ButtonKind.Primary)
    } }
}

// ---- the page

@Composable
private fun StudyFrame(m: AppModel, title: @Composable RowScope.() -> Unit, tip: String, content: @Composable ColumnScope.() -> Unit) {
    // The day may have changed since the numbers were calculated.
    LaunchedEffect(Unit) { m.refreshStudy(); m.showTip(tip) }; DisposableEffect(Unit) { onDispose { if (m.tip == tip) m.tip = null } }
    Column { TopBar(m, title) { SyncButton(m, "Sync all") { syncNow(m, null, "all") } }; TipLine(m)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 28.dp, end = 28.dp, top = 4.dp, bottom = 32.dp).testTag("content"), Arrangement.spacedBy(18.dp), content = content) }
}

@Composable
fun StudyScreen(m: AppModel) = StudyFrame(m, { Title("Study") }, "study") {
    val library by m.store.library.collectAsState(); val b = m.book ?: return@StudyFrame; val subjects = library.studied(); var week by remember { mutableStateOf(false) }
    if (subjects.isEmpty()) {
        CardBox(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), Arrangement.spacedBy(8.dp)) { Label("Nothing is in Study yet", size = 18.sp, weight = FontWeight.Bold); Label("First mark a folder as a subject: open the folder and press “Mark as subject”.", lineHeight = 24.sp); Label("Then open one of its lectures and press “Add to Study”.", lineHeight = 24.sp) } }
        return@StudyFrame
    }
    val next = nextSubject(m); val ms = b.ms(b.today)
    CardBox(Modifier.fillMaxWidth().testTag("goal")) { FlowRow(Modifier.fillMaxWidth().padding(18.dp, 16.dp), Arrangement.spacedBy(24.dp), Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).widthIn(min = 260.dp), Arrangement.spacedBy(10.dp)) { FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) { Label("${minutes(ms)} min", size = 24.sp, weight = FontWeight.Bold); Label("of ${b.goal} min today, all subjects together", color = Colors.Quiet, lineHeight = 22.sp) }; ProgressBar(ms / (b.goal * 60_000f), Modifier.fillMaxWidth().height(10.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Quiet("Daily goal"); GoalStepper(m) }
        if (next != null) AppButton((if (b.lastSubject == next.id) "Continue " else "Start ") + next.name, { startSubject(m, next.id) }, icon = Icons.Play, kind = ButtonKind.Primary)
    } }
    GradedLine(m)
    Label("For today", size = 18.sp, weight = FontWeight.Bold)
    BoxWithConstraints { val columns = if (maxWidth > 860.dp) 3 else if (maxWidth > 560.dp) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { for (row in subjects.chunked(columns)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(16.dp)) { for (s in row) TodayCard(m, b, s, Modifier.weight(1f).fillMaxHeight()); repeat(columns - row.size) { Spacer(Modifier.weight(1f)) } } }
    }
    ProgressHead("Progress", week) { week = it }
    if (week) WeekBars(b, null)
    ProgressTable("Subject", week, subjects.map { s -> rowOf(m, b, s, week) { m.go(Place.Subject(s.id)) } }, total(b, subjects.map { it.id }, week), b.goal)
    Legend(); NextDay(m)
}

@Composable
private fun TodayCard(m: AppModel, b: StudyBook, s: NodeState, modifier: Modifier) = CardBox(modifier.testTag("today-${s.name}")) { Column(Modifier.padding(16.dp, 10.dp)) {
    val left = b.today(s.id).left
    Pressable({ m.go(Place.Subject(s.id)) }, Modifier.fillMaxWidth().heightIn(min = 54.dp), "Open ${s.name}", round = 8.dp, align = Alignment.CenterStart) { Row(Modifier.padding(4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Icons.Folder, 24.dp, FolderColor.of(s.color).color); Column(Modifier.weight(1f)) { Label(s.name, size = 17.sp, weight = FontWeight.Bold, maxLines = 1); Quiet(if (left.isEmpty()) (if (b.queue(s.id).all { b.items(it.id).isEmpty() }) "No questions yet" else "Done for today") else "${left.size} left, about ${b.minutes(left)} min") }; Icon(Icons.ChevronRight, 18.dp, Colors.Quiet) } }
    for (d in Deck.entries) { val ids = b.today(s.id, d).left; if (ids.isEmpty()) continue; Line(Modifier.padding(vertical = 8.dp)); Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (d == Deck.Quiz) Icons.CircleQuestionMark else Icons.Layers, 20.dp); Column(Modifier.weight(1f)) { Label(if (d == Deck.Quiz) "Quiz" else "Flashcards", weight = FontWeight.Bold); Quiet(b.describe(ids, d), maxLines = 2) }; AppButton("Start", { startSubject(m, s.id, d) }, Modifier.testTag("start-${s.name}-${d.name}")) } }
} }

// ---- progress (PROG-1 to PROG-7)

@Composable
private fun ProgressHead(text: String, week: Boolean, onChange: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) { Label(text, Modifier.weight(1f), 18.sp, FontWeight.Bold); Segments(listOf(false to "Today", true to "This week"), week, onChange, Modifier.width(230.dp)) }

/** One line of the table. [note]: below the name. [dropped]: why the percentages fell (PROG-4). */
class ProgressRow(val name: String, val ms: Long?, val today: TodaysWork?, val standing: Standing?, val dropped: String? = null, val note: String? = null, val open: (() -> Unit)? = null)

private fun day(b: StudyBook, week: Boolean) = if (week) b.monday else b.today
private fun dropped(m: AppModel, b: StudyBook, s: NodeState, week: Boolean): String? = b.startedSince(s.id, day(b, week)).takeIf { it.isNotEmpty() }?.joinToString(", ") { m.library[it.id]?.shortName ?: "" }?.let { "$it added" }
private fun rowOf(m: AppModel, b: StudyBook, s: NodeState, week: Boolean, open: (() -> Unit)?) = ProgressRow(s.name, if (week) b.week(b.lecturesOf(s.id)).sum() else b.ms(b.today, b.lecturesOf(s.id)), b.today(s.id), b.ofSubject(s.id, day(b, week)), dropped(m, b, s, week), open = open)
private fun total(b: StudyBook, subjects: List<Id>, week: Boolean): ProgressRow { val t = subjects.map { b.today(it) }; return ProgressRow("Total", if (week) b.week().sum() else b.ms(b.today), TodaysWork(t.sumOf { it.done }, t.sumOf { it.all }, t.sumOf { it.extraDone }, t.sumOf { it.extra }, emptyList()), null) }

@Composable
private fun TodayShare(t: TodaysWork, bold: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
    if (t.all == 0 && t.extra == 0) { Quiet("nothing today"); return@Column }
    // A lecture that was started today although the day had its list already: all of it is extra.
    if (t.all == 0) { FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Label("${t.extra} extra", weight = FontWeight.Bold); Quiet("${t.extraDone} done") }; if (!bold) ProgressBar(t.extraDone.toFloat() / t.extra, Modifier.fillMaxWidth().height(8.dp)); return@Column }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Label("${t.share.percent}%", weight = FontWeight.Bold); Quiet("${t.done} of ${t.all}"); if (t.extra > 0) Quiet("+ ${t.extra} extra" + if (t.extraDone > 0) ", ${t.extraDone} done" else "") }
    if (!bold) ProgressBar(t.share.percent / 100f, Modifier.fillMaxWidth().height(8.dp))
}

@Composable
private fun StandingCell(now: Share, before: Share, dropped: String?) = Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
    val fell = dropped != null && now.percent < before.percent
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { if (fell) { Label("${before.percent} to ${now.percent}%", weight = FontWeight.Bold); Quiet(dropped!!, maxLines = 2) } else { Label("${now.percent}%", weight = FontWeight.Bold); Quiet(if (now.percent == before.percent) "no change" else "was ${before.percent}%") } }
    ShareBar(now, before)
}

@Composable
fun ProgressTable(first: String, week: Boolean, rows: List<ProgressRow>, last: ProgressRow?, goal: Int? = null) = CardBox(Modifier.fillMaxWidth().testTag("progress")) { BoxWithConstraints { val narrow = maxWidth < 620.dp; val showTime = rows.any { it.ms != null }; Column {
    val names = listOfNotNull(first, if (showTime) "Time" else null, if (week) null else "Today’s work", if (week) "Known since Monday" else "Known", if (week) "Learned since Monday" else "Learned")
    if (!narrow) Row(Modifier.padding(16.dp, 10.dp), Arrangement.spacedBy(20.dp)) { for (t in names) Quiet(t, Modifier.weight(1f)) }
    for (r in rows + listOfNotNull(last)) { if (!narrow || r !== rows.first()) Line(); val isLast = r === last
        val name: @Composable (Modifier) -> Unit = { mod -> Column(mod) { val open = r.open; if (open != null) Pressable(open, Modifier.heightIn(min = 30.dp), "Open ${r.name}", round = 6.dp, align = Alignment.CenterStart) { androidx.compose.foundation.text.BasicText(r.name, style = textStyle(16.sp, FontWeight.Bold).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) } else Label(r.name, weight = FontWeight.Bold, lineHeight = 22.sp); r.note?.let { Quiet(it, maxLines = 2) } } }
        val time: (@Composable () -> Unit)? = if (!showTime) null else { { Label(r.ms?.let { if (isLast && !week && goal != null) "${minutes(it)} of $goal min" else hours(it) }.orEmpty(), weight = if (isLast) FontWeight.Bold else FontWeight.Normal) } }
        val work: (@Composable () -> Unit)? = if (week) null else { { r.today?.let { TodayShare(it, isLast) } } }
        val known: @Composable () -> Unit = { r.standing?.let { StandingCell(it.known, it.knownBefore, r.dropped) } ?: if (!isLast) Quiet("Not started") else Unit }; val learned: @Composable () -> Unit = { r.standing?.let { StandingCell(it.learned, it.learnedBefore, r.dropped) } ?: if (!isLast) Quiet("Not started") else Unit }
        if (narrow) Column(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(10.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { name(Modifier.weight(1f)); time?.invoke() }; work?.let { w -> Column { if (!isLast) Quiet("Today’s work"); w() } }; if (!isLast || r.standing != null) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Column(Modifier.weight(1f)) { Quiet("Known"); known() }; Column(Modifier.weight(1f)) { Quiet("Learned"); learned() } } }
        else Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(20.dp)) { name(Modifier.weight(1f)); time?.let { t -> Box(Modifier.weight(1f)) { t() } }; work?.let { w -> Box(Modifier.weight(1f)) { w() } }; Box(Modifier.weight(1f)) { known() }; Box(Modifier.weight(1f)) { learned() } }
    }
} } }

/** For the window that says that the goal is done. */
@Composable
fun TodayTable(m: AppModel, b: StudyBook, subjects: List<NodeState>) = ProgressTable("Subject", false, subjects.map { rowOf(m, b, it, false, null) }, total(b, subjects.map { it.id }, false), b.goal)

@Composable
private fun Legend() = Label("Known: your last answer was right. Learned: right on two different days in a row. The light part of a bar is what you gained.", color = Colors.Quiet, size = 15.sp, lineHeight = 22.sp)

private val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
/** Minutes of every day of this week. */
@Composable
private fun WeekBars(b: StudyBook, lectures: Set<Id>?) = CardBox(Modifier.fillMaxWidth().testTag("week")) { Column(Modifier.padding(18.dp, 14.dp), Arrangement.spacedBy(12.dp)) {
    val week = b.week(lectures); val most = (week.maxOrNull() ?: 0).coerceAtLeast(1); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Label("${hours(week.sum())} this week", weight = FontWeight.Bold); if (lectures == null) Quiet("all subjects") }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) { week.forEachIndexed { i, ms -> val today = b.monday + i == b.today; Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        if (ms > 0) Quiet("${minutes(ms)} min"); Box(Modifier.widthIn(max = 78.dp).fillMaxWidth().height((3 + 70 * ms / most).toInt().dp).background(if (ms == 0L) Colors.Line else if (today) Colors.OnActive else Colors.Before, RoundedCornerShape(5.dp))); Label(DAYS[i], size = 15.sp, weight = FontWeight.SemiBold)
    } } }
} }

/** Only in test builds: the learning rules can be tried without waiting for days (TEST-6). */
@Composable
fun NextDay(m: AppModel) { if (!m.s.isTest) return
    FlowRow(Modifier.fillMaxWidth().dashedBorder(Colors.Line).padding(16.dp, 10.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        val b = m.book; Quiet("Only in this test app: it is ${b?.let { DAYS[it.today - it.monday] }.orEmpty()}" + if (m.s.study.daysAhead > 0) ", ${plural(m.s.study.daysAhead, "day")} ahead" else "", Modifier.weight(1f), 2)
        AppButton("Next day", { m.run("The day could not be changed.", "trying the next day") { m.nextDay() } }, icon = Icons.ChevronRight)
    }
}

// ---- one subject

@Composable
fun SubjectScreen(m: AppModel, s: NodeState) = StudyFrame(m, {
    // Where there is little room, the name is more important than the way to it.
    BoxWithConstraints { val room = maxWidth > 340.dp; Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (room) { Pressable({ m.go(Place.Study) }, Modifier.heightIn(min = MinTouch), hover = Color.Transparent) { Label("Study", Modifier.padding(vertical = 8.dp), 20.sp, FontWeight.SemiBold, Colors.Quiet, 1) }; Icon(Icons.ChevronRight, 18.dp, Colors.Quiet) }; Title(s.name, Modifier.weight(1f, fill = false))
    } }
}, "queue") {
    val library by m.store.library.collectAsState(); val b = m.book ?: return@StudyFrame; var week by remember { mutableStateOf(false) }; val queue = library.queue(s.id); val left = Deck.entries.associateWith { b.today(s.id, it).left }; val all = left.values.flatten()
    CardBox(Modifier.fillMaxWidth().testTag("now")) { FlowRow(Modifier.fillMaxWidth().padding(18.dp, 14.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        val quiz = left.getValue(Deck.Quiz).size; val cards = left.getValue(Deck.Cards).size; val none = queue.all { b.items(it.id).isEmpty() }
        Column(Modifier.weight(1f).widthIn(min = 260.dp)) {
            Label(if (queue.isEmpty()) "The queue is empty" else if (none) "No questions yet" else if (all.isEmpty()) "Done for today" else listOfNotNull(if (quiz > 0) things(Deck.Quiz, quiz) else null, if (cards > 0) things(Deck.Cards, cards) else null).joinToString(" and ") + " left, about ${b.minutes(all)} min", size = 18.sp, weight = FontWeight.Bold)
            val waiting = b.waiting(s.id, s.limit); Quiet("${plural(minutes(b.ms(b.today, b.lecturesOf(s.id))).toInt(), "minute")} on ${s.name} today." + if (waiting >= 2) " $waiting lectures waiting." else "", maxLines = 2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (cards > 0) AppButton("Start flashcards", { startSubject(m, s.id, Deck.Cards) }, icon = Icons.Play, kind = if (quiz == 0) ButtonKind.Primary else ButtonKind.Normal)
        if (quiz > 0) AppButton("Start quiz", { startSubject(m, s.id, Deck.Quiz) }, icon = Icons.Play, kind = ButtonKind.Primary) }
    } }
    // Started ones, also those that are learned and left the queue.
    val lectures = b.lectures.filter { it.subject == s.id && (it.inQueue || it.isFinished) }.mapNotNull { l -> library[l.id]?.let { it to l } }
    if (lectures.isNotEmpty()) {
        ProgressHead("Progress by lecture", week) { week = it }
        if (week) WeekBars(b, b.lecturesOf(s.id))
        ProgressTable("Lecture", week, lectures.map { (n, l) -> val on = b.isStarted(l) || l.isFinished; ProgressRow(n.name, if (week) b.week(setOf(l.id)).sum() else b.ms(b.today, setOf(l.id)), if (on) b.today(listOf(l)) else TodaysWork(0, 0, 0, 0, emptyList()), if (on) b.ofLecture(l.id, day = day(b, week)) else null, note = if ((l.startedMs ?: 0) >= StudyDay.startMs(day(b, week), zoneMinutes(m.s.study.nowMs()))) (if (week) "added this week" else "added today") else if (l.isFinished) "learned" else null) { m.go(Place.Inside(n.id)) } }, rowOf(m, b, s, week, null))
        Legend()
    }
    QueueBox(m, b, s, queue); NextDay(m)
}
