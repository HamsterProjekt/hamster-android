package io.github.hamsterprojekt.hamster.storage

import com.dropbox.core.InvalidAccessTokenException
import com.dropbox.core.v2.DbxClientV2
import com.dropbox.core.v2.files.DeleteErrorException
import com.dropbox.core.v2.files.DownloadErrorException
import com.dropbox.core.v2.files.FileMetadata
import com.dropbox.core.v2.files.ListFolderErrorException
import com.dropbox.core.v2.files.UploadErrorException
import com.dropbox.core.v2.files.WriteMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * A folder of Dropbox, by path from the root (created if missing). Writes
 * name the revision they replace (update mode with strict conflicts), so a
 * change made elsewhere is never overwritten.
 */
class DropboxFolder(
    path: List<String>,
    private val client: () -> DbxClientV2,
) : RemoteFolder {
    override val provider = Provider.DROPBOX

    private val folder = "/" + path.joinToString("/")

    private fun file(name: String) = "$folder/$name"

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: InvalidAccessTokenException) {
            throw AuthenticationRequired(provider, e)
        }
    }

    override suspend fun list(): List<RemoteEntry> = io {
        val files = client().files()
        var result = try {
            files.listFolder(folder)
        } catch (e: ListFolderErrorException) {
            if (e.errorValue.isPath && e.errorValue.pathValue.isNotFound) {
                files.createFolderV2(folder)
                return@io emptyList()
            }
            throw e
        }
        val entries = mutableListOf<RemoteEntry>()
        while (true) {
            result.entries.filterIsInstance<FileMetadata>().forEach { entries += RemoteEntry(it.name, it.rev) }
            if (!result.hasMore) break
            result = files.listFolderContinue(result.cursor)
        }
        entries
    }

    override suspend fun download(name: String): RemoteFile? = io {
        val out = ByteArrayOutputStream()
        try {
            val meta = client().files().download(file(name)).download(out)
            RemoteFile(out.toByteArray().toString(Charsets.UTF_8), meta.rev)
        } catch (e: DownloadErrorException) {
            if (e.errorValue.isPath && e.errorValue.pathValue.isNotFound) null else throw e
        }
    }

    override suspend fun upload(name: String, text: String, expectedRevision: String?): WriteResult = io {
        val mode = if (expectedRevision == null) WriteMode.ADD else WriteMode.update(expectedRevision)
        try {
            val meta = client().files().uploadBuilder(file(name))
                .withMode(mode).withAutorename(false).withStrictConflict(true)
                .uploadAndFinish(text.byteInputStream(Charsets.UTF_8))
            WriteResult.Written(meta.rev)
        } catch (e: UploadErrorException) {
            if (e.errorValue.isPath && e.errorValue.pathValue.reason.isConflict) WriteResult.Conflict else throw e
        }
    }

    override suspend fun delete(name: String, expectedRevision: String): WriteResult = io {
        try {
            client().files().deleteV2(file(name), expectedRevision)
            WriteResult.Written("")
        } catch (e: DeleteErrorException) {
            when {
                e.errorValue.isPathLookup && e.errorValue.pathLookupValue.isNotFound -> WriteResult.Written("")
                e.errorValue.isPathLookup -> WriteResult.Conflict // rev no longer current
                else -> throw e
            }
        }
    }
}
