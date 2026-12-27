package app.notetaking.data.onedrive

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Base64
import com.microsoft.identity.client.*
import com.microsoft.identity.client.exception.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Where Microsoft sends the user back to. Made from the app's ID and signing key, and registered once by the user. */
fun redirectAddress(context: Context): String {
    val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    val hash = MessageDigest.getInstance("SHA").digest(info.signingInfo!!.apkContentsSigners[0].toByteArray())
    return "msauth://${context.packageName}/${Uri.encode(Base64.encodeToString(hash, Base64.NO_WRAP))}"
}

/** Microsoft's own library. It keeps the sign-in encrypted with a key from the Android Keystore. */
class TabletAccount(private val context: Context, private val clientId: String, private val activity: () -> Activity?) : Account {
    private var made: ISingleAccountPublicClientApplication? = null
    private val making = kotlinx.coroutines.sync.Mutex()

    private suspend fun app(): ISingleAccountPublicClientApplication { making.lock(); try { return made ?: withContext(Dispatchers.IO) {
        // The library wants its settings in a file. It exists only for a moment, because it has the client ID in it.
        val f = File.createTempFile("msal", ".json", File(context.filesDir, "tmp").apply { mkdirs() })
        try {
            f.writeText("""{"client_id":"$clientId","redirect_uri":"${redirectAddress(context)}","account_mode":"SINGLE","broker_redirect_uri_registered":false,"authorization_user_agent":"BROWSER",
                "authorities":[{"type":"AAD","audience":{"type":"PersonalMicrosoftAccount"},"default":true}],"logging":{"pii_enabled":false,"log_level":"ERROR","logcat_enabled":false}}""")
            PublicClientApplication.createSingleAccountPublicClientApplication(context, f)
        } finally { f.delete() }
    }.also { made = it } } finally { making.unlock() } }

    override suspend fun token(fresh: Boolean): String? = withContext(Dispatchers.IO) {
        try {
            val app = app(); val who = app.currentAccount?.currentAccount ?: return@withContext null
            app.acquireTokenSilent(AcquireTokenSilentParameters.Builder().withScopes(SCOPES).forAccount(who).fromAuthority(who.authority).forceRefresh(fresh).build()).accessToken
        } catch (e: MsalException) { translate(e) }
    }

    override suspend fun signIn() {
        val app = app(); val a = activity() ?: throw IllegalStateException("The app is not on the screen")
        if (withContext(Dispatchers.IO) { app.currentAccount?.currentAccount } != null) withContext(Dispatchers.IO) { app.signOut() }
        suspendCancellableCoroutine<Unit> { c ->
            app.signIn(SignInParameters.builder().withActivity(a).withScopes(SCOPES).withPrompt(Prompt.SELECT_ACCOUNT).withCallback(object : AuthenticationCallback {
                override fun onSuccess(r: IAuthenticationResult) { if (c.isActive) c.resume(Unit) }
                override fun onError(e: MsalException) { if (c.isActive) c.resumeWithException(try { translate(e); e } catch (x: Exception) { x }) }
                override fun onCancel() { if (c.isActive) c.resumeWithException(CancellationException("The user closed the sign-in page")) }
            }).build())
        }
    }

    override suspend fun signOut() { withContext(Dispatchers.IO) { val app = app(); if (app.currentAccount?.currentAccount != null) app.signOut() } }

    /** Null: the user has to sign in again. */
    private fun translate(e: MsalException): String? = when {
        e is MsalUiRequiredException -> null
        e.errorCode == "device_network_not_available" || e.errorCode == "io_error" || generateSequence<Throwable>(e) { it.cause }.any { it is java.io.IOException } -> throw RemoteProblem.Offline(e)
        e is MsalServiceException && e.httpStatusCode in 500..599 -> throw RemoteProblem.Busy(0)
        else -> throw e
    }

    companion object { private val SCOPES = listOf("Files.ReadWrite.AppFolder") }
}
