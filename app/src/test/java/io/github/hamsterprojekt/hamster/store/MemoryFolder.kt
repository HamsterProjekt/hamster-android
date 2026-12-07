package io.github.hamsterprojekt.hamster.store

import io.github.hamsterprojekt.hamster.storage.LocalFolder

class MemoryFolder(val files: MutableMap<String, String> = mutableMapOf()) : LocalFolder {
    override fun list() = files.keys.toList()
    override fun read(name: String) = files[name]
    override fun write(name: String, text: String?) {
        if (text == null) files.remove(name) else files[name] = text
    }
}
