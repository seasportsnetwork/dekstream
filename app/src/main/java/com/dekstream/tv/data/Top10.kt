package com.dekstream.tv.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Top 10" rows built only from what's in the playlist: takes what's popular right now (TMDB trending
 * this week with a key, otherwise Cinemeta's popular list) and keeps the titles the playlist has, in order.
 */
object Top10 {
    data class Result<T>(val items: List<T>, val thisWeek: Boolean)

    private val prefix = Regex("""^\s*(?:[\[(|]?[A-Z0-9]{2,4}[\])|]?\s*[-:|]\s+)+""")
    private val yearRx = Regex("""[(\[]\s*((?:19|20)\d\d)\s*[)\]]|\s[-–]\s*((?:19|20)\d\d)\s*$|\s((?:19|20)\d\d)\s*$""")
    private val junk = Regex("""\b(4k|uhd|fhd|hd|sd|hdr|hevc|x265|1080p|720p|2160p|multi|multisub|sub|subs|dub|dubbed|vostfr|imax|extended|remastered)\b""", RegexOption.IGNORE_CASE)

    /** (match key, year) for a title as playlists write it ("EN - The Batman (2022) 4K" → "the batman", 2022). */
    fun key(raw: String): Pair<String, String?> {
        var s = raw.replace(prefix, "").replace(junk, " ").trim()
        val m = yearRx.find(s)
        val year = m?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        if (m != null) s = s.removeRange(m.range)
        s = s.lowercase().replace("&", " and ")
            .replace(Regex("[^a-z0-9]+"), " ").trim().replace(Regex("\\s+"), " ")
        return s to year
    }

    /** A playlist title cleaned for display: "4K: The Odyssey (2026) FHD" → "The Odyssey". */
    fun displayName(raw: String): String {
        val s = raw.replace(prefix, "").replace(Regex("""\s*[(\[]\s*(?:19|20)\d\d\s*[)\]]"""), "")
            .replace(Regex("""\s*\b(4K|UHD|FHD|HD|SD|HDR|1080p|720p|2160p)\b\s*$""", RegexOption.IGNORE_CASE), "").trim()
        return s.ifBlank { raw.trim() }
    }

    fun <T> match(popular: List<Pair<String, String?>>, all: List<T>, limit: Int, name: (T) -> String, hasArt: (T) -> Boolean): List<T> =
        pick(popular, all, name, hasArt, limit)

    private fun <T> pick(popular: List<Pair<String, String?>>, all: List<T>, name: (T) -> String, hasArt: (T) -> Boolean, limit: Int = 10): List<T> {
        val index = HashMap<String, MutableList<Pair<T, String?>>>()
        all.forEach { v -> val (k, y) = key(name(v)); if (k.length >= 2) index.getOrPut(k) { ArrayList() } += v to y }
        val out = ArrayList<T>()
        val used = HashSet<String>()
        for ((title, year) in popular) {
            val k = key(title).first
            if (k in used) continue
            val cands = index[k] ?: continue
            // Same year when both are known (so a remake doesn't stand in for the new film); otherwise any.
            val sameYear = cands.filter { (_, y) -> year == null || y == null || kotlin.math.abs((y.toIntOrNull() ?: 0) - (year.toIntOrNull() ?: 0)) <= 1 }
            val best = sameYear.sortedByDescending { if (hasArt(it.first)) 1 else 0 }.firstOrNull()?.first ?: continue
            out += best; used += k
            if (out.size == limit) break
        }
        return out
    }

    suspend fun movies(c: Context, repo: Repo): Result<Vod> = withContext(Dispatchers.Default) {
        val (week, popular) = Stremio.popularTitles(c, "movie")
        Result(pick(popular, repo.allVods(), { it.name }, { it.poster != null }), week).also { saveMovies(c, repo.source.id, it) }
    }

    suspend fun series(c: Context, repo: Repo): Result<Series> = withContext(Dispatchers.Default) {
        val (week, popular) = Stremio.popularTitles(c, "series")
        Result(pick(popular, repo.allSeries(), { it.name }, { it.cover != null }), week).also { saveSeries(c, repo.source.id, it) }
    }

    // The last Top 10 is kept on the device so Home shows it the moment it opens; it's refreshed in the background.
    private fun prefs(c: Context) = c.getSharedPreferences("top10", Context.MODE_PRIVATE)
    private fun org.json.JSONObject.s(k: String) = if (isNull(k)) null else optString(k)

    private fun saveMovies(c: Context, src: String, r: Result<Vod>) {
        if (r.items.isEmpty()) return
        val a = org.json.JSONArray()
        r.items.forEach { v -> a.put(org.json.JSONObject().put("id", v.streamId).put("n", v.name).put("p", v.poster).put("c", v.categoryId)
            .put("e", v.ext).put("r", v.rating).put("u", v.url)) }
        prefs(c).edit().putString("m:$src", org.json.JSONObject().put("w", r.thisWeek).put("i", a).toString()).apply()
    }

    private fun saveSeries(c: Context, src: String, r: Result<Series>) {
        if (r.items.isEmpty()) return
        val a = org.json.JSONArray()
        r.items.forEach { v -> a.put(org.json.JSONObject().put("id", v.seriesId).put("n", v.name).put("p", v.cover).put("c", v.categoryId)
            .put("pl", v.plot).put("r", v.rating).put("g", v.genre).put("d", v.releaseDate).put("b", v.backdrop)) }
        prefs(c).edit().putString("s:$src", org.json.JSONObject().put("w", r.thisWeek).put("i", a).toString()).apply()
    }

    fun savedMovies(c: Context, src: String): Result<Vod>? = runCatching {
        val o = org.json.JSONObject(prefs(c).getString("m:$src", null) ?: return null)
        val a = o.getJSONArray("i")
        Result((0 until a.length()).map { a.getJSONObject(it) }.map { j ->
            Vod(j.getInt("id"), j.getString("n"), j.s("p"), j.optString("c"), j.optString("e"), j.s("r"), j.s("u"))
        }, o.optBoolean("w"))
    }.getOrNull()

    fun savedSeries(c: Context, src: String): Result<Series>? = runCatching {
        val o = org.json.JSONObject(prefs(c).getString("s:$src", null) ?: return null)
        val a = o.getJSONArray("i")
        Result((0 until a.length()).map { a.getJSONObject(it) }.map { j ->
            Series(j.getInt("id"), j.getString("n"), j.s("p"), j.optString("c"), j.s("pl"), j.s("r"), j.s("g"), j.s("d"), j.s("b"))
        }, o.optBoolean("w"))
    }.getOrNull()
}
