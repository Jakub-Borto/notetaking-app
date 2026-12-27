package app.notetaking.data.recording

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class TabletAudio(context: Context, folder: File, allowed: suspend () -> Boolean, onError: (Throwable) -> Unit) : Audio {
    override val recorder = TabletRecorder(context, folder, allowed, onError)
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override suspend fun duration(path: String, extension: String): Long = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes" } ?: throw ExpectedProblem(CANNOT) } catch (e: RuntimeException) { throw ExpectedProblem(CANNOT, e) } finally { r.release() }
    }

    override suspend fun player(path: String, extension: String): AudioPlayer = withContext(Dispatchers.IO) {
        val p = MediaPlayer(); try { p.setDataSource(path); p.prepare() } catch (e: java.io.IOException) { p.release(); throw ExpectedProblem(CANNOT, e) }
        withContext(Dispatchers.Main) { TabletPlayer(p, main) }
    }
    private companion object { const val CANNOT = "This recording can’t be played. The file may be damaged." }
}

private class TabletPlayer(private val p: MediaPlayer, scope: CoroutineScope) : AudioPlayer {
    private var speed = 1f; private var target = -1L; private var closed = false
    override val state = MutableStateFlow(PlayState(false, 0, p.duration.toLong()))
    private val ticking = scope.launch { while (true) { update(); delay(200) } }
    init { p.setOnSeekCompleteListener { target = -1; update() }; p.setOnCompletionListener { seek(0) } }
    private fun update() { if (!closed) state.value = PlayState(p.isPlaying, if (target >= 0) target else p.currentPosition.toLong(), p.duration.toLong(), speed) }
    // Setting a speed starts a paused player, so it is only given to a running one.
    override fun play() { if (closed) return; p.start(); p.playbackParams = p.playbackParams.setSpeed(speed); update() }
    override fun pause() { if (closed) return; if (p.isPlaying) p.pause(); update() }
    override fun seek(ms: Long) { if (closed) return; target = ms; p.seekTo(ms, MediaPlayer.SEEK_CLOSEST); update() }
    override fun speed(factor: Float) { if (closed) return; speed = factor; if (p.isPlaying) p.playbackParams = p.playbackParams.setSpeed(factor); update() }
    override fun close() { closed = true; ticking.cancel(); p.release() }
}
