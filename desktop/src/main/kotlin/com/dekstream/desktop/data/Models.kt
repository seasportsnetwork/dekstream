package com.dekstream.desktop.data

import kotlinx.serialization.Serializable

@Serializable
data class Source(
    val id: String,
    val name: String,
    val type: String, // "xtream" or "m3u"
    val url: String,
    val username: String = "",
    val password: String = "",
    val epgUrl: String = "",
) {
    val base: String get() = url.trim().trimEnd('/')
    val isXtream: Boolean get() = type == "xtream"
}

data class Category(val id: String, val name: String)

data class Channel(
    val streamId: Int, val num: Int, val name: String, val icon: String?,
    val categoryId: String, val epgId: String?, val url: String? = null,
)

data class Vod(
    val streamId: Int, val name: String, val poster: String?, val categoryId: String,
    val ext: String, val rating: String?, val url: String? = null,
)

data class Series(
    val seriesId: Int, val name: String, val cover: String?, val categoryId: String,
    val plot: String?, val rating: String?, val genre: String?, val releaseDate: String?,
)

data class Episode(
    val id: String, val season: Int, val number: Int, val title: String, val ext: String,
    val image: String?, val plot: String?, val duration: String?, val url: String? = null,
)

data class VodInfo(
    val plot: String?, val genre: String?, val cast: String?, val director: String?, val releaseDate: String?,
    val duration: String?, val backdrop: String?, val rating: String?, val tmdbId: String?,
)

data class SeriesInfo(val plot: String?, val cast: String?, val backdrop: String?, val seasons: Map<Int, List<Episode>>)

data class Program(val start: Long, val end: Long, val title: String, val desc: String?) {
    val isNow: Boolean get() { val n = System.currentTimeMillis(); return start <= n && n < end }
    val progress: Float get() {
        val total = (end - start).toFloat()
        return if (total <= 0) 0f else ((System.currentTimeMillis() - start) / total).coerceIn(0f, 1f)
    }
}

@Serializable
data class SavedTitle(val kind: String, val id: Int, val name: String, val poster: String?, val addedAt: Long = System.currentTimeMillis()) {
    val key: String get() = "$kind:$id"
}

@Serializable
data class ResumePoint(
    val key: String, val title: String, val subtitle: String? = null, val poster: String? = null, val url: String,
    val position: Long, val duration: Long, val updatedAt: Long,
) {
    val fraction: Float get() = if (duration <= 0) 0f else (position.toFloat() / duration).coerceIn(0f, 1f)
}

data class PlayRequest(
    val url: String, val title: String, val subtitle: String? = null, val isLive: Boolean,
    val channel: Channel? = null, val resumeKey: String? = null, val poster: String? = null, val startAt: Long = 0,
)
