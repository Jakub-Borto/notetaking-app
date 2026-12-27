package app.notetaking.data.onedrive

import app.notetaking.application.SecretNames
import app.notetaking.application.Secrets
import app.notetaking.application.setText
import app.notetaking.application.text
import com.microsoft.aad.msal4j.*
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeout
import java.net.URI
import java.net.URL

/** Microsoft's own library opens the normal browser. The app never sees the password. */
class LaptopAccount(clientId: String, private val secrets: Secrets, private val openBrowser: (URL) -> Unit) : Account {
    private val cache = object : ITokenCacheAccessAspect {
        override fun beforeCacheAccess(c: ITokenCacheAccessContext) { secrets.text(SecretNames.SIGN_IN)?.let(c.tokenCache()::deserialize) }
        override fun afterCacheAccess(c: ITokenCacheAccessContext) { if (c.hasCacheChanged()) secrets.setText(SecretNames.SIGN_IN, c.tokenCache().serialize()) }
    }
    private val app by lazy { PublicClientApplication.builder(clientId).authority(AUTHORITY).setTokenCacheAccessAspect(cache).connectTimeoutForDefaultHttpClient(15_000).readTimeoutForDefaultHttpClient(30_000).build() }

    override suspend fun token(fresh: Boolean): String? = translated {
        val who = app.accounts.await().firstOrNull() ?: return@translated null
        app.acquireTokenSilently(SilentParameters.builder(SCOPES, who).forceRefresh(fresh).build()).await().accessToken()
    }

    override suspend fun signIn() {
        val look = "font-family:sans-serif;background:#0B0F1A;color:#fff;display:grid;place-items:center;height:95vh;font-size:22px"
        val browser = SystemBrowserOptions.builder().htmlMessageSuccess("<body style='$look'>You are signed in. You can close this page.</body>").htmlMessageError("<body style='$look'>The sign-in did not work. Go back to the app to see why.</body>").openBrowserAction(openBrowser).build()
        val request = InteractiveRequestParameters.builder(URI("http://localhost")).scopes(SCOPES).prompt(Prompt.SELECT_ACCOUNT).systemBrowserOptions(browser).httpPollingTimeoutInSeconds(600).build()
        // When the user cancels, the library also stops listening for the browser.
        val answer = app.acquireToken(request)
        try { translated { answer.await() } } finally { if (!answer.isDone) answer.cancel(true) }
    }

    override suspend fun signOut() { for (a in app.accounts.await()) app.removeAccount(a).await(); secrets.set(SecretNames.SIGN_IN, null) }

    private suspend fun <T> translated(block: suspend () -> T): T? = try { block() } catch (e: Exception) {
        val x = if (e is java.util.concurrent.CompletionException || e is java.util.concurrent.ExecutionException) e.cause ?: e else e
        when {
            x is MsalInteractionRequiredException -> null
            generateSequence<Throwable>(x) { it.cause }.any { it is java.io.IOException } -> throw RemoteProblem.Offline(x)
            x is MsalServiceException && x.statusCode() in 500..599 || x is MsalThrottlingException -> throw RemoteProblem.Busy(0)
            else -> throw x
        }
    }

    companion object { const val AUTHORITY = "https://login.microsoftonline.com/consumers/"; private val SCOPES = setOf("Files.ReadWrite.AppFolder") }
}
