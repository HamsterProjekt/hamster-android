package io.github.hamsterprojekt.hamster.sync

import io.github.hamsterprojekt.hamster.format.HamsterCalendar
import io.github.hamsterprojekt.hamster.storage.LocalFolder
import io.github.hamsterprojekt.hamster.storage.RemoteFolder
import io.github.hamsterprojekt.hamster.storage.WriteResult
import io.github.hamsterprojekt.hamster.storage.isHamsterFile
import io.github.hamsterprojekt.hamster.store.HamsterStore
import kotlinx.coroutines.sync.withLock

/**
 * Two-way sync between the working copy on the phone and a cloud folder.
 *
 * For each file the engine keeps the "base": the content and remote revision
 * of the last sync. A file changed on one side only is copied to the other;
 * a file changed on both sides is merged ([Merge]) and written to both.
 * Uploads are conditional on the remote revision, so a change made elsewhere
 * in the meantime is merged on the next round instead of being overwritten.
 */
class SyncEngine(
    private val store: HamsterStore,
    private val local: LocalFolder,
    private val remote: RemoteFolder,
    private val base: BaseStore,
    private val calendar: HamsterCalendar,
) {
    data class Report(val uploaded: Int, val downloaded: Int, val merged: Int, val retry: Boolean)

    /** What the sync remembers of a file. */
    interface BaseStore {
        fun get(name: String): Base?
        fun put(name: String, base: Base?)
        fun names(): Set<String>
    }

    data class Base(val text: String, val revision: String)

    suspend fun sync(): Report {
        var uploaded = 0
        var downloaded = 0
        var merged = 0
        var retry = false

        val remoteFiles = remote.list().filter { isHamsterFile(it.name) }.associate { it.name to it.revision }
        val localNames = store.lock.withLock { local.list().filter(::isHamsterFile) }
        val names = (remoteFiles.keys + localNames + base.names()).sorted()

        for (name in names) {
            val known = base.get(name)
            val localText = store.lock.withLock { local.read(name) }
            val remoteRevision = remoteFiles[name]
            val localChanged = localText != known?.text
            val remoteChanged = remoteRevision != known?.revision

            when {
                !localChanged && !remoteChanged -> Unit

                !localChanged -> {
                    // changed elsewhere only
                    val file = remoteRevision?.let { remote.download(name) }
                    if (writeLocalIfUnchanged(name, localText, file?.text)) {
                        base.put(name, file?.let { Base(it.text, it.revision) })
                        downloaded++
                    } else {
                        retry = true
                    }
                }

                !remoteChanged -> {
                    // changed on the phone only
                    val result = when {
                        localText != null -> remote.upload(name, localText, known?.revision)
                        known != null -> remote.delete(name, known.revision)
                        else -> null
                    }
                    when (result) {
                        is WriteResult.Written -> {
                            base.put(name, localText?.let { Base(it, result.revision) })
                            uploaded++
                        }
                        WriteResult.Conflict -> retry = true // merged next round
                        null -> Unit
                    }
                }

                else -> {
                    // changed on both sides
                    val file = remoteRevision?.let { remote.download(name) }
                    val result = Merge.file(name, known?.text, localText, file?.text, calendar)
                    if (result == null) {
                        if (file != null && remote.delete(name, file.revision) !is WriteResult.Written) {
                            retry = true
                            continue
                        }
                        if (writeLocalIfUnchanged(name, localText, null)) base.put(name, null) else retry = true
                        merged++
                        continue
                    }
                    when (val written = remote.upload(name, result, file?.revision)) {
                        is WriteResult.Written -> {
                            if (writeLocalIfUnchanged(name, localText, result)) {
                                base.put(name, Base(result, written.revision))
                            } else {
                                // the phone changed it again meanwhile: merge with this as base next round
                                base.put(name, Base(result, written.revision))
                                retry = true
                            }
                            merged++
                        }
                        WriteResult.Conflict -> retry = true
                    }
                }
            }
        }
        if (downloaded + merged > 0) store.reload()
        return Report(uploaded, downloaded, merged, retry)
    }

    /** Write the working copy, unless the phone changed it since [expected] was read. */
    private suspend fun writeLocalIfUnchanged(name: String, expected: String?, text: String?): Boolean =
        store.lock.withLock {
            if (local.read(name) != expected) return@withLock false
            local.write(name, text)
            true
        }
}
