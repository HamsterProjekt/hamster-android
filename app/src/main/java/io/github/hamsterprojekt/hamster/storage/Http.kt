package io.github.hamsterprojekt.hamster.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

internal object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    val json = Json { ignoreUnknownKeys = true }

    class HttpError(val code: Int, message: String) : IOException("HTTP $code: $message")

    /** Run [request] with a bearer token; [handle] gets the response, whatever its status. */
    suspend fun <T> call(request: Request.Builder, token: String, handle: (Response) -> T): T =
        withContext(Dispatchers.IO) {
            client.newCall(request.header("Authorization", "Bearer $token").build()).execute().use(handle)
        }

    fun Response.bodyText(): String = body.string()

    fun Response.jsonBody(): JsonObject = json.parseToJsonElement(bodyText()).jsonObject

    fun Response.fail(provider: Provider): Nothing {
        if (code == 401) throw AuthenticationRequired(provider)
        throw HttpError(code, bodyText().take(300))
    }
}
