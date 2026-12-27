package app.notetaking.ui.screens

import app.notetaking.domain.model.NodeState

// Filled in by the stages that build these parts. Nothing here may be left when stage 10 is done.
private fun later(m: AppModel) { m.toasts.show("This part isn’t built yet.") }
fun aiFilesDialog(m: AppModel, n: NodeState) = later(m)
fun importRecording(m: AppModel, n: NodeState) = later(m)
fun recordDialog(m: AppModel, n: NodeState) = later(m)
fun playDialog(m: AppModel, n: NodeState) = later(m)
fun pasteAnswerDialog(m: AppModel, n: NodeState) = later(m)
fun aiNoteDialog(m: AppModel, n: NodeState) = later(m)
fun toggleQuickSync(m: AppModel) = later(m)
