package app.notetaking.data.recording

import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaException
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

/** Playing on Windows. [folder]: for the native parts of JavaFX and for files with a proper ending. */
class LaptopAudio(private val folder: File, private val muted: Boolean = false) : Audio {
    private fun start() { if (started.compareAndSet(false, true)) { System.setProperty("javafx.cachedir", File(folder, "javafx").path); Platform.startup { Platform.setImplicitExit(false) } } }

    /** The player only recognizes files by their ending, and imported files are stored without one. */
    private fun named(path: String, extension: String): File {
        val to = File(folder, "play/${File(path).name}.$extension"); to.parentFile.mkdirs()
        if (!to.exists()) try { Files.createLink(to.toPath(), File(path).toPath()) } catch (e: java.io.IOException) { File(path).copyTo(to) } catch (e: UnsupportedOperationException) { File(path).copyTo(to) }
        return to
    }

    override suspend fun duration(path: String, extension: String): Long { val p = open(path, extension); try { return p.state.value.durationMs } finally { p.close() } }
    override suspend fun player(path: String, extension: String): AudioPlayer = open(path, extension)

    private suspend fun open(path: String, extension: String): FxPlayer = withContext(Dispatchers.IO) {
        if (extension.lowercase() !in KNOWN) throw ExpectedProblem("Windows can’t play “.$extension” files here. It plays M4A, MP3 and WAV. The tablet can play more kinds.")
        start(); val ready = CompletableDeferred<Unit>(); lateinit var p: FxPlayer
        try {
            p = FxPlayer(named(path, extension.lowercase()), muted, ready)
            withTimeout(20_000) { ready.await() }; p
        } catch (e: MediaException) { throw ExpectedProblem("This recording can’t be played. The file may be damaged.", e) } catch (e: TimeoutCancellationException) { p.close(); throw ExpectedProblem("This recording can’t be played on this computer.", e) }
    }

    override suspend fun waves(path: String, extension: String, part: (Waves) -> Unit): Waves = withContext(Dispatchers.IO) {
        val read = SoundReader { ensureActive() }; val e = extension.lowercase()
        // Java itself reads uncompressed files, Windows everything else that it can play.
        (if (e in setOf("wav", "aif", "aiff")) read.withJava(File(path), part) else null) ?: read.withWindows(named(path, e), part) ?: throw ExpectedProblem("The sound waves of this recording can’t be shown.")
    }

    private companion object { val started = AtomicBoolean(); val KNOWN = setOf("m4a", "mp4", "mp3", "wav", "aif", "aiff") }
}

private class FxPlayer(file: File, muted: Boolean, ready: CompletableDeferred<Unit>) : AudioPlayer {
    override val state = MutableStateFlow(PlayState(false, 0, 0))
    private val player = MediaPlayer(Media(file.toURI().toString()))
    init {
        player.isMute = muted
        player.setOnReady { update(); ready.complete(Unit) }
        player.setOnError { ready.completeExceptionally(player.error ?: MediaExceptionUnknown()) }
        player.media.setOnError { ready.completeExceptionally(player.media.error ?: MediaExceptionUnknown()) }
        player.currentTimeProperty().addListener { _, _, _ -> update() }; player.statusProperty().addListener { _, _, _ -> update() }; player.rateProperty().addListener { _, _, _ -> update() }
        player.setOnEndOfMedia { player.pause(); player.seek(Duration.ZERO) }
    }
    private class MediaExceptionUnknown : Exception("The player gave no reason")
    private fun update() { state.value = PlayState(player.status == MediaPlayer.Status.PLAYING, player.currentTime.toMillis().toLong(), player.totalDuration.let { if (it.isUnknown || it.isIndefinite) 0 else it.toMillis().toLong() }, player.rate.toFloat()) }
    private fun fx(block: () -> Unit) = Platform.runLater(block)
    override fun play() = fx { player.play() }
    override fun pause() = fx { player.pause() }
    override fun seek(ms: Long) = fx { player.seek(Duration.millis(ms.toDouble())) }
    override fun speed(factor: Float) = fx { player.rate = factor.toDouble() }
    override fun close() = fx { player.dispose() }
}
