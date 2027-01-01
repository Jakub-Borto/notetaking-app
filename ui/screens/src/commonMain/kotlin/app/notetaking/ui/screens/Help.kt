package app.notetaking.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notetaking.ui.design.*

/** One topic of the help page (HELP-1). */
class HelpTopic(val title: String, val text: String)

val HELP = listOf(
    HelpTopic("Writing", "The pen draws, one finger scrolls and two fingers zoom. Your palm and fingers never leave marks. On the laptop, draw with the left mouse button."),
    HelpTopic("Erasing", "Hold the button on the S Pen, or the right mouse button, to erase. It stays an eraser until you let go of the button and lift the pen. The circle shows what will be erased."),
    HelpTopic("Laser pointer", "For explaining something: what you draw disappears a few seconds after you lift the pen. When you draw again before that, everything lights up again. It is never saved or synced."),
    HelpTopic("Pens", "Press a pen to use it. On a phone, all pens are behind one button. Press it again to change its color and thickness. Only new writing changes."),
    HelpTopic("Undo", "Undo and redo work for everything on the pages. Every note has its own history until you close the app."),
    HelpTopic("Page types", "A4 is a normal page. Endless A4 grows down while you write. Custom pages can be resized at every edge and corner. A slide page shows one slide with space around it."),
    HelpTopic("Whiteboard", "A note without edges, under “New”. Move and write in every direction. “Show everything” brings back whatever you have written, wherever you are."),
    HelpTopic("Making a page smaller", "Writing outside the new edge is cut off, images and text boxes stay while any part is visible. Undo brings everything back."),
    HelpTopic("Lasso", "Draw around things to select them. Then you can move, resize, rotate, copy, duplicate or delete them. “Duplicate” puts a copy right next to them. Nothing moves without being selected first. To paste on the tablet, hold a finger on the page."),
    HelpTopic("Shapes", "Choose a shape and drag on the page to place it. You can also draw a shape by hand and hold the pen still at the end: it becomes a clean one. Keep the pen down and move it to change the end of a line or the size of a shape."),
    HelpTopic("Text boxes", "Choose the text tool and press on the page to type, or press a text to change it. Drag the dots on its frame to make it wider, narrower, taller or shorter. Drag the frame itself or the round handle below it to move it. The box is always tall enough for its text."),
    HelpTopic("Lists", "In a text box, type a minus and a space, or press the list button. Enter begins the next point, Tab goes one level deeper and Shift+Tab goes back. Enter in an empty point ends the list."),
    HelpTopic("Snapping", "What you move or resize with the lasso snaps to the edges of other things, also when they are scrolled away or on the page before or after. The size of a page snaps to A4 and to your other pages. A line that you draw from the shapes or by holding the pen still becomes level, upright or diagonal when it is close to that. Everything else that you draw never snaps. The “Snap” button turns all of it off."),
    HelpTopic("Slides", "Import a PDF into a lecture. Then choose the slides you want in a note. Each slide gets its own page, and you can write on the slide and around it."),
    HelpTopic("Several files at once", "A lecture takes as many notes, slides, recordings and AI notes as you like. To choose several files at once: on the tablet or phone, hold the first one, press the others and then “Select”. On the laptop, hold Ctrl and click them."),
    HelpTopic("Dragging files into a lecture", "On the laptop, drag files from the Explorer or the desktop into an open lecture. The boxes where they belong light up: PDFs go into “Slides” or “AI notes”, audio into “Recordings”, and zips into “Quiz” or “Flashcards”. Where you let go is where they go, after you confirm the list of files."),
    HelpTopic("Syncing", "“Sync all” is on every screen and always syncs everything in the app, wherever you press it. Your own changes are never overwritten."),
    HelpTopic("Quick sync", "Turn it on inside a note to send ink straight to your other device on the same Wi-Fi or hotspot. University Wi-Fi may block it; a phone hotspot works."),
    HelpTopic("Two versions of a text box", "When you changed the same text box on several devices, all versions stay on the page until you choose. Each says which device it is from."),
    HelpTopic("Version history", "Press Save to mark a point in the history of a note. You can go back to any point, and nothing is deleted by that."),
    HelpTopic("Bin", "Deleted pages, notes, lectures and folders stay in the bin for 30 days on all devices. If you deleted something on one device while another one had new work in it, that one asks you: “Keep deleted” or “Restore”."),
    HelpTopic("Prompts", "A lecture uses its own prompt, or the closest one from the folders above it. The speech bubble shows which folders and lectures have their own. Long instructions fit into an MD file: press “Add MD file” below the prompt. It comes along with the files for AI, and the copied prompt tells Claude to open it."),
    HelpTopic("Getting files for AI", "Press “Get files for AI” in a lecture and choose a prompt. The prompt is copied and the files that fit are prepared. On the laptop they are one zip in your Downloads folder. For notes, give both to Claude, save the answer as a PDF, and add it under “AI notes”. It opens in a tab next to your notes."),
    HelpTopic("Making questions", "Choose “Quiz and flashcards” in “Get files for AI” and give Claude the prompt and the files. It makes two files, one with questions and one with flashcards. Press “Import” in the box “Quiz” for the first and in the box “Flashcards” for the second. On the laptop you can also drop them on the lecture. “More questions” adds new ones later, and your progress stays. “...” on a box shows all of them, to read or delete one, and deletes all at once."),
    HelpTopic("Study", "Study shows what to repeat today. First mark a folder as a subject, then open one of its lectures and press “Add to Study”. Now Home has a card that opens Study. From a lecture you can always start its quiz or its flashcards alone. When today’s work is done, “Practice” takes everything again. Only wrong answers change something then."),
    HelpTopic("Known and learned", "Known means that your last answer was right. Learned means that it was right on two different days in a row. After a right answer, a question comes back in 2 days. After a wrong one it comes back at the end of the quiz and tomorrow. What is learned doesn’t come back. The light part of a bar is what you gained today."),
    HelpTopic("The queue", "The lectures of a subject open one after the other. The next one is offered when you know enough of the last one and have studied it on two days. How much is enough is in Settings. “Start now” starts a lecture earlier. A lecture leaves the queue when everything in it is learned."),
    HelpTopic("Study goal", "The minutes per day count for all subjects together and on all devices, but only while a quiz or flashcards are open. After one minute without doing anything the time stops. A study day ends at 4:00 at night."),
    HelpTopic("Flashcards", "Say the answer in your head, turn the card and press what fits: “Didn’t know it”, “Hard”, “Knew it” or “Easy”. Every button says when the card comes back. The question mark explains them."),
    HelpTopic("Open answers", "Claude Haiku can read your answer, give it points and say what is missing. This needs your own key from Anthropic, in Settings under “Keys and IDs”, on each device. Without a key you compare your answer yourself. Without internet the answer is saved and graded later."),
    HelpTopic("Keys in a quiz", "On the laptop: 1 to 6 or A to F choose an option, Enter checks and goes on, S shows the slide. In an open answer, Enter begins a new line and Ctrl+Enter checks. For cards, Space turns the card and 1 to 4 rate it. Escape closes the slide, and then the quiz."),
    HelpTopic("Three prompts", "Every folder and lecture can have a prompt for notes, one for quiz and flashcards, and one for more questions. One that is empty is taken from the folder above."),
    HelpTopic("Recordings", "Import a recording into a lecture and press it to listen. The sound waves show 30 seconds, and you can drag them to an exact place. The line below is the whole recording: press or drag to go somewhere. You can jump 10 seconds and choose the speed. On the laptop, use the space bar and the arrow keys."),
    HelpTopic("Sharing into the app", "On the tablet and the phone: share a recording, a PDF or a question file from another app, choose this app and then the lecture. The lectures you used last come first, and “New lecture” makes one. For a PDF it asks whether these are slides or AI notes."),
    HelpTopic("Without Wi-Fi", "Notes, questions and answers are tiny and always sync. For recordings, PDFs and large pictures the app asks first: “Now” uses your mobile data, “Wait for Wi-Fi” sends or gets them as soon as there is Wi-Fi. A hotspot counts as mobile data. While files are moving, a notification says so, also when the app is closed."),
    HelpTopic("Folder colors", "Press the three dots on a folder and choose “Change color”."),
    HelpTopic("Moving things", "Press the three dots and choose “Move to…”, or drag a folder or lecture in the hierarchy. On the tablet, hold it first."),
    HelpTopic("Order of folders", "Drag a folder in the hierarchy between two others. The blue line shows where it goes. On the tablet, hold it first. Dropping it on the middle of a folder moves it inside."),
    HelpTopic("Backups", "Once a day, the first device that is synced makes a backup in OneDrive for all of them. The last two days and one from about a week ago are kept. In Settings, “Restore a backup” goes back to one of them on all devices: what is new since then goes to the bin, and you can undo it. Every device also keeps one backup of its own and one from before every update. Settings can also export everything as ordinary files."),
    HelpTopic("When something goes wrong", "A window shows the exact error. Press “Copy error” and paste it to Claude Code. It never contains what you wrote."),
)

@Composable
fun HelpScreen(m: AppModel) = Column {
    var search by remember { mutableStateOf("") }
    TopBar(m, { Title("Help") })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = edge(), end = edge(), bottom = 32.dp).widthIn(max = 900.dp).testTag("content"), Arrangement.spacedBy(12.dp)) {
        TextInput(search, { search = it }, Modifier.fillMaxWidth(), "Search the help page")
        val words = search.trim().split(' ').filter { it.isNotEmpty() }
        val found = HELP.filter { m.s.platform.hasQuickSync || it.title != "Quick sync" }.filter { t -> words.all { t.title.contains(it, true) || t.text.contains(it, true) } }
        for (t in found) CardBox(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) { Label(t.title, weight = FontWeight.Bold); Label(t.text, color = Colors.Quiet, lineHeight = 23.sp) } }
        if (found.isEmpty()) Label("Nothing found for “$search”.", color = Colors.Quiet)
    }
}
