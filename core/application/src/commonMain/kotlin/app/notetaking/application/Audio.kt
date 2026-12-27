package app.notetaking.application

import app.notetaking.domain.model.Id
import app.notetaking.domain.model.NodeType
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

class PlayState(val playing: Boolean, val positionMs: Long, val durationMs: Long, val speed: Float = 1f)

interface AudioPlayer {
    val state: StateFlow<PlayState>
    fun play(); fun pause(); fun seek(ms: Long); fun speed(factor: Float)
    fun close()
}

interface Audio {
    /** Throws an ExpectedProblem when the file cannot be played on this device. */
    suspend fun duration(path: String, extension: String): Long
    suspend fun player(path: String, extension: String): AudioPlayer
    /** The loudness between two seconds of a recording, or less at its end. Reads only that part. Throws an ExpectedProblem when the sound cannot be read. */
    suspend fun waves(path: String, extension: String, from: Int, to: Int): Waves
    /** Only on the tablet. */
    val left: LeftRecordings? get() = null
}

/** How loud a part of a recording is, 50 times per second (REC-6). */
class Waves(/** The square root of the loudness from 0 to 255, so that quiet voices keep their detail. */ val loudness: ByteArray) {
    /** What counts as loud here. Lectures are often recorded quietly, and a single knock must not make everything else tiny. */
    val loud: Float by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val many = IntArray(256); for (b in loudness) many[b.toInt() and 0xFF]++
        var left = (loudness.size - many[0]) / 100; var v = 255; while (v > 1 && left - many[v] >= 0) { left -= many[v]; v-- }
        max(power(v), .002f)
    }
    private fun power(v: Int): Float { val a = v / 255f; return a * a }
    /** The height of one value from 0 to 1, where [loud] is 1. 0 where nothing is known. */
    fun height(index: Int, loud: Float = this.loud): Float = if (index !in loudness.indices) 0f else (power(loudness[index].toInt() and 0xFF) / loud).coerceAtMost(1f).pow(.75f)

    companion object { const val PER_SECOND = 50 }
}

/** Makes [Waves] out of samples between -1 and 1, one after the other. */
class WaveMeter(private val rate: Int, private val channels: Int) {
    private var out = ByteArray(4096); private var size = 0
    private var sum = 0.0; private var n = 0; private var frames = 0L
    private var next = end(0)
    // Counted from the beginning, so that nothing adds up when the rate cannot be divided by 50.
    private fun end(bucket: Int) = (bucket + 1L) * rate / Waves.PER_SECOND * channels
    fun add(sample: Float) { sum += sample * sample; n++; if (++frames >= next) close() }
    /** The same for many at once: those from [from] up to [end]. */
    fun add(samples: ShortArray, end: Int, from: Int = 0) {
        var i = from
        while (i < end) {
            val to = minOf(end.toLong(), i + next - frames).toInt(); var s = 0.0
            for (k in i until to) { val v = samples[k] / 32768.0; s += v * v }
            sum += s; n += to - i; frames += to - i; i = to; if (frames >= next) close()
        }
    }
    private fun close() {
        if (n == 0) return
        if (size == out.size) out = out.copyOf(size * 2)
        out[size++] = (sqrt(sqrt(sum / n)) * 255).toInt().coerceIn(0, 255).toByte(); sum = 0.0; n = 0; next = end(size)
    }
    /** Finished values. */
    val count get() = size
    fun finish(): Waves { close(); return Waves(out.copyOf(size)) }
}

/** Decoders begin a little before the place that was asked for. How many samples of a piece that begins at [pieceUs] come before [beginUs]. */
fun partBefore(beginUs: Long, pieceUs: Long, rate: Int, channels: Int): Int = ((beginUs - pieceUs).coerceAtLeast(0) * rate / 1_000_000).coerceAtMost(Int.MAX_VALUE.toLong() / channels).toInt() * channels

/** A recording that is not in the notes yet. */
class Recorded(val key: String, val name: String, val lecture: Id, val path: String, val extension: String, val durationMs: Long)

/**
 * Up to version 0.12 the tablet could record. If such a recording was interrupted by a crash or an empty battery just
 * before the update, it is still in the app's folder, and it still belongs to the user.
 */
interface LeftRecordings {
    suspend fun unfinished(): List<Recorded>
    /** The recording is safely in the notes now. */
    suspend fun forget(r: Recorded)
}

/** Takes it into the notes. The raw file is deleted only after the note entry is on the disk. */
suspend fun saveRecording(r: Recorded, from: LeftRecordings, files: FileStore, organizer: Organizer): Id {
    val ref = files.add(r.path, r.extension).copy(durationMs = r.durationMs)
    return organizer.file(NodeType.Recording, r.name, r.lecture, ref).also { from.forget(r) }
}
