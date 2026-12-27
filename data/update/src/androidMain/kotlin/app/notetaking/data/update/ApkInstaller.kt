package app.notetaking.data.update

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import app.notetaking.application.errors.ExpectedProblem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android itself checks that the update has the same signing key and keeps all data. It asks the user the first time.
 * The app is ended when the new version is in place.
 */
class ApkInstaller(private val context: Context, private val activity: () -> Activity?, private val prepareRestart: suspend () -> Unit) : Installer {
    override fun item(info: UpdateInfo) = info.android
    override suspend fun prepare(info: UpdateInfo, file: File) = Unit

    override suspend fun install(info: UpdateInfo, file: File) {
        val screen = activity() ?: throw IllegalStateException("The app is not on the screen")
        if (!context.packageManager.canRequestPackageInstalls()) {
            screen.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            // The user is on Android's page now. It goes on when they come back.
            delay(1500); while (!screen.hasWindowFocus() && !screen.isDestroyed) delay(300)
            if (!context.packageManager.canRequestPackageInstalls()) throw ExpectedProblem("Android has to allow this app to install its own updates. Press “Install” again and turn on “Allow from this source”.")
        }
        prepareRestart()
        val installer = context.packageManager.packageInstaller; val action = "${context.packageName}.UPDATE_RESULT"; val result = CompletableDeferred<Pair<Int, String?>>()
        val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) {
            val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) (activity() ?: screen).startActivity(i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!)
            else result.complete(status to i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        } }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            withContext(Dispatchers.IO) {
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(context.packageName); setSize(file.length()); setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }
                installer.openSession(installer.createSession(params)).use { s ->
                    s.openWrite("app", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out, 1 shl 16) }; s.fsync(out) }
                    s.commit(PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender)
                }
            }
            val (status, message) = result.await()
            when (status) {
                PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
                PackageInstaller.STATUS_FAILURE_STORAGE -> throw ExpectedProblem("There is not enough space on the tablet for the update.")
                else -> throw IllegalStateException("Android did not install version ${info.version}: status $status, $message")
            }
        } finally { context.unregisterReceiver(receiver) }
    }
}
