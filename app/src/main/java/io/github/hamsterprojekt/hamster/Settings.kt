package io.github.hamsterprojekt.hamster

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.hamsterprojekt.hamster.storage.Provider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalTime

private val Context.dataStore by preferencesDataStore("settings")

data class SettingsState(
    val provider: Provider = Provider.DEVICE,
    /** Folder picked with the system file picker, for [Provider.DEVICE_FOLDER]. */
    val folderUri: String? = null,
    /** Folder in the cloud storage, slash-separated from its root. */
    val remotePath: String = DEFAULT_REMOTE_PATH,
    val dayStartMinutes: Int = 330,
    val syncStatus: String = "",
) {
    val dayStart: LocalTime get() = LocalTime.of(dayStartMinutes / 60, dayStartMinutes % 60)
    val remoteSegments: List<String> get() = remotePath.split('/').map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val DEFAULT_REMOTE_PATH = "Hamster"
    }
}

class Settings(private val context: Context) {
    private object Keys {
        val provider = stringPreferencesKey("provider")
        val folderUri = stringPreferencesKey("folder_uri")
        val remotePath = stringPreferencesKey("remote_path")
        val dayStart = intPreferencesKey("day_start_minutes")
        val syncStatus = stringPreferencesKey("sync_status")
    }

    val state: Flow<SettingsState> = context.dataStore.data.map { p ->
        SettingsState(
            provider = p[Keys.provider]?.let { runCatching { Provider.valueOf(it) }.getOrNull() } ?: Provider.DEVICE,
            folderUri = p[Keys.folderUri],
            remotePath = p[Keys.remotePath] ?: SettingsState.DEFAULT_REMOTE_PATH,
            dayStartMinutes = p[Keys.dayStart] ?: 330,
            syncStatus = p[Keys.syncStatus] ?: "",
        )
    }

    suspend fun current(): SettingsState = state.first()

    suspend fun setStorage(provider: Provider, folderUri: String? = null, remotePath: String? = null) {
        context.dataStore.edit { p ->
            p[Keys.provider] = provider.name
            if (folderUri != null) p[Keys.folderUri] = folderUri
            if (remotePath != null) p[Keys.remotePath] = remotePath
            p.remove(Keys.syncStatus)
        }
    }

    suspend fun setDayStart(minutes: Int) = context.dataStore.edit { it[Keys.dayStart] = minutes }

    suspend fun setSyncStatus(status: String) = context.dataStore.edit { it[Keys.syncStatus] = status }
}
