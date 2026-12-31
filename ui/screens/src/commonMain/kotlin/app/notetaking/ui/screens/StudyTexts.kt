package app.notetaking.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.application.study.Pictures
import app.notetaking.domain.model.FileRef
import app.notetaking.domain.model.ItemState
import app.notetaking.ui.canvas.pictureSize
import app.notetaking.ui.design.*

/** Any text of a question: Markdown with formulas and pictures (FILE-3, FILE-4). [small]: pictures in an option (PIC-4). */
@Composable
fun StudyText(m: AppModel, item: ItemState, text: String, modifier: Modifier = Modifier, size: TextUnit = 16.sp, weight: FontWeight = FontWeight.Normal, small: Boolean = false) =
    CompositionLocalProvider(LocalTextPictures provides { name, words -> StudyPicture(m, item.made!!.value.pictures[Pictures.plain(name)], words, if (small) 120.dp else 360.dp, !small) }) { MarkdownView(text, modifier, true, size, weight, 10) }

/** On white, because pictures usually have dark lines. Pressing it opens it large. */
@Composable
private fun StudyPicture(m: AppModel, file: FileRef?, words: String, highest: Dp, opens: Boolean) {
    // Read again when it arrives from the other device (PIC-3).
    var natural by remember(file) { mutableStateOf<IntSize?>(null) }; val here = file != null && remember(file, m.arrivals) { m.s.files.path(file.hash) } != null
    LaunchedEffect(file, m.arrivals) { val path = file?.let { m.s.files.path(it.hash) }; if (path != null) m.launchReporting("A picture could not be read.", "reading a picture of a question") { natural = m.read { pictureSize(path) } } }
    val size = natural
    if (file == null || !here || size == null) { Column(Modifier.testTag("picture-words")) { Quiet("Picture: $words", maxLines = 6); if (file == null || !here) Quiet("It is still waiting for OneDrive.") }; return }
    // In an option, a press belongs to the option (PIC-4).
    if (!opens) return Box(Modifier.testTag("picture").background(Colors.Page, RoundedCornerShape(10.dp)).semantics { contentDescription = words }) { Drawn(m, file, size, highest, Modifier.padding(8.dp)) }
    Pressable({ pictureDialog(m, file, words, size) }, Modifier.testTag("picture"), "Show larger: $words", background = Colors.Page, hover = Colors.Page, round = 10.dp) { Drawn(m, file, size, highest, Modifier.padding(8.dp)) }
}

@Composable
private fun Drawn(m: AppModel, file: FileRef, size: IntSize, highest: Dp, modifier: Modifier) = BoxWithConstraints(modifier) {
    // Never larger than it is, than the column, or than [highest].
    val k = minOf(1f, maxWidth.value / size.width, highest.value / size.height); val w = (size.width * k).dp; val h = (size.height * k).dp; m.pictures.version
    val image = m.pictures.image(file, with(LocalDensity.current) { maxOf(w, h).roundToPx() })
    Box(Modifier.size(w, h)) { if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
}

private fun pictureDialog(m: AppModel, file: FileRef, words: String, size: IntSize) {
    // It lies on top of the window it was opened from, and closing it goes back there.
    val below = m.dialog
    m.dialog = { AppDialog(words.ifBlank { "Picture" }, { m.dialog = below }, 1100.dp, buttons = { AppButton("Close", { m.dialog = below }, kind = ButtonKind.Primary) }) {
        Box(Modifier.fillMaxWidth(), Alignment.Center) { CardBox(color = Colors.Page) { Drawn(m, file, IntSize(size.width * 3, size.height * 3), 620.dp, Modifier.padding(12.dp)) } }
    } }
}

/** The first words of a question, for lists. */
fun ItemState.title(): String {
    val t = Pictures.replace(made!!.value.content.question) { "" }.lineSequence().map { it.trim().trimStart('#', ' ').replace("**", "").replace("`", "") }.firstOrNull { it.isNotEmpty() && !it.startsWith("|") }
    return t ?: made!!.value.topic.ifBlank { "Picture" }
}
