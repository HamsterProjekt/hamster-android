package io.github.hamsterprojekt.hamster.sync

import java.io.File

/** The sync base of each file, as files: `name` (content) and `name.rev` (remote revision). */
class FileBaseStore(private val directory: File) : SyncEngine.BaseStore {
    init {
        directory.mkdirs()
    }

    override fun get(name: String): SyncEngine.Base? {
        val text = File(directory, name)
        val rev = File(directory, "$name.rev")
        if (!text.isFile || !rev.isFile) return null
        return SyncEngine.Base(text.readText(), rev.readText())
    }

    override fun put(name: String, base: SyncEngine.Base?) {
        val text = File(directory, name)
        val rev = File(directory, "$name.rev")
        if (base == null) {
            text.delete()
            rev.delete()
        } else {
            text.writeText(base.text)
            rev.writeText(base.revision)
        }
    }

    override fun names(): Set<String> =
        directory.listFiles()?.map { it.name }?.filter { !it.endsWith(".rev") && !it.startsWith(".") }?.toSet().orEmpty()

    /** Forget everything when the base was made for another remote folder. */
    fun bindTo(target: String) {
        val marker = File(directory, ".target")
        if (marker.isFile && marker.readText() == target) return
        directory.listFiles()?.forEach { it.delete() }
        marker.writeText(target)
    }
}
