package app.notetaking.data.recording

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.system.Os
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.notetaking.application.Recorded
import app.notetaking.application.Recorder
import app.notetaking.application.RecordingState
import app.notetaking.application.newId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer

/**
 * Records into a file whose every piece can be played alone (AAC in ADTS). It is pushed to the disk every three seconds,
 * so after a crash or an empty battery everything up to then is there (REC-2). At the end it is packed into an M4A file
 * without changing the sound, because that can be played and searched everywhere.
 */
class TabletRecorder(private val context: Context, private val folder: File, private val allowed: suspend () -> Boolean, private val onError: (Throwable) -> Unit) : Recorder {
    @Serializable private class About(val name: String, val lecture: String, val startedMs: Long)
    private class Running(val key: String, val about: About, val recorder: MediaRecorder, val file: ParcelFileDescriptor, val syncing: Job, val wake: PowerManager.WakeLock)
    override val state = MutableStateFlow<RecordingState?>(null)
    private var running: Running? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private fun raw(key: String) = File(folder, "$key.aac"); private fun note(key: String) = File(folder, "$key.json")

    override suspend fun start(lecture: String, name: String): Boolean {
        check(running == null) { "Something is already being recorded" }
        if (!allowed()) return false
        val key = newId(); val about = About(name, lecture, System.currentTimeMillis())
        ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java).putExtra("name", name).putExtra("since", about.startedMs))
        try {
            withContext(Dispatchers.IO) {
                folder.mkdirs(); note(key).writeText(Json.encodeToString(About.serializer(), about))
                val file = ParcelFileDescriptor.open(raw(key), ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE)
                val r = MediaRecorder(context); val wake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "notetaking:recording")
                try {
                    r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    // 64 kbit/s, one channel: about 29 MB per hour (REC-4).
                    r.setAudioChannels(1); r.setAudioSamplingRate(44_100); r.setAudioEncodingBitRate(64_000); r.setOutputFile(file.fileDescriptor)
                    r.setOnErrorListener { _, what, extra -> onError(IllegalStateException("The recorder stopped: error $what, $extra")) }
                    r.registerAudioRecordingCallback({ it.run() }, object : AudioManager.AudioRecordingCallback() { override fun onRecordingConfigChanged(l: List<AudioRecordingConfiguration>) { val quiet = l.any { it.isClientSilenced }; state.value = state.value?.copy(silenced = quiet) } })
                    r.prepare(); r.start(); wake.acquire(12 * 3_600_000L)
                } catch (e: Exception) { r.release(); file.close(); raw(key).delete(); note(key).delete(); throw e }
                running = Running(key, about, r, file, scope.launch { while (true) { delay(3000); try { Os.fsync(file.fileDescriptor) } catch (e: android.system.ErrnoException) { onError(e); break } } }, wake)
            }
        } catch (e: Exception) { context.stopService(Intent(context, RecordingService::class.java)); throw e }
        state.value = RecordingState(lecture, name, about.startedMs); return true
    }

    override suspend fun stop(): Recorded {
        val r = running ?: throw IllegalStateException("Nothing is being recorded"); running = null; state.value = null
        return withContext(NonCancellable + Dispatchers.IO) {
            r.syncing.cancel()
            // Without a single sound it says that nothing was recorded. The file on the disk decides, not this message.
            val problem = try { r.recorder.stop(); null } catch (e: RuntimeException) { e } finally { r.recorder.release(); Os.fsync(r.file.fileDescriptor); r.file.close(); if (r.wake.isHeld) r.wake.release(); context.stopService(Intent(context, RecordingService::class.java)) }
            if (raw(r.key).length() == 0L) { raw(r.key).delete(); note(r.key).delete(); throw IllegalStateException("The microphone gave no sound", problem) }
            pack(r.key, r.about)
        }
    }

    override suspend fun unfinished(): List<Recorded> = withContext(Dispatchers.IO) {
        folder.listFiles { f -> f.name.endsWith(".aac") }.orEmpty().filter { it.nameWithoutExtension != running?.key }.mapNotNull { f ->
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

/** Android only lets an app use the microphone in the background while it shows this notification. */
class RecordingService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        // Started again by the system without a recording: there is nothing to do.
        if (i == null) { stopSelf(); return START_NOT_STICKY }
        val manager = getSystemService(NotificationManager::class.java); manager.createNotificationChannel(NotificationChannel("recording", "Recording", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, "recording").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Recording a lecture").setContentText("Saved all the time").setUsesChronometer(true).setWhen(i.getLongExtra("since", System.currentTimeMillis())).setOngoing(true).setContentIntent(open).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build()
        ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        return START_NOT_STICKY
    }
}
