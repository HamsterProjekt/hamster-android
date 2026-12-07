package io.github.hamsterprojekt.hamster.auth

import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import io.github.hamsterprojekt.hamster.storage.AuthenticationRequired
import io.github.hamsterprojekt.hamster.storage.GoogleDriveFolder
import io.github.hamsterprojekt.hamster.storage.Provider
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google Drive access through Google Identity Services. The app is known
 * to Google by its package name and the SHA-1 of its signing certificate
 * (docs/cloud-setup.md): there is no client id in the code.
 */
class GoogleAuth(context: Context) {
    private val client = Identity.getAuthorizationClient(context)

    private fun request() = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(GoogleDriveFolder.SCOPE)))
        .build()

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
    }

    /** A token, or the consent screen to show first. */
    sealed interface Outcome {
        data class Token(val value: String) : Outcome
        data class NeedsConsent(val intent: PendingIntent) : Outcome
    }

    suspend fun authorize(): Outcome {
        val result = client.authorize(request()).await()
        val pending = result.pendingIntent
        return if (result.hasResolution() && pending != null) Outcome.NeedsConsent(pending) else Outcome.Token(result.accessToken!!)
    }

    /** A token without any screen; for the background sync. */
    suspend fun token(): String = when (val outcome = authorize()) {
        is Outcome.Token -> outcome.value
        is Outcome.NeedsConsent -> throw AuthenticationRequired(Provider.GOOGLE_DRIVE)
    }

    fun resultFrom(data: Intent?): AuthorizationResult = client.getAuthorizationResultFromIntent(data)
}
