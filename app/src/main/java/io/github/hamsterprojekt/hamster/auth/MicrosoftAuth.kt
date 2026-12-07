package io.github.hamsterprojekt.hamster.auth

import android.app.Activity
import android.content.Context
import com.microsoft.identity.client.AcquireTokenSilentParameters
import com.microsoft.identity.client.AuthenticationCallback
import com.microsoft.identity.client.IAuthenticationResult
import com.microsoft.identity.client.IPublicClientApplication
import com.microsoft.identity.client.ISingleAccountPublicClientApplication
import com.microsoft.identity.client.PublicClientApplication
import com.microsoft.identity.client.SignInParameters
import com.microsoft.identity.client.exception.MsalException
import com.microsoft.identity.client.exception.MsalUiRequiredException
import io.github.hamsterprojekt.hamster.BuildConfig
import io.github.hamsterprojekt.hamster.storage.AuthenticationRequired
import io.github.hamsterprojekt.hamster.storage.OneDriveFolder
import io.github.hamsterprojekt.hamster.storage.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * OneDrive access through MSAL, for personal and work or school accounts.
 * The client id and signature hash come from oauth.properties.
 */
class MicrosoftAuth(private val context: Context) {
    val isConfigured: Boolean get() = BuildConfig.MSAL_CLIENT_ID.isNotEmpty() && BuildConfig.MSAL_SIGNATURE_HASH.isNotEmpty()

    private val mutex = Mutex()
    private var app: ISingleAccountPublicClientApplication? = null

    private fun configFile(): File {
        val redirect = "msauth://${context.packageName}/" + URLEncoder.encode(BuildConfig.MSAL_SIGNATURE_HASH, "UTF-8")
        val json = """
            {
              "client_id": "${BuildConfig.MSAL_CLIENT_ID}",
              "redirect_uri": "$redirect",
              "account_mode": "SINGLE",
              "broker_redirect_uri_registered": false,
              "authorization_user_agent": "DEFAULT",
              "authorities": [
                { "type": "AAD", "audience": { "type": "AzureADandPersonalMicrosoftAccount" }, "default": true }
              ]
            }
        """.trimIndent()
        return File(context.noBackupFilesDir, "msal_config.json").apply { writeText(json) }
    }

    private suspend fun app(): ISingleAccountPublicClientApplication = mutex.withLock {
        app ?: suspendCancellableCoroutine<ISingleAccountPublicClientApplication> { cont ->
            PublicClientApplication.createSingleAccountPublicClientApplication(
                context,
                configFile(),
                object : IPublicClientApplication.ISingleAccountApplicationCreatedListener {
                    override fun onCreated(application: ISingleAccountPublicClientApplication) = cont.resume(application)
                    override fun onError(exception: MsalException) = cont.resumeWithException(exception)
                },
            )
        }.also { app = it }
    }

    suspend fun isSignedIn(): Boolean = isConfigured && withContext(Dispatchers.IO) {
        app().currentAccount.currentAccount != null
    }

    suspend fun signIn(activity: Activity) {
        val application = app()
        suspendCancellableCoroutine { cont ->
            application.signIn(
                SignInParameters.builder()
                    .withActivity(activity)
                    .withScopes(OneDriveFolder.SCOPES)
                    .withCallback(object : AuthenticationCallback {
                        override fun onSuccess(result: IAuthenticationResult) = cont.resume(Unit)
                        override fun onError(exception: MsalException) = cont.resumeWithException(exception)
                        override fun onCancel() = cont.resumeWithException(IllegalStateException("Sign-in cancelled"))
                    })
                    .build(),
            )
        }
    }

    suspend fun token(): String = withContext(Dispatchers.IO) {
        val application = app()
        val account = application.currentAccount.currentAccount ?: throw AuthenticationRequired(Provider.ONEDRIVE)
        try {
            application.acquireTokenSilent(
                AcquireTokenSilentParameters.Builder()
                    .forAccount(account)
                    .fromAuthority(account.authority)
                    .withScopes(OneDriveFolder.SCOPES)
                    .build(),
            ).accessToken
        } catch (e: MsalUiRequiredException) {
            throw AuthenticationRequired(Provider.ONEDRIVE, e)
        }
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        if (isConfigured) app().signOut()
    }
}
