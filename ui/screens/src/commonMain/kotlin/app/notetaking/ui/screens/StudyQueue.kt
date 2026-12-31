package app.notetaking.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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

/** "1st", "2nd", "3rd", "4th" */
fun nth(n: Int) = "$n" + if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }

// ---- the queue of a subject (QUEUE-2 to QUEUE-5)

@Composable
fun QueueBox(m: AppModel, b: StudyBook, s: NodeState, queue: List<NodeState>) = CardBox(Modifier.fillMaxWidth().testTag("queue")) { Column(Modifier.padding(18.dp, 12.dp)) {
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).widthIn(min = 220.dp)) { Label("Queue", size = 18.sp, weight = FontWeight.Bold); Quiet(if (queue.isEmpty()) "Add the lectures you want to learn. New ones go to the end." else "Lectures open in this order. Drag them or use the arrows.", maxLines = 2) }
        AppButton("Add lectures", { addLecturesDialog(m, s) }, icon = Icons.Plus, kind = if (queue.isEmpty()) ButtonKind.Primary else ButtonKind.Normal)
    }
    // While dragging, the rows follow the hand. It is saved when they are let go.
    var order by remember(queue.map { it.id }) { mutableStateOf(queue) }; val states = b.states(s.id)
    fun place(id: Id, before: Id?) { m.run("The queue could not be changed.", "changing the order of the queue") { m.s.study.place(id, before) } }
    fun save() { val old = queue.map { it.id }; val now = order.map { it.id }; if (old == now) return
        // The one that was moved is the one without which both are the same.
        val moved = now.firstOrNull { old - it == now - it } ?: return; place(moved, now.getOrNull(now.indexOf(moved) + 1)) }
    DragColumn(order, { it.id }, m.s.platform.isTablet, true, { order = it }, onDone = ::save) { i, n, dragged ->
        val items = b.items(n.id); val state = states[n.id] ?: QueueState.Waiting; val left = b.lecture(n.id)?.let { b.today(listOf(it)).left.size } ?: 0; val st = b.ofLecture(n.id)
        Column(Modifier.background(if (dragged) Colors.Toolbar else Colors.Card, RoundedCornerShape(8.dp)).testTag("queued-${n.name}")) { Line(); FlowRow(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).widthIn(min = 230.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Icons.GripVertical, 20.dp, Colors.Quiet); Column { Label(n.name, weight = FontWeight.Bold, maxLines = 2); Quiet(if (items.isEmpty()) "No questions yet" else if (state != QueueState.Learning) plural(items.size, "item") else "${st.known.percent}% known, ${st.learned.percent}% learned" + if (left > 0) ", $left left today" else "", maxLines = 2) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(if (state == QueueState.Learning) Colors.Active else Colors.Card, RoundedCornerShape(8.dp)).border(1.dp, if (state == QueueState.Learning) Colors.Active else Colors.Line, RoundedCornerShape(8.dp)).padding(12.dp, 7.dp)) { Label(when (state) { QueueState.Learning -> "Learning"; QueueState.UpNext -> "Up next"; QueueState.Waiting -> "Waiting" }, size = 15.sp, color = if (state == QueueState.Learning) Colors.OnActive else Colors.Text, maxLines = 1) }
            if (items.isEmpty()) AppButton("Get files for AI", { m.go(Place.Inside(n.id)); aiFilesDialog(m, n, PromptUse.Quiz) }) else if (state != QueueState.Learning) AppButton("Start now", { startNow(m, s, n) })
            val up = { place(n.id, queue[i - 1].id) }; val down = { place(n.id, queue.getOrNull(i + 2)?.id) }
            fun remove() { m.run("The lecture could not be removed.", "removing a lecture from the queue") { m.s.study.remove(n.id); m.toasts.show("Removed. Progress is kept.", "Undo") { m.run("The lecture could not be put back.", "putting a lecture back") { m.s.study.putBack(n.id) } } } }
            if (LocalRoom.current.tight) {
                // Three more buttons do not fit on an upright phone.
                var at by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }; val same = queue.size == order.size
                IconButton(Icons.Ellipsis, "More for ${n.shortName}", { m.menu = AppModel.Menu(at, listOfNotNull(MenuItem(Icons.ArrowUp, "Move up") { up() }.takeIf { i > 0 && same }, MenuItem(Icons.ArrowDown, "Move down") { down() }.takeIf { i < order.size - 1 && same }, MenuItem(Icons.X, "Remove from the queue") { remove() })) }, Modifier.onGloballyPositioned { at = it.boundsInRoot() }, 20.dp)
            } else Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(Icons.ArrowUp, "Move ${n.shortName} up", up, enabled = i > 0 && queue.size == order.size, size = 19.dp); IconButton(Icons.ArrowDown, "Move ${n.shortName} down", down, enabled = i < order.size - 1, size = 19.dp)
                IconButton(Icons.X, "Remove ${n.shortName} from the queue", ::remove, size = 19.dp)
            } }
        } }
    }
} }

