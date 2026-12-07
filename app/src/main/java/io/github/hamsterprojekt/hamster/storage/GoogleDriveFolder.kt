package io.github.hamsterprojekt.hamster.storage

import io.github.hamsterprojekt.hamster.storage.Http.bodyText
import io.github.hamsterprojekt.hamster.storage.Http.fail
import io.github.hamsterprojekt.hamster.storage.Http.jsonBody
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * A folder of Google Drive, by path from "My Drive" (created if missing).
 *
 * Drive v3 has no conditional writes, so the revision (the MD5 of the
 * content) is checked just before each write. Two devices writing the same
 * file within that instant can still overwrite each other; the next sync
 * shows the result on both.
 */
class GoogleDriveFolder(
    private val path: List<String>,
    private val token: suspend () -> String,
) : RemoteFolder {
    override val provider = Provider.GOOGLE_DRIVE

    private val api = "https://www.googleapis.com/drive/v3/files"
    private val upload = "https://www.googleapis.com/upload/drive/v3/files"
    private var folderId: String? = null
    private val ids = mutableMapOf<String, String>()

    private fun quote(text: String) = "'" + text.replace("\\", "\\\\").replace("'", "\\'") + "'"

    private suspend fun folder(): String {
        folderId?.let { return it }
        var parent = "root"
        for (name in path) {
            val q = "${quote(parent)} in parents and name = ${quote(name)} and " +
                "mimeType = 'application/vnd.google-apps.folder' and trashed = false"
            val url = api.toHttpUrl().newBuilder().addQueryParameter("q", q)
                .addQueryParameter("fields", "files(id)").addQueryParameter("spaces", "drive").build()
            val found = Http.call(Request.Builder().url(url), token()) { r ->
                if (!r.isSuccessful) r.fail(provider)
                r.jsonBody()["files"]!!.jsonArray.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
            }
            parent = found ?: run {
                val body = buildJsonObject {
                    put("name", name)
                    put("mimeType", "application/vnd.google-apps.folder")
                    putJsonArray("parents") { add(parent) }
                }.toString().toRequestBody(JSON)
                Http.call(Request.Builder().url("$api?fields=id").post(body), token()) { r ->
                    if (!r.isSuccessful) r.fail(provider)
                    r.jsonBody()["id"]!!.jsonPrimitive.content
                }
            }
        }
        folderId = parent
        return parent
    }

    private data class Meta(val id: String, val md5: String)

    private suspend fun meta(name: String): Meta? {
        val q = "${quote(folder())} in parents and name = ${quote(name)} and trashed = false"
        val url = api.toHttpUrl().newBuilder().addQueryParameter("q", q)
            .addQueryParameter("fields", "files(id,md5Checksum)").build()
        return Http.call(Request.Builder().url(url), token()) { r ->
            if (!r.isSuccessful) r.fail(provider)
            r.jsonBody()["files"]!!.jsonArray.firstOrNull()?.jsonObject?.let {
                Meta(it["id"]!!.jsonPrimitive.content, it["md5Checksum"]?.jsonPrimitive?.content ?: "")
            }
        }?.also { ids[name] = it.id }
    }

    override suspend fun list(): List<RemoteEntry> {
        val entries = mutableListOf<RemoteEntry>()
        var pageToken: String? = null
        do {
            val url = api.toHttpUrl().newBuilder()
                .addQueryParameter("q", "${quote(folder())} in parents and trashed = false")
                .addQueryParameter("fields", "nextPageToken,files(id,name,md5Checksum)")
                .addQueryParameter("pageSize", "1000")
                .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                .build()
            pageToken = Http.call(Request.Builder().url(url), token()) { r ->
                if (!r.isSuccessful) r.fail(provider)
                val body = r.jsonBody()
                for (file in body["files"]!!.jsonArray.map { it.jsonObject }) {
                    val name = file["name"]!!.jsonPrimitive.content
                    ids[name] = file["id"]!!.jsonPrimitive.content
                    entries += RemoteEntry(name, file["md5Checksum"]?.jsonPrimitive?.content ?: "")
                }
                body["nextPageToken"]?.jsonPrimitive?.content
            }
        } while (pageToken != null)
        return entries
    }

    override suspend fun download(name: String): RemoteFile? {
        val meta = meta(name) ?: return null
        val text = Http.call(Request.Builder().url("$api/${meta.id}?alt=media"), token()) { r ->
            if (!r.isSuccessful) r.fail(provider)
            r.bodyText()
        }
        return RemoteFile(text, meta.md5)
    }

    override suspend fun upload(name: String, text: String, expectedRevision: String?): WriteResult {
        val current = meta(name)
        if (current?.md5 != expectedRevision) return WriteResult.Conflict
        val content = text.toRequestBody(MARKDOWN)
        val md5 = if (current != null) {
            Http.call(
                Request.Builder().url("$upload/${current.id}?uploadType=media&fields=md5Checksum").patch(content),
                token(),
            ) { r ->
                if (!r.isSuccessful) r.fail(provider)
                r.jsonBody()["md5Checksum"]!!.jsonPrimitive.content
            }
        } else {
            val metadata = buildJsonObject {
                put("name", name)
                putJsonArray("parents") { add(folder()) }
            }.toString().toRequestBody(JSON)
            val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
                .addPart(metadata).addPart(content).build()
            Http.call(
                Request.Builder().url("$upload?uploadType=multipart&fields=id,md5Checksum").post(body),
                token(),
            ) { r ->
                if (!r.isSuccessful) r.fail(provider)
                val json = r.jsonBody()
                ids[name] = json["id"]!!.jsonPrimitive.content
                json["md5Checksum"]!!.jsonPrimitive.content
            }
        }
        return WriteResult.Written(md5)
    }

    override suspend fun delete(name: String, expectedRevision: String): WriteResult {
        val current = meta(name) ?: return WriteResult.Written("")
        if (current.md5 != expectedRevision) return WriteResult.Conflict
        // to the bin, not deleted for good
        val body = """{"trashed":true}""".toRequestBody(JSON)
        Http.call(Request.Builder().url("$api/${current.id}").patch(body), token()) { r ->
            if (!r.isSuccessful) r.fail(provider)
        }
        ids.remove(name)
        return WriteResult.Written("")
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive"
        private val JSON = "application/json; charset=UTF-8".toMediaType()
        private val MARKDOWN = "text/markdown; charset=UTF-8".toMediaType()
    }
}
