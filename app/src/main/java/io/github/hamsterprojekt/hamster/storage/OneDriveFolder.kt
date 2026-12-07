package io.github.hamsterprojekt.hamster.storage

import io.github.hamsterprojekt.hamster.storage.Http.bodyText
import io.github.hamsterprojekt.hamster.storage.Http.fail
import io.github.hamsterprojekt.hamster.storage.Http.jsonBody
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

/**
 * A folder of OneDrive, by path from the root (created if missing), through
 * Microsoft Graph. Writes and deletes carry If-Match with the eTag, so a
 * change made elsewhere is never overwritten.
 */
class OneDriveFolder(
    private val path: List<String>,
    private val token: suspend () -> String,
) : RemoteFolder {
    override val provider = Provider.ONEDRIVE

    private val graph = "https://graph.microsoft.com/v1.0/me/drive"
    private var folderReady = false

    private fun encode(segments: List<String>) =
        segments.joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun item(name: String) = "$graph/root:/${encode(path + name)}"

    private suspend fun ensureFolder() {
        if (folderReady) return
        var parent = emptyList<String>()
        for (name in path) {
            val here = parent + name
            val exists = Http.call(Request.Builder().url("$graph/root:/${encode(here)}?\$select=id"), token()) { r ->
                when {
                    r.isSuccessful -> true
                    r.code == 404 -> false
                    else -> r.fail(provider)
                }
            }
            if (!exists) {
                val url = if (parent.isEmpty()) "$graph/root/children" else "$graph/root:/${encode(parent)}:/children"
                val body = buildJsonObject {
                    put("name", name)
                    putJsonObject("folder") {}
                    put("@microsoft.graph.conflictBehavior", "fail")
                }.toString().toRequestBody(JSON)
                Http.call(Request.Builder().url(url).post(body), token()) { r ->
                    if (!r.isSuccessful && r.code != 409) r.fail(provider)
                }
            }
            parent = here
        }
        folderReady = true
    }

    override suspend fun list(): List<RemoteEntry> {
        ensureFolder()
        val entries = mutableListOf<RemoteEntry>()
        var url: String? = "$graph/root:/${encode(path)}:/children?\$select=name,eTag,file&\$top=1000"
        while (url != null) {
            url = Http.call(Request.Builder().url(url), token()) { r ->
                if (!r.isSuccessful) r.fail(provider)
                val body = r.jsonBody()
                for (child in body["value"]!!.jsonArray.map { it.jsonObject }) {
                    if (child["file"] == null) continue
                    entries += RemoteEntry(child["name"]!!.jsonPrimitive.content, child["eTag"]!!.jsonPrimitive.content)
                }
                body["@odata.nextLink"]?.jsonPrimitive?.content
            }
        }
        return entries
    }

    override suspend fun download(name: String): RemoteFile? {
        val meta = Http.call(Request.Builder().url("${item(name)}?\$select=eTag,@microsoft.graph.downloadUrl"), token()) { r ->
            if (r.code == 404) return@call null
            if (!r.isSuccessful) r.fail(provider)
            r.jsonBody()
        } ?: return null
        val eTag = meta["eTag"]!!.jsonPrimitive.content
        val text = Http.call(Request.Builder().url("${item(name)}:/content"), token()) { r ->
            if (!r.isSuccessful) r.fail(provider)
            r.bodyText()
        }
        return RemoteFile(text, eTag)
    }

    override suspend fun upload(name: String, text: String, expectedRevision: String?): WriteResult {
        ensureFolder()
        val request = if (expectedRevision == null) {
            Request.Builder().url("${item(name)}:/content?@microsoft.graph.conflictBehavior=fail")
        } else {
            Request.Builder().url("${item(name)}:/content").header("If-Match", expectedRevision)
        }
        return Http.call(request.put(text.toRequestBody(MARKDOWN)), token()) { r ->
            when {
                r.isSuccessful -> WriteResult.Written(r.jsonBody()["eTag"]!!.jsonPrimitive.content)
                r.code == 409 || r.code == 412 -> WriteResult.Conflict
                else -> r.fail(provider)
            }
        }
    }

    override suspend fun delete(name: String, expectedRevision: String): WriteResult =
        Http.call(Request.Builder().url(item(name)).header("If-Match", expectedRevision).delete(), token()) { r ->
            when {
                r.isSuccessful || r.code == 404 -> WriteResult.Written("")
                r.code == 412 -> WriteResult.Conflict
                else -> r.fail(provider)
            }
        }

    companion object {
        val SCOPES = listOf("Files.ReadWrite")
        private val JSON = "application/json; charset=UTF-8".toMediaType()
        private val MARKDOWN = "text/markdown; charset=UTF-8".toMediaType()
    }
}
