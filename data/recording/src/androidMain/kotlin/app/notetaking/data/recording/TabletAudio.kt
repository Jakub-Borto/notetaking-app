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
    override suspend fun waves(path: String, extension: String, from: Int, to: Int): Waves = withContext(Dispatchers.IO) {
        val file = MediaExtractor(); var codec: MediaCodec? = null; val begin = from * 1_000_000L; val wanted = (to - from) * Waves.PER_SECOND
        try {
            file.setDataSource(path); val track = (0 until file.trackCount).firstOrNull { file.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: throw ExpectedProblem(SILENT)
            val format = file.getTrackFormat(track); file.selectTrack(track); /* A little earlier, because MP3 decoders are silent until they have heard something. */ if (from > 0) file.seekTo(begin - 1_000_000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }; c.configure(format, null, null, 0); c.start()
            val info = MediaCodec.BufferInfo(); var meter: WaveMeter? = null; var rate = 0; var channels = 0; var floats = false; var fed = false; var shorts = ShortArray(8192); var some = FloatArray(0)
            while (true) {
                ensureActive(); var idle = true
                while (!fed) {
                    val i = c.dequeueInputBuffer(0); if (i < 0) break; idle = false; val n = file.readSampleData(c.getInputBuffer(i)!!, 0)
                    // A little further than needed: the decoder is always some pieces behind.
                    if (n < 0 || file.sampleTime > (to + 1) * 1_000_000L) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { c.queueInputBuffer(i, 0, n, file.sampleTime, 0); file.advance() }
                }
                var o = c.dequeueOutputBuffer(info, if (idle) 5000 else 0)
                while (o >= 0) {
                    if (info.size > 0) {
                        if (rate == 0) c.outputFormat.let { f -> floats = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT; rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
                        val b = c.getOutputBuffer(o)!!.order(java.nio.ByteOrder.nativeOrder()); b.position(info.offset); b.limit(info.offset + info.size)
                        // In one piece: fetching single samples from there takes many times as long as decoding them.
                        val n = if (floats) { val v = b.asFloatBuffer(); val n = v.remaining(); if (n > some.size) some = FloatArray(n); if (n > shorts.size) shorts = ShortArray(n); v.get(some, 0, n); for (k in 0 until n) shorts[k] = (some[k] * 32767).toInt().coerceIn(-32768, 32767).toShort(); n } else { val v = b.asShortBuffer(); val n = v.remaining(); if (n > shorts.size) shorts = ShortArray(n); v.get(shorts, 0, n); n }
                        val skip = partBefore(begin, info.presentationTimeUs, rate, channels); if (skip < n) (meter ?: WaveMeter(rate, channels).also { meter = it }).add(shorts, n, skip)
                    }
                    c.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || (meter?.count ?: 0) >= wanted) return@withContext Waves((meter?.finish()?.loudness ?: ByteArray(0)).let { if (it.size > wanted) it.copyOf(wanted) else it })
                    o = c.dequeueOutputBuffer(info, 0)
                }
            }
            @Suppress("UNREACHABLE_CODE") throw IllegalStateException()
        } catch (e: java.io.IOException) { throw ExpectedProblem(SILENT, e) } catch (e: IllegalArgumentException) { throw ExpectedProblem(SILENT, e) } catch (e: MediaCodec.CodecException) { throw ExpectedProblem(SILENT, e) } finally { codec?.release(); file.release() }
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
