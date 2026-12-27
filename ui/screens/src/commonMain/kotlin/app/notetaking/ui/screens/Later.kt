package app.notetaking.ui.screens

import app.notetaking.domain.model.Id
import app.notetaking.domain.model.NodeState

// Filled in by the stages that build these parts. Nothing here may be left when stage 10 is done.
private fun later(m: AppModel) { m.toasts.show("This part isn’t built yet.") }
fun importPdf(m: AppModel) = later(m)
fun pdfDialog(m: AppModel, n: NodeState) = later(m)
fun aiFilesDialog(m: AppModel, n: NodeState) = later(m)
fun importRecording(m: AppModel, n: NodeState) = later(m)
fun recordDialog(m: AppModel, n: NodeState) = later(m)
fun playDialog(m: AppModel, n: NodeState) = later(m)
fun pasteAnswerDialog(m: AppModel, n: NodeState) = later(m)
fun aiNoteDialog(m: AppModel, n: NodeState) = later(m)
fun goBackBeforeSync(m: AppModel, note: Id) = later(m)
fun chooseVersionDialog(m: AppModel, note: Id, boxes: List<Id>) = later(m)
fun addImage(m: AppModel, tab: NoteTab) = later(m)
fun toggleQuickSync(m: AppModel) = later(m)
fun exportDialog(m: AppModel, tab: NoteTab) = later(m)
@androidx.compose.runtime.Composable fun SidePanel(m: AppModel, tab: NoteTab, panels: NotePanels) = Unit
fun historyDialog(m: AppModel, tab: NoteTab) = later(m)
fun openSlides(m: AppModel, tab: NoteTab) = later(m)
fun addNextSlide(m: AppModel, tab: NoteTab, last: app.notetaking.domain.model.PageState) = later(m)
fun nextSlideName(m: AppModel, tab: NoteTab) = "next slide"
