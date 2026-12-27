package app.notetaking.data.recording

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class TabletAudio(folder: File, onError: (Throwable) -> Unit) : Audio {
    override val left = TabletLeftRecordings(folder, onError)
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override suspend fun duration(path: String, extension: String): Long = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes" } ?: throw ExpectedProblem(CANNOT) } catch (e: RuntimeException) { throw ExpectedProblem(CANNOT, e) } finally { r.release() }
    }

    override suspend fun player(path: String, extension: String): AudioPlayer = withContext(Dispatchers.IO) {
        val p = MediaPlayer(); try { p.setDataSource(path); p.prepare() } catch (e: java.io.IOException) { p.release(); throw ExpectedProblem(CANNOT, e) }
        withContext(Dispatchers.Main) { TabletPlayer(p, main) }
    }
    /**
     * In M4A files every place can be found exactly, so several parts are read at the same time. Other files are read
     * from the beginning to the end.
     */
    override suspend fun waves(path: String, extension: String, part: (Waves) -> Unit): Waves = withContext(Dispatchers.Default) {
        val seconds = try { (duration(path, extension) / 1000).toInt() } catch (e: ExpectedProblem) { throw ExpectedProblem(SILENT, e) }
        val parts = if (extension.lowercase() in setOf("m4a", "mp4") && seconds > 60) Runtime.getRuntime().availableProcessors().coerceIn(1, 6) else 1
        val starts = List(parts) { it * seconds / parts }; val found = arrayOfNulls<Waves>(parts)
        /** Everything at its place. What is not known yet is silent. */
        fun whole(end: Int): Waves { val out = ByteArray(end); synchronized(found) { found.forEachIndexed { i, w -> w?.loudness?.let { it.copyInto(out, starts[i] * Waves.PER_SECOND, 0, minOf(it.size, end - starts[i] * Waves.PER_SECOND)) } } }; return Waves(out) }
        val telling = launch { while (true) { delay(400); part(whole(seconds * Waves.PER_SECOND)) } }
        try { coroutineScope { for (i in 0 until parts) launch { read(path, starts[i], starts.getOrNull(i + 1)) { w -> synchronized(found) { found[i] = w } } } } } finally { telling.cancel() }
        whole(starts.last() * Waves.PER_SECOND + found.last()!!.loudness.size)
    }

    /** From second [start] to second [end], or to the end of the file. */
    private suspend fun read(path: String, start: Int, end: Int?, tell: (Waves) -> Unit) {
        val from = MediaExtractor(); var codec: MediaCodec? = null
        try {
            from.setDataSource(path); val track = (0 until from.trackCount).firstOrNull { from.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: throw ExpectedProblem(SILENT)
            val format = from.getTrackFormat(track); from.selectTrack(track); if (start > 0) from.seekTo(start * 1_000_000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }; c.configure(format, null, null, 0); c.start()
            val info = MediaCodec.BufferInfo(); var meter: WaveMeter? = null; var floats = false; var fed = false; var told = System.nanoTime(); var shorts = ShortArray(8192); var some = FloatArray(0)
            val wanted = end?.let { (it - start) * Waves.PER_SECOND } ?: Int.MAX_VALUE
            while (true) {
                currentCoroutineContext().ensureActive(); var idle = true
                while (!fed) {
                    val i = c.dequeueInputBuffer(0); if (i < 0) break; idle = false; val n = from.readSampleData(c.getInputBuffer(i)!!, 0)
                    // A little further than needed: the decoder is always some pieces behind.
                    if (n < 0 || end != null && from.sampleTime > (end + 1) * 1_000_000L) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { c.queueInputBuffer(i, 0, n, from.sampleTime, 0); from.advance() }
                }
                var o = c.dequeueOutputBuffer(info, if (idle) 5000 else 0)
                while (o >= 0) {
                    if (info.size > 0 && info.presentationTimeUs >= start * 1_000_000L - 30_000) {
                        val m = meter ?: c.outputFormat.let { f -> floats = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT; WaveMeter(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) }.also { meter = it }
                        val b = c.getOutputBuffer(o)!!.order(java.nio.ByteOrder.nativeOrder()); b.position(info.offset); b.limit(info.offset + info.size)
                        // In one piece: fetching single samples from there takes many times as long as decoding them.
                        if (floats) { val v = b.asFloatBuffer(); val n = v.remaining(); if (n > some.size) some = FloatArray(n); v.get(some, 0, n); for (k in 0 until n) m.add(some[k]) } else { val v = b.asShortBuffer(); val n = v.remaining(); if (n > shorts.size) shorts = ShortArray(n); v.get(shorts, 0, n); m.add(shorts, n) }
                        if (System.nanoTime() - told > 300_000_000) { told = System.nanoTime(); tell(m.soFar()) }
                    }
                    c.releaseOutputBuffer(o, false); val last = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (last || (meter?.count ?: 0) >= wanted) { tell((meter ?: throw ExpectedProblem(SILENT)).finish().let { if (it.loudness.size > wanted) Waves(it.loudness.copyOf(wanted)) else it }); return }
                    o = c.dequeueOutputBuffer(info, 0)
                }
            }
        } catch (e: java.io.IOException) { throw ExpectedProblem(SILENT, e) } catch (e: IllegalArgumentException) { throw ExpectedProblem(SILENT, e) } catch (e: MediaCodec.CodecException) { throw ExpectedProblem(SILENT, e) } finally { codec?.release(); from.release() }
    }
    private companion object { const val SILENT = "The sound waves of this recording can’t be shown."; const val CANNOT = "This recording can’t be played. The file may be damaged." }
}

private class TabletPlayer(private val p: MediaPlayer, scope: CoroutineScope) : AudioPlayer {
    private var speed = 1f; private var target = -1L; private var closed = false
    override val state = MutableStateFlow(PlayState(false, 0, p.duration.toLong()))
    private val ticking = scope.launch { while (true) { update(); delay(100) } }
    init { p.setOnSeekCompleteListener { target = -1; update() }; p.setOnCompletionListener { seek(0) } }
    private fun update() { if (!closed) state.value = PlayState(p.isPlaying, if (target >= 0) target else p.currentPosition.toLong(), p.duration.toLong(), speed) }
    // Setting a speed starts a paused player, so it is only given to a running one.
    override fun play() { if (closed) return; p.start(); p.playbackParams = p.playbackParams.setSpeed(speed); update() }
    override fun pause() { if (closed) return; if (p.isPlaying) p.pause(); update() }
    override fun seek(ms: Long) { if (closed) return; target = ms; p.seekTo(ms, MediaPlayer.SEEK_CLOSEST); update() }
    override fun speed(factor: Float) { if (closed) return; speed = factor; if (p.isPlaying) p.playbackParams = p.playbackParams.setSpeed(factor); update() }
    override fun close() { closed = true; ticking.cancel(); p.release() }
}
