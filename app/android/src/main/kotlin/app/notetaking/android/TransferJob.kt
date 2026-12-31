package app.notetaking.android

import android.Manifest
import android.app.*
import android.app.job.*
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import app.notetaking.application.Moved
import app.notetaking.application.SyncState
import app.notetaking.application.text
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps large files moving when the app is in the background or the screen is off (SYNC3-7). The work itself is done by
 * the ordinary sync. This only tells Android that it matters to the user, which needs a visible notification.
 */
class TransferJob : JobService() {
    private var watching: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as NotesApp; show(params, "Syncing files…", null)
        watching = app.scope.launch {
            // After a while in the background the app can have been ended. Then this starts it again, and the sync with it.
            val sync = app.model()?.s?.sync ?: return@launch jobFinished(params, false); var quiet = 0
            while (quiet < 20) {
                val s = sync.state.value
                if (s is SyncState.Moving) { quiet = 0; show(params, s.text("Saving to OneDrive…"), s.fraction) } else quiet++
                delay(500)
            }
            jobFinished(params, sync.state.value == SyncState.Offline)
        }
        return true
    }
    /** Android needs a break, or the network is gone. It goes on later from where it was. */
    override fun onStopJob(params: JobParameters): Boolean { watching?.cancel(); return true }

    private var said = ""
    private fun show(params: JobParameters, text: String, part: Float?) {
        val now = "$text ${part?.times(100)?.toInt()}"; if (now == said) return; said = now
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle(text).setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true).apply { if (part != null) setProgress(100, (part * 100).toInt(), false) }.build()
        setNotification(params, ID, n, JOB_END_NOTIFICATION_POLICY_REMOVE)
    }

    companion object {
        private const val ID = 7; private const val CHANNEL = "files"; /** Smaller ones are there before anybody has left the app. */ private const val LARGE = 1_000_000L

        /** Call while the app is on the screen: Android allows this only then. */
        fun startFor(context: Context, activity: Activity?, state: SyncState) {
            if (activity == null || state !is SyncState.Moving || state.what != Moved.Files || state.allBytes < LARGE) return
            val jobs = context.getSystemService(JobScheduler::class.java); if (jobs.allPendingJobs.any { it.id == ID }) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Files on their way", NotificationManager.IMPORTANCE_LOW).apply { description = "Shown only while recordings, PDFs and pictures are moving" })
            askOnce(activity)
            jobs.schedule(JobInfo.Builder(ID, ComponentName(context, TransferJob::class.java)).setUserInitiated(true).setRequiredNetwork(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build())
                .setEstimatedNetworkBytes(if (state is SyncState.Downloading) state.allBytes else 0, if (state is SyncState.Uploading) state.allBytes else 0).build())
        }
        /** Without the permission the files still move, only the notification is not visible. So it is asked once. */
        private fun askOnce(a: Activity) {
            val p = a.getSharedPreferences("asked", Context.MODE_PRIVATE); if (a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || p.getBoolean("notifications", false)) return
            p.edit().putBoolean("notifications", true).apply(); a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
    }
}
