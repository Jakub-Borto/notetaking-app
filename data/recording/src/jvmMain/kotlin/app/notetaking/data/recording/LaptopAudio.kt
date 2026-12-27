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

    override suspend fun duration(path: String, extension: String): Long { val p = open(path, extension, false); try { return p.state.value.durationMs } finally { p.close() } }
    override suspend fun player(path: String, extension: String): AudioPlayer = open(path, extension, true)

    private suspend fun open(path: String, extension: String, listen: Boolean): FxPlayer = withContext(Dispatchers.IO) {
        if (extension.lowercase() !in KNOWN) throw ExpectedProblem("Windows can’t play “.$extension” files here. It plays M4A, MP3 and WAV. The tablet can play more kinds.")
        start(); val ready = CompletableDeferred<Unit>(); lateinit var p: FxPlayer
        try {
            p = FxPlayer(named(path, extension.lowercase()), muted, listen, ready)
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

/**
 * JavaFX has two habits that a user would take for errors. Until it has played once it ignores every jump, and at the end
 * it cannot be paused: it says that it still plays, and any jump makes it go on by itself. In both cases it plays from the
 * beginning for a moment without a sound and is paused there ([rest]). After that everything works as expected.
 */
private class FxPlayer(file: File, private val muted: Boolean, /** Not only to know how long it is. */ listen: Boolean, ready: CompletableDeferred<Unit>) : AudioPlayer {
    override val state = MutableStateFlow(PlayState(false, 0, 0))
    private val player = MediaPlayer(Media(file.toURI().toString()))
    /** While it comes to rest: what the user has asked for meanwhile. Only used on the thread of JavaFX. */
    private var later: ArrayList<() -> Unit>? = null
    init {
        player.isMute = muted
        player.setOnReady { if (listen) rest { ready.complete(Unit) } else { update(); ready.complete(Unit) } }
        player.setOnError { ready.completeExceptionally(player.error ?: MediaExceptionUnknown()) }
        player.media.setOnError { ready.completeExceptionally(player.media.error ?: MediaExceptionUnknown()) }
        player.currentTimeProperty().addListener { _, _, _ -> update() }; player.statusProperty().addListener { _, _, _ -> update() }; player.rateProperty().addListener { _, _, _ -> update() }
        player.setOnEndOfMedia { if (later == null) rest() }
    }
    private class MediaExceptionUnknown : Exception("The player gave no reason")

    /** To the beginning, paused. */
    private fun rest(then: () -> Unit = {}) {
        later = ArrayList(); player.isMute = true; update()
        val moving = object : javafx.beans.value.ChangeListener<Duration> {
            override fun changed(o: javafx.beans.value.ObservableValue<out Duration>, a: Duration, b: Duration) { if (b.toMillis() > 0 && b.toMillis() < player.totalDuration.toMillis() - 50) { player.currentTimeProperty().removeListener(this); player.pause() } }
        }
        player.setOnPaused { player.setOnPaused(null); player.seek(Duration.ZERO); player.isMute = muted; val asked = later.orEmpty(); later = null; update(); then(); asked.forEach { it() } }
        player.currentTimeProperty().addListener(moving); player.seek(Duration.ZERO); player.play()
    }

    private fun update() {
        val length = player.totalDuration.let { if (it.isUnknown || it.isIndefinite) 0 else it.toMillis().toLong() }
        state.value = if (later != null) PlayState(false, 0, length, player.rate.toFloat()) else PlayState(player.status == MediaPlayer.Status.PLAYING, player.currentTime.toMillis().toLong(), length, player.rate.toFloat())
    }
    private fun fx(block: () -> Unit) = Platform.runLater { later?.add(block) ?: block() }
    override fun play() = fx { player.play() }
    override fun pause() = fx { player.pause() }
    override fun seek(ms: Long) = fx { player.seek(Duration.millis(ms.toDouble())) }
    override fun speed(factor: Float) = fx { player.rate = factor.toDouble() }
    override fun close() = Platform.runLater { player.dispose() }
}
