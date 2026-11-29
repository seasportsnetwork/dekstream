package com.dekstream.desktop.data

data class CastMember(val name: String, val character: String?, val photo: String?)
data class Review(val author: String, val rating: Double?, val content: String, val created: String?)
data class Trailer(val name: String, val youtubeId: String)
data class TitleExtras(
    val overview: String? = null, val backdrop: String? = null, val year: String? = null, val runtime: Int? = null, val rating: Double? = null,
    val genres: List<String> = emptyList(), val cast: List<CastMember> = emptyList(), val directors: List<String> = emptyList(),
    val reviews: List<Review> = emptyList(), val trailers: List<Trailer> = emptyList(),
)

/** TMDB (the user adds their own free key in Settings). Accepts the short API key or the long Read Access Token. */
object Tmdb {
    val key: String get() = Store.tmdbKey.trim()
    val hasKey get() = key.isNotEmpty()

    private suspend fun get(path: String, q: String = "", ttl: Long = 12 * 3600, k: String = key): kotlinx.serialization.json.JsonObject? {
        val bearer = k.startsWith("eyJ")
        var url = "https://api.themoviedb.org/3/$path?language=en-US"
        if (q.isNotEmpty()) url += "&$q"
        if (!bearer) url += "&api_key=${enc(k)}"
        return runCatching { Net.json(url, ttl, if (bearer) mapOf("Authorization" to "Bearer $k") else emptyMap()).obj() }.getOrNull()
    }

    suspend fun test(k: String): Boolean = get("configuration", ttl = 0, k = k.trim()) != null

    private suspend fun findId(tv: Boolean, tmdbId: String?, title: String, year: String?): Int? {
        tmdbId?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        var q = "query=${enc(title)}"
        year?.take(4)?.takeIf { it.isNotEmpty() }?.let { q += if (tv) "&first_air_date_year=$it" else "&year=$it" }
        return get("search/${if (tv) "tv" else "movie"}", q, 24 * 3600)?.a("results")?.firstOrNull()?.int("id")?.takeIf { it > 0 }
    }

    suspend fun extras(tv: Boolean, tmdbId: String?, title: String, year: String?): TitleExtras? {
        if (!hasKey) return null
        val id = findId(tv, tmdbId, title, year) ?: return null
        val credits = if (tv) "aggregate_credits" else "credits"
        val o = get("${if (tv) "tv" else "movie"}/$id", "append_to_response=$credits,reviews,videos", 24 * 3600) ?: return null
        val cr = o.o(credits)
        val crew = cr?.a("crew") ?: emptyList()
        val vids = (o.o("videos")?.a("results") ?: emptyList())
            .filter { it.str("site") == "YouTube" && it.str("type") in setOf("Trailer", "Teaser") && it.str("key") != null }
            .sortedWith(compareBy({ if (it.str("type") == "Trailer") 0 else 1 }, { if (it.str("official") == "true") 0 else 1 }))
        return TitleExtras(
            overview = o.str("overview"),
            backdrop = o.str("backdrop_path")?.let { "https://image.tmdb.org/t/p/w1280$it" },
            year = o.str(if (tv) "first_air_date" else "release_date")?.take(4),
            runtime = if (tv) o["episode_run_time"].arr().firstOrNull()?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() } else o.int("runtime").takeIf { it > 0 },
            rating = o.dbl("vote_average"),
            genres = o.a("genres").mapNotNull { it.str("name") },
            cast = (cr?.a("cast") ?: emptyList()).take(20).mapNotNull { p ->
                val n = p.str("name") ?: return@mapNotNull null
                CastMember(n, if (tv) p.a("roles").firstOrNull()?.str("character") else p.str("character"), p.str("profile_path")?.let { "https://image.tmdb.org/t/p/w185$it" })
            },
            directors = if (tv) o.a("created_by").mapNotNull { it.str("name") } else crew.filter { it.str("job") == "Director" }.mapNotNull { it.str("name") }.distinct(),
            reviews = (o.o("reviews")?.a("results") ?: emptyList()).take(10).mapNotNull { r ->
                val c = r.str("content") ?: return@mapNotNull null
                Review(r.str("author") ?: "Viewer", r.o("author_details")?.dbl("rating"),
                    c.replace(Regex("[*_#>]+"), "").replace(Regex("\\s+"), " ").trim(), r.str("created_at")?.take(10))
            },
            trailers = vids.mapNotNull { v -> v.str("key")?.let { Trailer(v.str("name") ?: "Trailer", it) } }.distinctBy { it.youtubeId }.take(6),
        )
    }

    /** Trending this week (with a key), otherwise Cinemeta's popular list, as (title, year). */
    suspend fun popular(tv: Boolean): List<Pair<String, Int?>> {
        val out = ArrayList<Pair<String, Int?>>()
        if (hasKey) {
            for (page in 1..3) {
                get("trending/${if (tv) "tv" else "movie"}/week", "page=$page", 6 * 3600)?.a("results")?.forEach { m ->
                    out += (m.str(if (tv) "name" else "title") ?: "") to m.str(if (tv) "first_air_date" else "release_date")?.take(4)?.toIntOrNull()
                }
            }
            if (out.isNotEmpty()) return out
        }
        for (skip in listOf(0, 50, 100)) {
            val url = "https://v3-cinemeta.strem.io/catalog/${if (tv) "series" else "movie"}/top" + (if (skip > 0) "/skip=$skip" else "") + ".json"
            runCatching { Net.json(url, 6 * 3600).obj()?.a("metas") }.getOrNull()?.forEach { m ->
                out += (m.str("name") ?: "") to m.str("year")?.take(4)?.toIntOrNull()
            }
        }
        return out
    }
}
