package io.github.hamsterprojekt.hamster.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.hamsterprojekt.hamster.format.TimeRange
import io.github.hamsterprojekt.hamster.storage.Provider

/** What the settings screen needs to know about the accounts. */
data class AccountState(
    val googleSignedIn: Boolean,
    val microsoftConfigured: Boolean,
    val microsoftSignedIn: Boolean,
    val dropboxConfigured: Boolean,
    val dropboxSignedIn: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: TrackerState,
    accounts: AccountState,
    onBack: () -> Unit,
    onChoose: (Provider) -> Unit,
    onSignOut: (Provider) -> Unit,
    viewModel: TrackerViewModel,
) {
    val settings = state.settings
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Where the activities are kept", style = MaterialTheme.typography.titleMedium)
            Text(
                "The same Markdown files as Hamster on the desktop: activities.md and one file per month.",
                style = MaterialTheme.typography.bodySmall,
            )
            for (provider in Provider.entries) {
                val (enabled, note) = when (provider) {
                    Provider.DEVICE -> true to "Only on this phone"
                    Provider.DEVICE_FOLDER -> true to (settings.folderUri?.let { "Kept in sync by another app (Syncthing, Nextcloud...)" } ?: "Pick a folder, for example one kept in sync by Syncthing")
                    Provider.GOOGLE_DRIVE -> true to (if (accounts.googleSignedIn) "Signed in" else "Asks for access to your Drive")
                    Provider.ONEDRIVE -> accounts.microsoftConfigured to when {
                        !accounts.microsoftConfigured -> "Not set up in this build (docs/cloud-setup.md)"
                        accounts.microsoftSignedIn -> "Signed in"
                        else -> "Asks you to sign in"
                    }
                    Provider.DROPBOX -> accounts.dropboxConfigured to when {
                        !accounts.dropboxConfigured -> "Not set up in this build (docs/cloud-setup.md)"
                        accounts.dropboxSignedIn -> "Signed in"
                        else -> "Asks you to sign in"
                    }
                }
                Row(
                    Modifier.fillMaxWidth().selectable(
                        selected = settings.provider == provider,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onChoose(provider) },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = settings.provider == provider, onClick = null, enabled = enabled)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(provider.label, style = MaterialTheme.typography.bodyLarge)
                        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (settings.provider.isCloud) {
                HorizontalDivider()
                var path by rememberSaveable(settings.remotePath) { mutableStateOf(settings.remotePath) }
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Folder in ${settings.provider.label}") },
                    supportingText = { Text("Where the desktop's markdown folder is synced, e.g. Hamster or Apps/hamster/markdown") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (path.trim().trim('/') != settings.remotePath) {
                        Button(onClick = { viewModel.setRemotePath(path) }) { Text("Use this folder") }
                    }
                    Button(onClick = viewModel::syncNow) { Text("Sync now") }
                    OutlinedButton(onClick = { onSignOut(settings.provider) }) { Text("Sign out") }
                }
                if (settings.syncStatus.isNotEmpty()) Text(settings.syncStatus, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider()
            Text("Day start", style = MaterialTheme.typography.titleMedium)
            var dayStart by rememberSaveable(settings.dayStartMinutes) { mutableStateOf(settings.dayStart.format(TimeRange.TIME_FMT)) }
            OutlinedTextField(
                value = dayStart,
                onValueChange = { text ->
                    dayStart = text
                    TimeRange.parseTime(text)?.let { viewModel.setDayStart(it.hour * 60 + it.minute) }
                },
                label = { Text("HH:MM") },
                supportingText = { Text("Work before this time counts for the day before. Use the same as on the desktop.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
