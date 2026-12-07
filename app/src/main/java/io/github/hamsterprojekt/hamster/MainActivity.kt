package io.github.hamsterprojekt.hamster

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.hamsterprojekt.hamster.auth.GoogleAuth
import io.github.hamsterprojekt.hamster.storage.Provider
import io.github.hamsterprojekt.hamster.ui.AccountState
import io.github.hamsterprojekt.hamster.ui.HamsterTheme
import io.github.hamsterprojekt.hamster.ui.SettingsScreen
import io.github.hamsterprojekt.hamster.ui.TrackerScreen
import io.github.hamsterprojekt.hamster.ui.TrackerViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: TrackerViewModel by viewModels()
    private val container get() = (application as HamsterApp).container
    private var accounts by mutableStateOf(AccountState(false, false, false, false, false))
    private var googleSignedIn = false

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            viewModel.switchStorage(Provider.DEVICE_FOLDER, uri.toString())
        }
    }

    private val googleConsent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        try {
            val token = container.google.resultFrom(result.data).accessToken
            if (token != null) {
                googleSignedIn = true
                refreshAccounts()
                viewModel.switchStorage(Provider.GOOGLE_DRIVE)
            }
        } catch (e: Exception) {
            viewModel.report("Google Drive: ${e.message}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HamsterTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                var showSettings by rememberSaveable { mutableStateOf(false) }
                if (showSettings) {
                    BackHandler { showSettings = false }
                    SettingsScreen(
                        state = state,
                        accounts = accounts,
                        onBack = { showSettings = false },
                        onChoose = ::choose,
                        onSignOut = ::signOut,
                        viewModel = viewModel,
                    )
                } else {
                    TrackerScreen(state, viewModel, onOpenSettings = { showSettings = true })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (container.dropbox.finishSignIn()) viewModel.switchStorage(Provider.DROPBOX)
        refreshAccounts()
        viewModel.refresh()
    }

    private fun refreshAccounts() = lifecycleScope.launch {
        accounts = AccountState(
            googleSignedIn = googleSignedIn || viewModel.state.value.settings.provider == Provider.GOOGLE_DRIVE,
            microsoftConfigured = container.microsoft.isConfigured,
            microsoftSignedIn = runCatching { container.microsoft.isSignedIn() }.getOrDefault(false),
            dropboxConfigured = container.dropbox.isConfigured,
            dropboxSignedIn = container.dropbox.isSignedIn,
        )
    }

    private fun choose(provider: Provider) {
        when (provider) {
            Provider.DEVICE -> viewModel.switchStorage(provider)
            Provider.DEVICE_FOLDER -> pickFolder.launch(null)
            Provider.GOOGLE_DRIVE -> lifecycleScope.launch {
                try {
                    when (val outcome = container.google.authorize()) {
                        is GoogleAuth.Outcome.Token -> {
                            googleSignedIn = true
                            viewModel.switchStorage(provider)
                        }
                        is GoogleAuth.Outcome.NeedsConsent ->
                            googleConsent.launch(IntentSenderRequest.Builder(outcome.intent.intentSender).build())
                    }
                } catch (e: Exception) {
                    viewModel.report("Google Drive: ${e.message}")
                }
            }
            Provider.ONEDRIVE -> lifecycleScope.launch {
                try {
                    if (!container.microsoft.isSignedIn()) container.microsoft.signIn(this@MainActivity)
                    viewModel.switchStorage(provider)
                    refreshAccounts()
                } catch (e: Exception) {
                    viewModel.report("OneDrive: ${e.message}")
                }
            }
            Provider.DROPBOX ->
                if (container.dropbox.isSignedIn) viewModel.switchStorage(provider) else container.dropbox.startSignIn(this)
        }
    }

    private fun signOut(provider: Provider) {
        lifecycleScope.launch {
            when (provider) {
                Provider.ONEDRIVE -> runCatching { container.microsoft.signOut() }
                Provider.DROPBOX -> container.dropbox.signOut()
                Provider.GOOGLE_DRIVE -> googleSignedIn = false
                else -> Unit
            }
            // the files stay on the phone
            viewModel.switchStorage(Provider.DEVICE)
            refreshAccounts()
        }
    }
}
