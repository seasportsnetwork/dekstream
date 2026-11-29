package com.dekstream.desktop.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class NetError(msg: String) : Exception(msg)

/** HTTP with a small in-memory cache for JSON (scores, TMDB) so screens don't refetch constantly. */
object Net {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        // Some image hosts refuse requests without a browser-like agent.
        .addInterceptor { chain ->
            val r = chain.request()
            chain.proceed(if (r.header("User-Agent") == null) r.newBuilder().header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) DekTV/1.0").build() else r)
        }
        .build()
    private val slow = client.newBuilder().readTimeout(15, TimeUnit.MINUTES).callTimeout(15, TimeUnit.MINUTES).build()
    private val cache = ConcurrentHashMap<String, Pair<Long, JsonElement>>()
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
    const val UA = "DekTV Windows"

    suspend fun text(url: String, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(url).header("User-Agent", UA)
        headers.forEach { (k, v) -> b.header(k, v) }
        client.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw NetError("HTTP ${r.code}")
            r.body?.string() ?: ""
        }
    }

    suspend fun json(url: String, ttlSec: Long = 0, headers: Map<String, String> = emptyMap()): JsonElement {
        if (ttlSec > 0) cache[url]?.let { (t, v) -> if (System.currentTimeMillis() - t < ttlSec * 1000) return v }
        val body = text(url, headers)
        val v = withContext(Dispatchers.Default) { json.parseToJsonElement(body) }
        if (ttlSec > 0) cache[url] = System.currentTimeMillis() to v
        return v
    }

    /** Downloads a (possibly huge) file, e.g. the TV guide, to a temp file. */
    suspend fun download(url: String): File = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        slow.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw NetError("HTTP ${r.code}")
            val f = File.createTempFile("dektv", ".dat")
            f.deleteOnExit()
            r.body!!.byteStream().use { input -> f.outputStream().use { input.copyTo(it, 1 shl 16) } }
            f
        }
    }
}

fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

// Loose JSON readers: providers mix numbers and strings.
fun JsonElement?.obj(): JsonObject? = this as? JsonObject
fun JsonElement?.arr(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
fun JsonObject.int(k: String, def: Int = 0): Int = str(k)?.toDoubleOrNull()?.toInt() ?: def
fun JsonObject.dbl(k: String): Double? = str(k)?.toDoubleOrNull()
fun JsonObject.o(k: String): JsonObject? = this[k] as? JsonObject
fun JsonObject.a(k: String): List<JsonObject> = (this[k] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

fun String?.nilIfBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/** Stable id from text (Java's String.hashCode, kept positive) — same as the phone apps. */
fun stableId(s: String): Int = s.hashCode() and 0x7fffffff
