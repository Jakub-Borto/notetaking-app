package app.notetaking.application

import app.notetaking.domain.model.Id
import kotlinx.coroutines.flow.StateFlow

class PlayState(val playing: Boolean, val positionMs: Long, val durationMs: Long, val speed: Float = 1f)

interface AudioPlayer {
    val state: StateFlow<PlayState>
    fun play(); fun pause(); fun seek(ms: Long); fun speed(factor: Float)
    fun close()
}

/** [silenced]: another app uses the microphone, so nothing is heard at the moment. */
data class RecordingState(val lecture: Id, val name: String, val startedMs: Long, val silenced: Boolean = false)

/** A finished recording that is not in the notes yet. */
class Recorded(val key: String, val name: String, val lecture: Id, val path: String, val extension: String, val durationMs: Long)

/** Only on the tablet. Recording goes on with the screen off and in other apps (REC-1). */
interface Recorder {
    /** Null when nothing is being recorded. */
    val state: StateFlow<RecordingState?>
    /** False when the user did not allow the microphone. */
    suspend fun start(lecture: Id, name: String): Boolean
    suspend fun stop(): Recorded
    /** What an earlier run of the app could not finish, because it crashed or the battery was empty (REC-2). */
    suspend fun unfinished(): List<Recorded>
    /** The recording is safely in the notes now. */
    suspend fun forget(r: Recorded)
}

interface Audio {
    /** Throws an ExpectedProblem when the file cannot be played on this device. */
    suspend fun duration(path: String, extension: String): Long
    suspend fun player(path: String, extension: String): AudioPlayer
    val recorder: Recorder?
}

/** Takes finished recordings into the notes. The raw file is deleted only after the note entry is on the disk. */
suspend fun saveRecording(r: Recorded, recorder: Recorder, files: FileStore, organizer: Organizer): Id {
    val ref = files.add(r.path, r.extension).copy(durationMs = r.durationMs)
    return organizer.file(app.notetaking.domain.model.NodeType.Recording, r.name, r.lecture, ref).also { recorder.forget(r) }
}