private fun addLecturesDialog(m: AppModel, s: NodeState): Unit = m.show { close ->
    val library by m.store.library.collectAsState(); val b = m.book; val free = library.lecturesOf(s.id).filter { !it.isQueued }; var chosen by remember { mutableStateOf(emptySet<Id>()) }; val count = free.count { it.id in chosen }
    AppDialog("Add lectures to ${s.name}", close, buttons = { AppButton("Cancel", close); AppButton(if (count == 0) "Add" else "Add ${plural(count, "lecture")}", { close(); m.run("The lectures could not be added.", "adding lectures to the queue") { m.s.study.add(free.map { it.id }.filter { it in chosen }); m.toasts.show("${plural(count, "lecture")} added") } }, kind = ButtonKind.Primary, enabled = count > 0) }) {
        if (free.isEmpty()) Label("Every lecture of this subject is in the queue already.", lineHeight = 24.sp) else Quiet("They go to the end of the queue, in this order.", maxLines = 2)
        Column { for (n in free) { val items = b?.items(n.id)?.size ?: 0; CheckRow(n.name, n.id in chosen, { on -> chosen = if (on) chosen + n.id else chosen - n.id }, if (b?.lecture(n.id)?.isFinished == true) "learned" else if (items == 0) "No questions yet" else plural(items, "item")) } }
    }
}

/** Advice, never a lock (QUEUE-5). */
fun startNow(m: AppModel, s: NodeState, n: NodeState) {
    val b = m.book ?: return; fun start() { m.run("The lecture could not be started.", "starting a lecture") { m.s.study.start(n.id); m.toasts.show("${n.shortName} is started. Its questions are there today.") } }
    val last = b.lectures.filter { it.subject == s.id && it.inQueue && b.isStarted(it) }.maxByOrNull { it.startedMs ?: 0 }; val known = last?.let { b.ofLecture(it.id).known }
    if (last == null || known!!.reaches(s.limit)) return start()
    val l = m.library[last.id] ?: return start(); val wrong = b.items(l.id).filter { !b.progress(it).known }
    m.show { close -> AppDialog("Start ${n.shortName} already?", close, 620.dp, buttons = {
        AppButton("Cancel", close); AppButton("Start anyway", { close(); start() })
        AppButton("Repeat mistakes", { close(); val d = Deck.entries.first { d -> wrong.any { it.deck == d } }; m.run("The quiz could not be opened.", "repeating mistakes") { m.openSession("${l.shortName}, mistakes", d, l.id, s.id, wrong.filter { it.deck == d }.map { it.id }) } }, icon = Icons.RotateCcw, kind = ButtonKind.Primary)
    }) { Label("${l.name} is only ${known.percent}% known. New lectures open at ${s.limit}%. Repeat the mistakes first?", lineHeight = 24.sp) } }
}

// ---- from the lecture and the folder (SUB-1 to SUB-3)

