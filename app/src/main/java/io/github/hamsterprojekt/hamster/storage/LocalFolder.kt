package io.github.hamsterprojekt.hamster.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileNotFoundException

/** The folder of Markdown files the app works on, on the device. */
interface LocalFolder {
    /** Names of the files in the folder. */
    fun list(): List<String>

    /** Content of the file, or null if there is none. */
    fun read(name: String): String?

    /** Replace the file; delete it if [text] is null. */
    fun write(name: String, text: String?)
}

/** A directory of the app's own storage (or any path the app may write). */
class DirectoryFolder(val directory: File) : LocalFolder {
    init {
        directory.mkdirs()
    }

    override fun list(): List<String> =
        directory.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }?.map { it.name }.orEmpty()

    override fun read(name: String): String? {
        val file = File(directory, name)
        return if (file.isFile) file.readText(Charsets.UTF_8) else null
    }

    override fun write(name: String, text: String?) {
        val file = File(directory, name)
        if (text == null) {
            file.delete()
            return
        }
        // atomic replace, as the desktop does
        val tmp = File(directory, ".$name.tmp")
        tmp.outputStream().use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "cannot write $file" }
        }
    }
}

/**
 * A folder the user picked with the system file picker (Storage Access
 * Framework): a folder kept in sync by Syncthing, Nextcloud or similar.
 */
class SafFolder(private val context: Context, private val treeUri: Uri) : LocalFolder {
    private val root: DocumentFile
        get() = DocumentFile.fromTreeUri(context, treeUri) ?: throw FileNotFoundException(treeUri.toString())

    override fun list(): List<String> =
        root.listFiles().filter { it.isFile }.mapNotNull { it.name }.filterNot { it.startsWith(".") }

    override fun read(name: String): String? {
        val file = root.findFile(name) ?: return null
        return context.contentResolver.openInputStream(file.uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    override fun write(name: String, text: String?) {
        val existing = root.findFile(name)
        if (text == null) {
            existing?.delete()
            return
        }
        val file = existing ?: root.createFile("text/markdown", name)
            ?: throw FileNotFoundException("cannot create $name")
        // "wt": truncate. Document providers have no atomic rename.
        context.contentResolver.openOutputStream(file.uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            ?: throw FileNotFoundException("cannot write $name")
    }
}
