package io.github.hamsterprojekt.hamster.auth

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.android.Auth
import com.dropbox.core.oauth.DbxCredential
import com.dropbox.core.v2.DbxClientV2
import io.github.hamsterprojekt.hamster.BuildConfig
import io.github.hamsterprojekt.hamster.storage.AuthenticationRequired
import io.github.hamsterprojekt.hamster.storage.Provider

/**
 * Dropbox access with OAuth PKCE (no app secret in the app). The refresh
 * token is kept in the app's private storage.
 */
class DropboxAuth(context: Context) {
    val isConfigured: Boolean get() = BuildConfig.DROPBOX_APP_KEY.isNotEmpty()

    private val prefs = context.getSharedPreferences("dropbox", Context.MODE_PRIVATE)
    private val config = DbxRequestConfig.newBuilder("hamster-android").build()
    private var awaitingResult = false

    val isSignedIn: Boolean get() = prefs.contains(KEY)

    fun startSignIn(activity: Activity) {
        awaitingResult = true
        Auth.startOAuth2PKCE(activity, BuildConfig.DROPBOX_APP_KEY, config, SCOPES)
    }

    /** Call when the app comes back to the front: keeps the credential of a finished sign-in. */
    fun finishSignIn(): Boolean {
        if (!awaitingResult) return false
        awaitingResult = false
        val credential = Auth.getDbxCredential() ?: return false
        prefs.edit { putString(KEY, DbxCredential.Writer.writeToString(credential)) }
        return true
    }

    fun client(): DbxClientV2 {
        val stored = prefs.getString(KEY, null) ?: throw AuthenticationRequired(Provider.DROPBOX)
        return DbxClientV2(config, DbxCredential.Reader.readFully(stored))
    }

    fun signOut() {
        prefs.edit { remove(KEY) }
    }

    companion object {
        private const val KEY = "credential"
        private val SCOPES = listOf("account_info.read", "files.metadata.read", "files.content.read", "files.content.write")
    }
}
