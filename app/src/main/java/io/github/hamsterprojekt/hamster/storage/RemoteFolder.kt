package io.github.hamsterprojekt.hamster.storage

/** A file in a cloud folder, with the provider's identifier of its current content. */
data class RemoteEntry(val name: String, val revision: String)

data class RemoteFile(val text: String, val revision: String)

sealed interface WriteResult {
    data class Written(val revision: String) : WriteResult

    /** The file is no longer the expected revision: someone else changed it. */
    data object Conflict : WriteResult
}

/** Raised when the user must sign in again (no token, or a refused one). */
class AuthenticationRequired(provider: Provider, cause: Throwable? = null) :
    Exception("Sign in to ${provider.label} again", cause)

/**
 * The folder of Markdown files in a cloud storage. Writes are conditional:
 * a write against a stale revision returns [WriteResult.Conflict] instead of
 * overwriting what another device wrote.
 */
interface RemoteFolder {
    val provider: Provider

    suspend fun list(): List<RemoteEntry>

    /** Content and revision, or null if there is no such file. */
    suspend fun download(name: String): RemoteFile?

    /** Write [text]; [expectedRevision] null means the file must not exist yet. */
    suspend fun upload(name: String, text: String, expectedRevision: String?): WriteResult

    /** Delete the file if it is still at [expectedRevision]. */
    suspend fun delete(name: String, expectedRevision: String): WriteResult
}

enum class Provider(val label: String) {
    DEVICE("This device"),
    DEVICE_FOLDER("Folder on this device"),
    GOOGLE_DRIVE("Google Drive"),
    ONEDRIVE("OneDrive"),
    DROPBOX("Dropbox"),
    ;

    val isCloud: Boolean get() = this == GOOGLE_DRIVE || this == ONEDRIVE || this == DROPBOX
}

/** Files the app reads and syncs: month files and the activities index. */
fun isHamsterFile(name: String): Boolean =
    name == io.github.hamsterprojekt.hamster.format.ActivityIndex.FILE_NAME ||
        io.github.hamsterprojekt.hamster.format.MonthFile.FILE_NAME.matches(name)
