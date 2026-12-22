package com.dekstream.tv.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** A subtitle file found online for what's playing. */
data class SubTrack(val url: String, val lang: String, val source: String) {
    /** ISO 639-1 where possible ("en"), so it can be compared with the preferred language. */
    val code: String get() = Subtitles.toTwoLetter(lang)
    val language: String get() = Subtitles.languageName(lang)
}

/**
 * Online subtitles, the way Nuvio does it: look the title up on OpenSubtitles (through the free
 * Stremio OpenSubtitles addon) plus any subtitle addons you've installed, then download the one
 * you pick, fix its text encoding and apply your timing offset.
 */
object Subtitles {
    private const val OPENSUBS = "https://opensubtitles-v3.strem.io"
    private val http get() = com.dekstream.tv.DekStreamApp.instance.http
    private val idCache = ConcurrentHashMap<String, Pair<String, String>>()
    private val listCache = ConcurrentHashMap<String, Pair<Long, List<SubTrack>>>()

    /** Stremio type and id ("movie", "tt0111161" / "series", "tt0903747:1:2") for a request, if we can work it out. */
    suspend fun idFor(req: PlayRequest): Pair<String, String>? {
        if (req.isLive) return null
        req.progressKey?.takeIf { it.startsWith("st:") }?.split(':', limit = 3)?.let { if (it.size == 3) return it[1] to it[2] }
        val ep = req.subtitle?.let { Regex("^S(\\d+)\\s*E(\\d+)").find(it) }
        val cacheKey = req.title + "|" + (ep?.value ?: "")
        idCache[cacheKey]?.let { return it }
        val found = runCatching {
            if (ep != null) {
                val show = Stremio.lookup("series", req.title) ?: return null
                "series" to "${show.preview.id}:${ep.groupValues[1].toInt()}:${ep.groupValues[2].toInt()}"
            } else {
                val m = Stremio.lookup("movie", req.title) ?: return null
                "movie" to m.preview.id
            }
        }.getOrNull() ?: return null
        if (!found.second.startsWith("tt")) return null
        idCache[cacheKey] = found
        return found
    }

    /** Every subtitle we can find, preferred language first. */
    suspend fun find(c: Context, type: String, id: String): List<SubTrack> {
        val key = "$type/$id"
        listCache[key]?.takeIf { System.currentTimeMillis() - it.first < 6 * 3600_000L }?.let { return it.second }
        val sources = buildList {
            add("OpenSubtitles" to OPENSUBS)
            runCatching { Stremio.addons(c) }.getOrDefault(emptyList())
                .filter { "subtitles" in it.resources && !it.url.contains("opensubtitles-v3") }
                .forEach { add(it.name to it.url.trim().removeSuffix("/manifest.json").removeSuffix("/")) }
        }
        val all = coroutineScope {
            sources.map { (name, base) ->
                async(Dispatchers.IO) {
                    runCatching {
                        val body = http.newCall(Request.Builder().url("$base/subtitles/$type/$id.json").build()).execute().use { it.body?.string() ?: "{}" }
                        val arr = JSONObject(body).optJSONArray("subtitles") ?: return@runCatching emptyList()
                        (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val url = o.optString("url").ifBlank { null } ?: return@mapNotNull null
                            SubTrack(url, o.optString("lang").ifBlank { "und" }, name)
                        }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten().distinctBy { it.url }
        }
        val pref = PlaybackPrefs.subLang
        val sorted = all.sortedWith(compareBy({ if (it.code == pref) 0 else if (it.code == "en") 1 else 2 }, { it.language }))
        if (sorted.isNotEmpty()) listCache[key] = System.currentTimeMillis() to sorted
        return sorted
    }

    /** Downloads the file, fixes the encoding, shifts the timing, and returns a local file + its type. */
    suspend fun prepare(c: Context, t: SubTrack, offsetMs: Long): Pair<Uri, String>? = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            http.newCall(Request.Builder().url(t.url).build()).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
        }.getOrNull() ?: return@withContext null
        var text = decode(bytes)
        val mime = when {
            text.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("WEBVTT") -> MimeTypes.TEXT_VTT
            text.contains("[Script Info]") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        if (offsetMs != 0L && mime != MimeTypes.TEXT_SSA) text = shift(text, offsetMs)
        val dir = File(c.cacheDir, "subs").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() }
        val ext = when (mime) { MimeTypes.TEXT_VTT -> "vtt"; MimeTypes.TEXT_SSA -> "ass"; else -> "srt" }
        val f = File(dir, "${t.url.hashCode().toUInt()}_${offsetMs}.$ext")
        f.writeText(text, Charsets.UTF_8)
        Uri.fromFile(f) to mime
    }

    /** Most subtitle files are UTF-8; older ones are Windows-1252 and show as junk if read as UTF-8. */
    private fun decode(b: ByteArray): String {
        val utf8 = String(b, Charsets.UTF_8)
        return if (utf8.count { it == '\uFFFD' } > 3) String(b, charset("windows-1252")) else utf8
    }

    private val stamp = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})([,.])(\\d{3})")
    private fun shift(text: String, offsetMs: Long): String = stamp.replace(text) { m ->
        val (h, mi, s, sep, ms) = m.destructured
        val t = (((h.toLong() * 60 + mi.toLong()) * 60 + s.toLong()) * 1000 + ms.toLong() + offsetMs).coerceAtLeast(0)
        String.format(Locale.US, "%02d:%02d:%02d%s%03d", t / 3600000, t / 60000 % 60, t / 1000 % 60, sep, t % 1000)
    }

    private val legacy = mapOf(
        "fre" to "fr", "ger" to "de", "dut" to "nl", "chi" to "zh", "cze" to "cs", "gre" to "el", "per" to "fa", "rum" to "ro",
        "slo" to "sk", "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "geo" to "ka", "ice" to "is", "mac" to "mk",
        "may" to "ms", "wel" to "cy", "pob" to "pt", "pb" to "pt", "scc" to "sr", "ze" to "zh", "zht" to "zh", "zhe" to "zh",
    )
    private val threeToTwo: Map<String, String> by lazy {
        Locale.getISOLanguages().associateBy { runCatching { Locale(it).isO3Language }.getOrDefault(it) }
    }

    fun toTwoLetter(lang: String): String {
        val l = lang.lowercase().trim()
        legacy[l]?.let { return it }
        if (l.length == 2) return l
        if (l.length == 3) return threeToTwo[l] ?: l
        // Full names ("English")
        return Locale.getAvailableLocales().firstOrNull { it.getDisplayLanguage(Locale.ENGLISH).equals(lang, true) }?.language ?: l
    }

    fun languageName(lang: String): String {
        if (lang.equals("pob", true) || lang.equals("pb", true)) return "Portuguese (Brazil)"
        val two = toTwoLetter(lang)
        return Locale(two).getDisplayLanguage(Locale.ENGLISH).ifBlank { lang }.replaceFirstChar { it.uppercase() }
    }
}
