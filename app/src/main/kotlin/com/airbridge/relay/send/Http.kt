package com.airbridge.relay.send

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object Http {

    private val JSON = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    data class Result(val code: Int, val body: String, val error: String? = null) {
        val ok: Boolean get() = error == null && code in 200..299
        fun describe(): String = error ?: "HTTP $code ${body.take(160)}"
        fun safeEncryptedError(channel: String): String = if (code == 0) "$channel 连接失败" else "$channel 返回 HTTP $code"
    }

    suspend fun postJson(url: String, json: String, headers: Map<String, String> = emptyMap()): Result =
        execute {
            Request.Builder()
                .url(url)
                .post(json.toRequestBody(JSON))
                .apply { headers.forEach { (key, value) -> header(key, value) } }
                .build()
        }

    private suspend fun execute(build: () -> Request): Result = withContext(Dispatchers.IO) {
        try {
            val request = build()
            client.newCall(request).execute().use { response ->
                Result(response.code, response.body?.string().orEmpty())
            }
        } catch (e: Exception) {
            Result(0, "", e.message ?: e.javaClass.simpleName)
        }
    }
}
