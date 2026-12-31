package app.notetaking.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.DeletedWork
import app.notetaking.domain.model.*
import app.notetaking.ui.design.*

/** "your laptop", "your laptop and phone", or "“Old tablet”" for a name that is no ordinary word. */
fun yours(names: String): String {
    /* Until 3.0.0 the laptop had a longer name. */ val all = names.split(" and ").filter { it.isNotEmpty() }.map { if (it == "Windows laptop") "Laptop" else it }; if (all.isEmpty()) return "another device"
    return if (all.all { it.lowercase() in setOf("tablet", "laptop", "phone") }) "your " + all.joinToString(" and ") { it.lowercase() } else all.joinToString(" and ") { "“$it”" }
}
/** The device with this ID, as the user calls it. */
fun AppModel.deviceName(id: String): String = if (id == store.device) "this ${s.platform.word}" else yours(s.sync.devices.value.firstOrNull { it.id == id }?.name.orEmpty())

private fun whatIsNew(w: DeletedWork) = listOf(w.notes to "note", w.pages to "page", w.strokes to "stroke", w.texts to "text box", w.pictures to "picture", w.questions to "question", w.other to "other change").filter { it.first > 0 }.joinToString(", ") { (n, word) -> plural(n, word) }
private fun nameOf(w: DeletedWork) = if (w.note != null) "A page of “${w.name}”" else "“${w.name}”"

/**
 * Something was deleted elsewhere while this device had new work in it, and the user decides (SYNC3-9). Closing the window
 * is the same as "Keep deleted": it stays in the bin with the new work. Several things are one list.
 */
fun deletedDialog(m: AppModel): Unit = m.show { close ->
    val list by m.s.deletions.open.collectAsState(); val here = m.s.platform.word; var looking by remember { mutableStateOf(false) }; val one = list.singleOrNull()
    // Also when it is closed with Back or by pressing next to it.
    DisposableEffect(Unit) { onDispose { if (!looking) m.run("Your decision could not be saved.", "keeping something deleted") { m.s.deletions.done(m.s.deletions.open.value.mapTo(HashSet()) { it.id }) } } }
    LaunchedEffect(list.isEmpty()) { if (list.isEmpty()) close() }
    fun show(w: DeletedWork) { looking = true; showDeleted(m, w) }
    fun keep(w: DeletedWork) { m.run("Your decision could not be saved.", "keeping something deleted") { m.s.deletions.done(setOf(w.id)); m.toasts.show("${nameOf(w)} stays in the bin, with your new work, for 30 days") } }
    fun restore(w: DeletedWork) { m.run("It could not be restored.", "restoring from the bin") {
        if (w.note == null) m.s.organizer.restore(w.id) else m.store.page(w.id)?.let { m.s.organizer.restorePage(it) }
        m.s.deletions.done(setOf(w.id)); m.toasts.show("${nameOf(w)} is back on all devices, with your new work")
    } }
    AppDialog(if (one != null) "${nameOf(one)} was deleted while this $here was offline" else "${list.size} things were deleted while this $here was offline", close, 640.dp, buttons = {
        if (one != null) { AppButton("Show", { show(one) }); AppButton("Keep deleted", { keep(one) }); AppButton("Restore", { restore(one) }, kind = ButtonKind.Primary) } else AppButton("Keep all deleted", close)
    }) {
        for (w in list) key(w.id) { Column(Modifier.fillMaxWidth().testTag("deleted-${w.id}"), Arrangement.spacedBy(6.dp)) {
            if (one == null) { Line(); Label(nameOf(w), Modifier.padding(top = 8.dp), weight = FontWeight.Bold) }
            Label("Deleted ${if (w.forGood) "permanently " else ""}on ${m.deviceName(w.device)}: ${exactly(w.atMs)}", lineHeight = 24.sp)
            Label("Last changed on this $here: ${exactly(w.changedMs)}", lineHeight = 24.sp)
            Quiet("New on this $here: ${whatIsNew(w)}", maxLines = 3)
            if (one == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { AppButton("Show", { show(w) }); AppButton("Keep deleted", { keep(w) }); AppButton("Restore", { restore(w) }) }
        } }
        Quiet("“Keep deleted” leaves ${if (one != null) "it" else "them"} in the bin for 30 days, with your new work. “Restore” brings ${if (one != null) "it" else "them"} back on all devices.", maxLines = 4)
    }
}

/** Only for reading. Going back returns to the question. */
private fun showDeleted(m: AppModel, w: DeletedWork): Unit = m.show {
    val library by m.store.library.collectAsState(); fun back() = deletedDialog(m)
    val nodes = if (w.note != null) emptyList() else library.all[w.id]?.let { n -> listOf(n) + library.inside(n) }.orEmpty()
    val pages by produceState<List<Pair<String, List<PageState>>>?>(null, w) { value = m.read { if (w.note != null) listOf("" to listOfNotNull(m.store.page(w.id))) else nodes.filter { it.type == NodeType.Note }.map { n -> n.name to m.store.pages(n.id).filter { p -> p.isShown } } } }
    // The system's Back closes a window. This one leads back to the question.
    DisposableEffect(Unit) { onDispose { if (m.dialog == null && m.s.deletions.open.value.isNotEmpty()) back() } }
    AppDialog("${nameOf(w)}, as it is now in the bin", ::back, 760.dp, buttons = { AppButton("Back", ::back, kind = ButtonKind.Primary) }) {
        nodes.filter { it.type != NodeType.Note && it.id != w.id }.let { l -> if (l.isNotEmpty()) Quiet("Also in it: ${l.take(12).joinToString { it.name }}${if (l.size > 12) " and ${l.size - 12} more" else ""}", maxLines = 4) }
        val notes = pages
        if (notes == null) Later { Doing("Drawing the pages…", null) }
        else for ((name, list) in notes) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (name.isNotEmpty() && notes.size > 1) Label(name, weight = FontWeight.Bold)
            if (list.isEmpty()) Quiet("No pages")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { for (p in list.take(40)) key(p.id) {
                // Drawn now, so that the new work is in it. A stored preview can still be the one from before.
                val image by produceState<ImageBitmap?>(null, p) { value = m.read { m.drawn(p, m.store.objects(p.id).filter { it.isShown }, if (list.size == 1) 840 else 420) } }; val width = if (list.size == 1) 420.dp else 210.dp
                image?.let { Image(it, "Page", Modifier.width(width).background(Colors.Page)) } ?: Box(Modifier.size(width, width * 1.41f).background(Colors.Page))
            } }
        }
    }
}
