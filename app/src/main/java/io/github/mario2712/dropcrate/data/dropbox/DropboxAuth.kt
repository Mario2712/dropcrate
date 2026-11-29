package io.github.mario2712.dropcrate.data.dropbox

import android.content.Context
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.android.Auth
import com.dropbox.core.oauth.DbxCredential
import com.dropbox.core.v2.DbxClientV2
import io.github.mario2712.dropcrate.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class DropboxAccount(val connected: Boolean, val email: String? = null)

/**
 * Dropbox-Anmeldung über OAuth 2 mit PKCE (kein App-Secret in der APK). Der Credential inkl. Refresh-Token
 * wird mit dem Android Keystore verschlüsselt gespeichert; das SDK erneuert das Access-Token automatisch.
 */
class DropboxAuth(private val context: Context) {

    private val prefs = context.getSharedPreferences("dropbox_auth", Context.MODE_PRIVATE)
    private val config = DbxRequestConfig.newBuilder("Dropcrate/${BuildConfig.VERSION_NAME}").build()

    private val _account = MutableStateFlow(DropboxAccount(connected = loadCredential() != null, email = prefs.getString(KEY_EMAIL, null)))
    val account: StateFlow<DropboxAccount> = _account.asStateFlow()

    @Volatile private var cachedClient: DbxClientV2? = null

    val isConfigured: Boolean get() = BuildConfig.DROPBOX_APP_KEY.isNotBlank()

    /** Öffnet den Dropbox-Login (offizielle App oder Browser). */
    fun startLogin(activityContext: Context) {
        if (!isConfigured) return
        Auth.startOAuth2PKCE(activityContext, BuildConfig.DROPBOX_APP_KEY, config, SCOPES)
    }

    /** Nach Rückkehr aus dem Login aufrufen (z. B. in onResume); speichert den Credential, falls vorhanden. */
    suspend fun finishLoginIfPending(): Boolean {
        val credential = Auth.getDbxCredential() ?: return false
        if (loadCredential()?.refreshToken == credential.refreshToken) return false
        prefs.edit().putString(KEY_CREDENTIAL, SecretBox.encrypt(DbxCredential.Writer.writeToString(credential))).apply()
        cachedClient = null
        val email = withContext(Dispatchers.IO) { runCatching { client()?.users()?.currentAccount?.email }.getOrNull() }
        prefs.edit().putString(KEY_EMAIL, email).apply()
        _account.value = DropboxAccount(true, email)
        return true
    }

    fun disconnect() {
        val client = cachedClient
        prefs.edit().remove(KEY_CREDENTIAL).remove(KEY_EMAIL).apply()
        cachedClient = null
        _account.value = DropboxAccount(false)
        Thread { runCatching { client?.auth()?.tokenRevoke() } }.start()
    }

    /**
     * Gültiges Access-Token für direkte HTTP-Aufrufe (erneuert es bei Bedarf über das Refresh-Token).
     * [forceRefresh] nach einer 401-Antwort.
     */
    @Synchronized
    fun accessToken(forceRefresh: Boolean = false): String {
        val credential = loadCredential() ?: throw IllegalStateException("Dropbox nicht verbunden")
        val expiresAt = credential.expiresAt
        if (forceRefresh || (expiresAt != null && expiresAt < System.currentTimeMillis() + 5 * 60_000)) {
            credential.refresh(config)
            prefs.edit().putString(KEY_CREDENTIAL, SecretBox.encrypt(DbxCredential.Writer.writeToString(credential))).apply()
            cachedClient = null
        }
        return credential.accessToken
    }

    /** Client für API-Aufrufe, oder null, wenn nicht verbunden. */
    fun client(): DbxClientV2? {
        cachedClient?.let { return it }
        val credential = loadCredential() ?: return null
        return DbxClientV2(config, credential).also { cachedClient = it }
    }

    private fun loadCredential(): DbxCredential? = prefs.getString(KEY_CREDENTIAL, null)
        ?.let(SecretBox::decrypt)
        ?.let { runCatching { DbxCredential.Reader.readFully(it) }.getOrNull() }

    companion object {
        private const val KEY_CREDENTIAL = "credential"
        private const val KEY_EMAIL = "email"
        val SCOPES = listOf("account_info.read", "files.metadata.read", "files.content.read", "files.content.write")
    }
}
