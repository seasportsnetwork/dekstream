package com.dekstream.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Looks on GitHub for a newer DekTV for Windows, then downloads and runs its installer. */
object Updater {
    data class Update(val build: Int, val version: String, val url: String)
    var available by mutableStateOf<Update?>(null)
    var downloading by mutableStateOf<Float?>(null)

    /** jpackage passes the installed version (3.0.N) to the app. */
    val currentVersion: String get() = System.getProperty("jpackage.app-version") ?: "dev"
    private val currentBuild: Int get() = currentVersion.substringAfterLast('.').toIntOrNull() ?: Int.MAX_VALUE

    suspend fun check(force: Boolean = false): Update? {
        val list = runCatching { Net.json("https://api.github.com/repos/seasportsnetwork/dekstream/releases?per_page=40") }.getOrNull() ?: return null
        val newest = list.arr().mapNotNull { e ->
            val r = e.obj() ?: return@mapNotNull null
            val tag = r.str("tag_name") ?: return@mapNotNull null
            // One release per version holds every app (v3.0.N); older Windows-only releases were windows-v1.0.N.
            if (!(tag.startsWith("v") || tag.startsWith("windows-v")) || r.str("draft") == "true") return@mapNotNull null
            val build = tag.substringAfterLast('.').toIntOrNull() ?: return@mapNotNull null
            val exe = r.a("assets").firstOrNull { it.str("name")?.endsWith(".exe") == true }?.str("browser_download_url") ?: return@mapNotNull null
            Update(build, tag.removePrefix("windows-v").removePrefix("v"), exe)
        }.maxByOrNull { it.build } ?: return null
        if (newest.build <= currentBuild) return null
        if (!force && Store.skippedUpdate == newest.build) return null
        available = newest
        return newest
    }

    fun skip(u: Update) { Store.skippedUpdate = u.build; Store.save(); available = null }

    /** Downloads the setup .exe and starts it; the installer replaces this version (the app closes first). */
    suspend fun install(u: Update): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            downloading = 0f
            val f = File(System.getProperty("java.io.tmpdir"), "DekTV-Setup-${u.version}.exe")
            val req = okhttp3.Request.Builder().url(u.url).header("User-Agent", Net.UA).build()
            Net.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw NetError("HTTP ${r.code}")
                val body = r.body!!; val total = body.contentLength().coerceAtLeast(1)
                body.byteStream().use { input -> f.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16); var done = 0L
                    while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; downloading = done.toFloat() / total }
                } }
            }
            ProcessBuilder(f.absolutePath).start()
            true
        }.getOrElse { downloading = null; false }
    }
}
