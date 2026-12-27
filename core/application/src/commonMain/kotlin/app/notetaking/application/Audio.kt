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
    /** Listens to the whole file, much faster than it plays. [part] gets what is known so far. Throws an ExpectedProblem when the sound cannot be read. */
    suspend fun waves(path: String, extension: String, part: (Waves) -> Unit = {}): Waves
    /** Only on the tablet. */
    val left: LeftRecordings? get() = null
}

/** How loud a recording is, 50 times per second (REC-6). One hour takes 180 KB. */
class Waves(/** The square root of the loudness from 0 to 255, so that quiet voices keep their detail. */ val loudness: ByteArray) {
    /** What counts as loud in this recording. Lectures are often recorded quietly, and a single knock must not make everything else tiny. */
    private val loud: Float by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val many = IntArray(256); for (b in loudness) many[b.toInt() and 0xFF]++
        var left = (loudness.size - many[0]) / 100; var v = 255; while (v > 1 && left - many[v] >= 0) { left -= many[v]; v-- }
        max(power(v), .002f)
    }
    private fun power(v: Int): Float { val a = v / 255f; return a * a }
    /** The height of one single value, from 0 to 1. 0 where nothing is known. */
    fun height(index: Int): Float = if (index !in loudness.indices) 0f else (power(loudness[index].toInt() and 0xFF) / loud).coerceAtMost(1f).pow(.75f)

    /**
     * The heights of [count] bars, from 0 to 1. They are compared with the loud parts of this recording, because lectures are often recorded quietly.
     * [total]: how many values the whole recording has, while only its beginning is known. Bars behind that are 0.
     */
    fun bars(count: Int, total: Int = loudness.size): FloatArray {
        if (count <= 0 || total <= 0 || loudness.isEmpty()) return FloatArray(max(0, count))
        val power = FloatArray(count) { i ->
            val from = (i.toLong() * total / count).toInt(); val to = max(from + 1, ((i + 1L) * total / count).toInt()); var sum = 0.0; var n = 0
            for (k in from until minOf(to, loudness.size)) { val a = (loudness[k].toInt() and 0xFF) / 255.0; sum += a * a * a * a; n++ }
            if (n == 0) 0f else sqrt(sum / n).toFloat()
        }
        val known = power.filter { it > 0 }.sorted(); val loud = if (known.isEmpty()) 1f else max(known[(known.size - 1) * 95 / 100], .002f)
        return FloatArray(count) { (power[it] / loud).coerceAtMost(1f).pow(.7f) }
    }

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
    /** The same for many at once. */
    fun add(samples: ShortArray, count: Int) {
        var i = 0
        while (i < count) {
            val to = minOf(count.toLong(), i + next - frames).toInt(); var s = 0.0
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
    fun soFar() = Waves(out.copyOf(size))
    fun finish(): Waves { close(); return soFar() }
}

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
