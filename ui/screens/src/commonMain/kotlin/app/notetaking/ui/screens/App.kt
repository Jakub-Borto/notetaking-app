package app.notetaking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.notetaking.application.Place
import app.notetaking.domain.model.NodeType
import app.notetaking.ui.design.*

/** Android's own Back button and gesture. Does nothing on the laptop. */
@Composable expect fun SystemBack(enabled: Boolean, onBack: () -> Unit)

/** The whole window: hierarchy, the selected place, and everything that can lie on top. */
@Composable
fun App(m: AppModel) {
    val labels = remember { HoverLabels() }; val keyboard = remember { KeyboardUse() }
    CompositionLocalProvider(LocalHoverLabels provides labels, LocalKeyboardUse provides keyboard, LocalShowShortcuts provides !m.s.platform.isTablet) {
        AppTheme {
            val fonts = figtree(); val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
            remember(resolver) { m.texts = app.notetaking.ui.canvas.ComposeTexts(resolver, fonts); 0 }
            SystemBack(m.dialog != null || m.menu != null || m.session != null || m.foldersOpen || m.nav.place != Place.Home) { if (m.menu != null) m.menu = null else if (m.dialog != null) m.dialog = null else if (m.session != null) m.session?.close() else if (m.foldersOpen) m.foldersOpen = false else if (!m.stepOutOfTool()) m.back() }
            BoxWithConstraints(Modifier.fillMaxSize().background(Colors.Screen).noticeKeyboard(keyboard)) {
                val room = Room(maxWidth < 860.dp || maxHeight < 480.dp, maxWidth < 600.dp, maxHeight < 480.dp); val narrow = room.narrow
                CompositionLocalProvider(LocalNarrow provides narrow, LocalRoom provides room) {
                    val place = m.nav.place
                    if (m.ready) {
                        if (place is Place.Note) NoteScreen(m, place.id)
                        else if (place is Place.Pdf) key(place.id) { PdfScreen(m, place.id) }
                        else Row(Modifier.fillMaxSize()) {
                            if (!narrow) Sidebar(m, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)))
                            Box(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))) { Content(m, place) }
                        }
                        if (m.foldersOpen && (narrow || place is Place.Tab)) {
                            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))) {
                                Pressable({ m.foldersOpen = false }, Modifier.fillMaxSize(), "Close folders", hover = Colors.Scrim, background = Colors.Scrim) {}
                                if (place is Place.Tab) SlideInFolders(m, Modifier.padding(top = 54.dp)) else Sidebar(m)
                            }
                        }
                    }
                    m.session?.let { StudyWindow(m, it) }
                    m.menu?.let { PopMenu(it.anchor, it.items) { m.menu = null } }
                    m.dialog?.invoke()
                    ToastHost(m.toasts)
                    HoverLabelHost(labels)
                    ErrorPopUp(m.errors, m.s.reports, m.toasts)
                }
            }
        }
    }
}

@Composable
private fun Content(m: AppModel, place: Place) {
    val library by m.store.library.collectAsState()
    when (place) {
        Place.Home -> HomeScreen(m); Place.Bin -> BinScreen(m); Place.Settings -> SettingsScreen(m); Place.Help -> HelpScreen(m)
        Place.Study -> StudyScreen(m); is Place.Subject -> library[place.id]?.let { s -> key(s.id) { SubjectScreen(m, s) } }
        is Place.Inside -> library[place.id]?.let { n -> key(n.id) { if (n.type == NodeType.Lecture) LectureScreen(m, n) else FolderScreen(m, n) } }
        is Place.Tab -> Unit
    }
}
