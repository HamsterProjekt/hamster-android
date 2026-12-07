package io.github.hamsterprojekt.hamster

import android.content.Context
import androidx.core.net.toUri
import io.github.hamsterprojekt.hamster.auth.DropboxAuth
import io.github.hamsterprojekt.hamster.auth.GoogleAuth
import io.github.hamsterprojekt.hamster.auth.MicrosoftAuth
import io.github.hamsterprojekt.hamster.format.HamsterCalendar
import io.github.hamsterprojekt.hamster.storage.DirectoryFolder
import io.github.hamsterprojekt.hamster.storage.DropboxFolder
import io.github.hamsterprojekt.hamster.storage.GoogleDriveFolder
import io.github.hamsterprojekt.hamster.storage.LocalFolder
import io.github.hamsterprojekt.hamster.storage.OneDriveFolder
import io.github.hamsterprojekt.hamster.storage.Provider
import io.github.hamsterprojekt.hamster.storage.RemoteFolder
import io.github.hamsterprojekt.hamster.storage.SafFolder
import io.github.hamsterprojekt.hamster.storage.isHamsterFile
import io.github.hamsterprojekt.hamster.store.HamsterStore
import io.github.hamsterprojekt.hamster.sync.FileBaseStore
import io.github.hamsterprojekt.hamster.sync.SyncEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** What the app is working with: the store of the chosen storage, and how to sync it. */
class Session(
    val settings: SettingsState,
    val store: HamsterStore,
    val local: LocalFolder,
    val sync: SyncEngine?,
)

/** Wiring of the app, created once by [HamsterApp]. */
class AppContainer(private val context: Context) {
    val settings = Settings(context)
    val google = GoogleAuth(context)
    val microsoft = MicrosoftAuth(context)
    val dropbox = DropboxAuth(context)

    private val mutex = Mutex()
    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val root get() = File(context.filesDir, "hamster")

    private fun workingCopy(state: SettingsState): LocalFolder = when (state.provider) {
        Provider.DEVICE_FOLDER -> state.folderUri?.let { SafFolder(context, it.toUri()) }
            ?: DirectoryFolder(File(root, "device"))
        Provider.DEVICE -> DirectoryFolder(File(root, "device"))
        else -> DirectoryFolder(File(root, state.provider.name.lowercase()))
    }

    private fun remote(state: SettingsState): RemoteFolder? = when (state.provider) {
        Provider.GOOGLE_DRIVE -> GoogleDriveFolder(state.remoteSegments) { google.token() }
        Provider.ONEDRIVE -> OneDriveFolder(state.remoteSegments) { microsoft.token() }
        Provider.DROPBOX -> DropboxFolder(state.remoteSegments) { dropbox.client() }
        else -> null
    }

    /** The session for the current settings, built again when they changed. */
    suspend fun session(): Session = mutex.withLock {
        val state = settings.current()
        _session.value?.takeIf { sameStorage(it.settings, state) }?.let { return it }
        val local = workingCopy(state)
        val calendar = HamsterCalendar(state.dayStart)
        val store = HamsterStore(local, calendar)
        val sync = remote(state)?.let { remote ->
            val base = FileBaseStore(File(root, state.provider.name.lowercase() + "-sync"))
            base.bindTo(state.remoteSegments.joinToString("/"))
            SyncEngine(store, local, remote, base, calendar)
        }
        Session(state, store, local, sync).also { _session.value = it }
    }

    private fun sameStorage(a: SettingsState, b: SettingsState) =
        a.provider == b.provider && a.folderUri == b.folderUri && a.remotePath == b.remotePath &&
            a.dayStartMinutes == b.dayStartMinutes

    /**
     * Switch to another storage. If the new one has no files on the phone yet,
     * the current files are copied to it; with a cloud storage the first sync
     * then merges them with what is already there, so nothing is lost.
     */
    suspend fun switchStorage(provider: Provider, folderUri: String? = null, remotePath: String? = null) {
        val old = session()
        settings.setStorage(provider, folderUri, remotePath)
        val new = session()
        if (new.local.list().none(::isHamsterFile)) {
            old.store.lock.withLock {
                for (name in old.local.list().filter(::isHamsterFile)) new.local.write(name, old.local.read(name))
            }
            new.store.reload()
        }
        SyncScheduler.syncSoon(context)
    }

    suspend fun setDayStart(minutes: Int) {
        settings.setDayStart(minutes)
        session()
    }
}
