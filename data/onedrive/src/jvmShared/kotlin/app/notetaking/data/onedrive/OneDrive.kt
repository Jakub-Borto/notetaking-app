package app.notetaking.data.onedrive

import app.notetaking.application.*
import app.notetaking.application.errors.ExpectedProblem
import io.ktor.client.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Puts account, storage and sync together. */
fun oneDrive(store: Store, files: FileStore, account: OneDriveAccount, scope: kotlinx.coroutines.CoroutineScope, tmp: String, deviceName: () -> String, version: String, nowMs: () -> Long, onError: (Throwable, String) -> Unit, metered: kotlinx.coroutines.flow.StateFlow<Boolean> = MutableStateFlow(false), day: () -> Int = { 0 }, temporary: (suspend (suspend (Store) -> Unit) -> Unit)? = null, onFile: (String) -> Unit): OneDriveSync {
    val sync = OneDriveSync(store, files, account.remote, { account.isConnected.value }, scope, tmp, deviceName, version, nowMs, onError, onFile, metered = metered)
    if (temporary != null) sync.backups = BackupKeeper(store, account.remote, deviceName, version, nowMs, day, temporary, { sync.sync(null).state.let { it is SyncState.UpToDate || it is SyncState.WaitingForWifi } }).also { b -> scope.launch { store.commits.collect { b.restorer.check(it) } } }
    sync.account = account; account.onChange = { if (it) sync.connected() else sync.disconnected() }
    return sync
}

/** For development builds only: signs in to the fake server without asking. */
class FakeAccount : Account { override suspend fun token(fresh: Boolean) = "token-1"; override suspend fun signIn() = Unit; override suspend fun signOut() = Unit }

/** The sign-in with its client ID, and the storage behind it. The client ID comes from Settings and is never part of the app (SET-2). */
class OneDriveAccount(
    private val secrets: Secrets, private val newClient: () -> HttpClient, private val io: CoroutineDispatcher, override val redirect: String?, private val make: (clientId: String) -> Account,
    private val login: String = "https://login.microsoftonline.com/consumers", private val graph: String = "https://graph.microsoft.com/v1.0/me/drive/special/approot",
) : CloudAccount, Account {
    private var account: Account? = null
    private fun account(): Account? = synchronized(this) { account ?: secrets.text(SecretNames.CLIENT_ID)?.let(make)?.also { account = it } }
    override val clientId = MutableStateFlow(masked(secrets.text(SecretNames.CLIENT_ID)))
    override val isConnected = MutableStateFlow(secrets.get(CONNECTED) != null && clientId.value.isNotEmpty())
    var onChange: (Boolean) -> Unit = {}
    val remote: Remote = Graph(newClient, this, secrets, io, graph)
    private val http by lazy { newClient().config { install(HttpTimeout) { connectTimeoutMillis = 15_000; requestTimeoutMillis = 25_000 } } }

    override suspend fun setClientId(id: String): Unit = withContext(io) {
        val clean = id.trim().lowercase(); if (!FORM.matches(clean)) throw ExpectedProblem("That is not a client ID. It looks like 00000000-0000-0000-0000-000000000000.")
        if (clean == secrets.text(SecretNames.CLIENT_ID)) return@withContext
        if (isConnected.value) signOut()
        secrets.setText(SecretNames.CLIENT_ID, clean); synchronized(this@OneDriveAccount) { account = null }; clientId.value = masked(clean)
    }

    /** Asks Microsoft whether the ID exists and may be used like this, without signing in. When signed in, it looks into the folder instead. */
    override suspend fun test(): Pair<Boolean, String> = withContext(io) {
        val id = secrets.text(SecretNames.CLIENT_ID) ?: return@withContext false to "Enter the client ID first."
        try {
            if (isConnected.value) { remote.list("v1"); return@withContext true to "Connection works. The app can reach its folder in OneDrive." }
            val r = http.submitForm("$login/oauth2/v2.0/devicecode", parameters { append("client_id", id); append("scope", "Files.ReadWrite.AppFolder offline_access") })
            val text = r.bodyAsText()
            when {
                r.status.isSuccess() -> true to "Microsoft knows this ID. You can connect now."
                "AADSTS700016" in text || "unauthorized_client" in text -> false to "Microsoft doesn’t know this ID for personal accounts. Check that it is the “Application (client) ID”."
                "AADSTS7000218" in text || "invalid_client" in text -> false to "The app registration must allow public client flows (Authentication, Advanced settings)."
                else -> false to "Microsoft answered: ${Regex("AADSTS\\d+[^\\\\\"]{0,160}").find(text)?.value ?: r.status}"
            }
        } catch (e: RemoteProblem.SignIn) { false to "Please sign in again." } catch (e: RemoteProblem.Offline) { false to NO_NET } catch (e: RemoteProblem) { false to "OneDrive can’t be reached right now. Try again in a minute." } catch (e: java.io.IOException) { false to NO_NET } catch (e: java.nio.channels.UnresolvedAddressException) { false to NO_NET }
    }

    override suspend fun signIn() {
        val a = account() ?: throw ExpectedProblem("Enter the client ID in “Keys and IDs” first.")
        try { a.signIn() } catch (e: RemoteProblem.Offline) { throw ExpectedProblem(NO_NET, e) } catch (e: RemoteProblem) { throw ExpectedProblem("Microsoft can’t be reached right now. Try again in a minute.", e) }
        withContext(io) { secrets.set(CONNECTED, byteArrayOf(1)) }; isConnected.value = true; onChange(true)
    }

    override suspend fun signOut() {
        isConnected.value = false; onChange(false)
        withContext(io) { secrets.set(CONNECTED, null); secrets.set(SecretNames.UPLOADS, null) }
        try { account()?.signOut() } catch (e: RemoteProblem) { /* Expected without internet: the sign-in on this device is deleted anyway. */ secrets.set(SecretNames.SIGN_IN, null) }
    }

    override suspend fun token(fresh: Boolean): String? = account()?.token(fresh)

    companion object { private const val CONNECTED = "connected"; private const val NO_NET = "No internet connection."; private val FORM = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") }
}
