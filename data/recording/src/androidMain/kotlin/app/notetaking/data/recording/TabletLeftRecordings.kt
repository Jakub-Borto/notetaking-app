package app.notetaking.data.recording

import android.media.*
import app.notetaking.application.LeftRecordings
import app.notetaking.application.Recorded
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer

/** Finds what a recording left that was interrupted when the app could still record (until version 0.12). */
class TabletLeftRecordings(private val folder: File, private val onError: (Throwable) -> Unit) : LeftRecordings {
    @Serializable private class About(val name: String, val lecture: String, val startedMs: Long)
    private fun raw(key: String) = File(folder, "$key.aac"); private fun note(key: String) = File(folder, "$key.json")

    override suspend fun unfinished(): List<Recorded> = withContext(Dispatchers.IO) {
        folder.listFiles { f -> f.name.endsWith(".aac") }.orEmpty().mapNotNull { f ->
            val key = f.nameWithoutExtension; if (f.length() < 1000) { f.delete(); note(key).delete(); return@mapNotNull null }
            pack(key, if (note(key).exists()) Json.decodeFromString(About.serializer(), note(key).readText()) else About("Recording", "", f.lastModified()))
        }
    }
    override suspend fun forget(r: Recorded) { withContext(Dispatchers.IO) { File(r.path).delete(); raw(r.key).delete(); note(r.key).delete() } }

    /** From the raw stream to an M4A file. If that fails, the raw file itself is used: it can be played too. */
    private fun pack(key: String, about: About): Recorded {
        val to = File(folder, "$key.m4a")
        try {
            val from = MediaExtractor(); var muxer: MediaMuxer? = null
            try {
                from.setDataSource(raw(key).path); val format = from.getTrackFormat(0); from.selectTrack(0)
                val m = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }; val track = m.addTrack(format); m.start()
                val b = ByteBuffer.allocate(1 shl 16); val info = MediaCodec.BufferInfo(); var last = 0L
                while (true) { val n = from.readSampleData(b, 0); if (n < 0) break; last = from.sampleTime; info.set(0, n, last, MediaCodec.BUFFER_FLAG_KEY_FRAME); m.writeSampleData(track, b, info); from.advance() }
                m.stop(); return Recorded(key, about.name, about.lecture, to.path, "m4a", last / 1000)
            } finally { from.release(); muxer?.release() }
        } catch (e: Exception) { to.delete(); onError(e); return Recorded(key, about.name, about.lecture, raw(key).path, "aac", 0) }
    }
}