fun addToStudy(m: AppModel, n: NodeState) {
    val library = m.library; val s = library.subjectOf(n); val folders = library.path(n).dropLast(1).filter { it.type == NodeType.Folder }.reversed()
    fun add(name: String, mark: Id?) = m.run("The lecture could not be added to Study.", "adding a lecture to Study") { if (mark != null) m.s.study.mark(mark, true); m.s.study.add(listOf(n.id)); m.toasts.show("${n.shortName} is in the $name queue", "Undo") { m.run("The lecture could not be removed.", "removing a lecture from the queue") { m.s.study.remove(n.id) } } }
    if (s != null) { add(s.name, null); return }
    if (folders.isEmpty()) { m.show { close -> AppDialog("The lecture needs a folder first", close, buttons = { AppButton("Cancel", close); AppButton("Move to…", { close(); moveDialog(m, n) }, icon = Icons.FolderInput, kind = ButtonKind.Primary) }) { Label("In Study, a lecture belongs to a subject, and a subject is a folder. Move this lecture into a folder, then add it to Study.", lineHeight = 24.sp) } }; return }
    m.show { close -> AppDialog("Which folder is the subject?", close, buttons = { AppButton("Cancel", close) }) {
        Label("Its lectures can be added to Study. Other folders stay as they are.", lineHeight = 24.sp)
        Column { for (f in folders) { Line(); Pressable({ close(); add(f.name, f.id) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), f.name, round = 6.dp, align = Alignment.CenterStart) { Row(Modifier.padding(8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Icons.Folder, 22.dp, FolderColor.of(f.color).color); Label(f.name, weight = FontWeight.Bold, maxLines = 1) } } } }
    } }
}

fun markSubject(m: AppModel, n: NodeState, on: Boolean) { m.run("The mark could not be changed.", "marking a subject") { m.s.study.mark(n.id, on); if (on) m.toasts.show("${n.name} is a subject now") else m.toasts.show("${n.name} is no subject any more. Progress is kept.", "Undo") { m.run("The mark could not be changed.", "marking a subject") { m.s.study.mark(n.id, true) } } } }

/** On the page of a folder. */
@Composable
fun SubjectBar(m: AppModel, n: NodeState) = CardBox(Modifier.fillMaxWidth().testTag("subject-bar")) { FlowRow(Modifier.fillMaxWidth().padding(16.dp, 12.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
    val b = m.book; val on = n.isSubject; val st = if (on) b?.ofSubject(n.id) else null
    Row(Modifier.weight(1f).widthIn(min = 220.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Icons.BookOpen, 24.dp, if (on) Colors.Text else Colors.Quiet); Column { Label(if (on) "This folder is a subject" else "Not a subject", weight = FontWeight.Bold); Quiet(if (!on) "Mark it, so you can add its lectures to Study" else if (b == null || b.queue(n.id).isEmpty() && st?.known?.all == 0) "Nothing in its queue yet" else "In Study. ${st!!.known.percent}% known, ${st.learned.percent}% learned", maxLines = 2) } }
    if (on) { AppButton("Remove mark", { markSubject(m, n, false) }); AppButton("Open in Study", { m.go(Place.Subject(n.id)) }) } else AppButton("Mark as subject", { markSubject(m, n, true) })
} }

/** The limit of every subject (QUEUE-8). */
fun limitsDialog(m: AppModel): Unit = m.show { close ->
    val library by m.store.library.collectAsState()
    AppDialog("When to offer the next lecture", close, buttons = { AppButton("Done", close, kind = ButtonKind.Primary) }) {
        Label("The next lecture of a queue is offered when so much of the last one is known, and after at least two days.", lineHeight = 24.sp)
        if (library.subjects.isEmpty()) Label("There are no subjects yet.", color = Colors.Quiet)
        Column { for (s in library.subjects) { Line(); Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Icons.Folder, 22.dp, FolderColor.of(s.color).color); Label(s.name, Modifier.weight(1f), weight = FontWeight.Bold, maxLines = 1); LimitStepper(m, s) } } }
    }
}
