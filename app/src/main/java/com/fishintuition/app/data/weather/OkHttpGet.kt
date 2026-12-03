package com.fishintuition.app.data.weather

import com.fishintuition.core.conditions.HttpGet
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** [HttpGet] over OkHttp with a per-request time limit (12 s unless given). */
class OkHttpGet(timeoutSeconds: Long = 12) : HttpGet {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .build()

    override fun get(url: String, headers: Map<String, String>): String {
        val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} from ${request.url.host}")
            return response.body?.string() ?: throw IOException("Empty response")
        }
    }
}
