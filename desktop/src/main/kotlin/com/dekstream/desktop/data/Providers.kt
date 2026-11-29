package com.dekstream.desktop.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.TimeZone
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants

/** Loads channels, movies and series from one playlist (Xtream API or an M3U link). */
interface Provider {
    suspend fun liveCategories(): List<Category>
    suspend fun channels(): List<Channel>
    suspend fun vodCategories(): List<Category>
    suspend fun vods(): List<Vod>
    suspend fun seriesCategories(): List<Category>
    suspend fun series(): List<Series>
    suspend fun vodInfo(v: Vod): VodInfo?
    suspend fun seriesInfo(s: Series): SeriesInfo
    fun liveUrl(c: Channel): String
    fun vodUrl(v: Vod): String
    fun episodeUrl(e: Episode): String
    val guideUrl: String?
    suspend fun shortGuide(c: Channel): List<Program> = emptyList()
}

fun makeProvider(s: Source): Provider = if (s.isXtream) XtreamProvider(s) else M3UProvider(s)

class XtreamProvider(private val src: Source) : Provider {
    private suspend fun api(action: String?, params: Map<String, String> = emptyMap()) =
        Net.json(buildString {
            append("${src.base}/player_api.php?username=${enc(src.username)}&password=${enc(src.password)}")
            if (action != null) append("&action=$action")
            params.forEach { (k, v) -> append("&$k=${enc(v)}") }
        })

    suspend fun login() {
        val auth = api(null).obj()?.o("user_info")?.int("auth") ?: 0
        if (auth != 1) throw NetError("The server didn't accept that username and password")
    }

    private suspend fun cats(action: String) = api(action).arr().mapNotNull { e ->
        val o = e.obj() ?: return@mapNotNull null
        o.str("category_id")?.let { Category(it, o.str("category_name") ?: "Other") }
    }

    override suspend fun liveCategories() = cats("get_live_categories")
    override suspend fun vodCategories() = cats("get_vod_categories")
    override suspend fun seriesCategories() = cats("get_series_categories")

    override suspend fun channels() = api("get_live_streams").arr().mapNotNull { e ->
        val o = e.obj() ?: return@mapNotNull null
        val id = o.int("stream_id", -1); if (id < 0) return@mapNotNull null
        Channel(id, o.int("num"), o.str("name") ?: "Channel $id", o.str("stream_icon"), o.str("category_id") ?: "", o.str("epg_channel_id"))
    }

    override suspend fun vods() = api("get_vod_streams").arr().mapNotNull { e ->
        val o = e.obj() ?: return@mapNotNull null
        val id = o.int("stream_id", -1); if (id < 0) return@mapNotNull null
        Vod(id, o.str("name") ?: "Movie", o.str("stream_icon"), o.str("category_id") ?: "", o.str("container_extension") ?: "mp4", o.str("rating"))
    }

    override suspend fun series() = api("get_series").arr().mapNotNull { e ->
        val o = e.obj() ?: return@mapNotNull null
        val id = o.int("series_id", -1); if (id < 0) return@mapNotNull null
        Series(id, o.str("name") ?: "Series", o.str("cover"), o.str("category_id") ?: "", o.str("plot"), o.str("rating"), o.str("genre"),
            o.str("releaseDate") ?: o.str("release_date"))
    }

    override suspend fun vodInfo(v: Vod): VodInfo? {
        val i = api("get_vod_info", mapOf("vod_id" to "${v.streamId}")).obj()?.o("info") ?: return null
        val bd = i["backdrop_path"].arr().firstOrNull()?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
        return VodInfo(i.str("plot") ?: i.str("description"), i.str("genre"), i.str("cast") ?: i.str("actors"), i.str("director"),
            i.str("releasedate") ?: i.str("release_date"), i.str("duration"), bd.nilIfBlank() ?: i.str("movie_image"), i.str("rating"), i.str("tmdb_id"))
    }

    override suspend fun seriesInfo(s: Series): SeriesInfo {
        val o = api("get_series_info", mapOf("series_id" to "${s.seriesId}")).obj() ?: return SeriesInfo(null, null, null, emptyMap())
        val i = o.o("info")
        val seasons = mutableMapOf<Int, List<Episode>>()
        fun ep(e: kotlinx.serialization.json.JsonObject, n: Int): Episode? {
            val id = e.str("id") ?: return null
            val info = e.o("info")
            return Episode(id, n, e.int("episode_num"), e.str("title") ?: "Episode", e.str("container_extension") ?: "mp4",
                info?.str("movie_image"), info?.str("plot"), info?.str("duration"))
        }
        when (val eps = o["episodes"]) {
            is kotlinx.serialization.json.JsonObject -> eps.forEach { (k, v) ->
                val n = k.toIntOrNull() ?: 0
                seasons[n] = v.arr().mapNotNull { it.obj()?.let { e -> ep(e, n) } }.sortedBy { it.number }
            }
            is kotlinx.serialization.json.JsonArray -> eps.forEachIndexed { idx, list ->
                seasons[idx + 1] = list.arr().mapNotNull { it.obj()?.let { e -> ep(e, idx + 1) } }
            }
            else -> {}
        }
        val bd = i?.get("backdrop_path").arr().firstOrNull()?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
        return SeriesInfo(i?.str("plot"), i?.str("cast"), bd.nilIfBlank() ?: i?.str("cover"), seasons)
    }

    // VLC plays MPEG-TS directly; it's the most reliable live format from Xtream panels.
    override fun liveUrl(c: Channel) = "${src.base}/live/${src.username}/${src.password}/${c.streamId}.ts"
    override fun vodUrl(v: Vod) = "${src.base}/movie/${src.username}/${src.password}/${v.streamId}.${v.ext}"
    override fun episodeUrl(e: Episode) = "${src.base}/series/${src.username}/${src.password}/${e.id}.${e.ext}"
    override val guideUrl: String get() = src.epgUrl.nilIfBlank() ?: "${src.base}/xmltv.php?username=${enc(src.username)}&password=${enc(src.password)}"

    override suspend fun shortGuide(c: Channel): List<Program> {
        val list = runCatching { api("get_short_epg", mapOf("stream_id" to "${c.streamId}", "limit" to "12")).obj()?.a("epg_listings") }.getOrNull()
            ?: return emptyList()
        fun text(v: String?): String? {
            if (v.isNullOrEmpty()) return null
            return runCatching { String(Base64.getDecoder().decode(v), Charsets.UTF_8) }.getOrElse { v }
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return list.mapNotNull { e ->
            val s = e.str("start_timestamp")?.toLongOrNull()?.times(1000) ?: e.str("start")?.let { runCatching { fmt.parse(it).time }.getOrNull() }
            val t = e.str("stop_timestamp")?.toLongOrNull()?.times(1000) ?: e.str("end")?.let { runCatching { fmt.parse(it).time }.getOrNull() }
            val title = text(e.str("title"))?.trim()
            if (s == null || t == null || t <= s || title.isNullOrEmpty()) null else Program(s, t, title, text(e.str("description")).nilIfBlank())
        }.sortedBy { it.start }
    }
}

/** M3U playlist: live channels, plus movies/series when the playlist groups them that way. */
class M3UProvider(private val src: Source) : Provider {
    private class Parsed(
        val cats: List<Category>, val chans: List<Channel>, val vodCats: List<Category>, val vods: List<Vod>,
        val serCats: List<Category>, val series: List<Series>, val eps: Map<Int, List<Episode>>, val epg: String?,
    )
    private var parsed: Parsed? = null

    private suspend fun load(): Parsed {
        parsed?.let { return it }
        val file = Net.download(src.url)
        val p = withContext(Dispatchers.Default) { parse(file).also { file.delete() } }
        parsed = p
        return p
    }

    private fun attr(line: String, key: String): String? {
        val i = line.indexOf("$key=\""); if (i < 0) return null
        val start = i + key.length + 2
        val end = line.indexOf('"', start); if (end < 0) return null
        return line.substring(start, end).nilIfBlank()
    }

    private fun parse(f: File): Parsed {
        val cats = LinkedHashMap<String, Category>(); val vodCats = LinkedHashMap<String, Category>(); val serCats = LinkedHashMap<String, Category>()
        val chans = ArrayList<Channel>(); val vods = ArrayList<Vod>(); val seriesMap = LinkedHashMap<Int, Series>(); val eps = HashMap<Int, MutableList<Episode>>()
        var epg: String? = null
        var pending: Array<String?>? = null
        var num = 0
        val rx = Regex("[Ss](\\d{1,2})\\s*[Ee](\\d{1,3})")
        f.bufferedReader().useLines { lines ->
            for (raw in lines) {
                val line = raw.trim()
                when {
                    line.startsWith("#EXTM3U") -> epg = attr(line, "url-tvg") ?: attr(line, "x-tvg-url")
                    line.startsWith("#EXTINF") -> {
                        val name = line.substringAfter(',', "Channel").trim()
                        pending = arrayOf(name, attr(line, "tvg-logo"), attr(line, "group-title") ?: "Other", attr(line, "tvg-id"))
                    }
                    line.isNotEmpty() && !line.startsWith("#") && pending != null -> {
                        val p = pending!!; pending = null
                        val name = p[0]!!; val logo = p[1]; val group = p[2]!!; val tvg = p[3]
                        val id = stableId(line)
                        val lower = line.lowercase()
                        val ext = line.substringAfterLast('.', "mp4").substringBefore('?').take(5)
                        when {
                            "/movie/" in lower -> {
                                val c = vodCats.getOrPut(group) { Category("c${stableId(group)}", group) }
                                vods += Vod(id, name, logo, c.id, ext, null, line)
                            }
                            "/series/" in lower -> {
                                val c = serCats.getOrPut(group) { Category("c${stableId(group)}", group) }
                                var show = name; var season = 1; var number = 1
                                rx.find(name)?.let { m ->
                                    show = name.substring(0, m.range.first).trim(' ', '-', '|')
                                    season = m.groupValues[1].toInt(); number = m.groupValues[2].toInt()
                                }
                                val sid = stableId(show.lowercase() + "|" + group)
                                seriesMap.getOrPut(sid) { Series(sid, show, logo, c.id, null, null, null, null) }
                                eps.getOrPut(sid) { mutableListOf() } += Episode(line, season, number, name, ext, logo, null, null, line)
                            }
                            else -> {
                                val c = cats.getOrPut(group) { Category("c${stableId(group)}", group) }
                                num++
                                chans += Channel(id, num, name, logo, c.id, tvg, line)
                            }
                        }
                    }
                }
            }
        }
        return Parsed(cats.values.toList(), chans, vodCats.values.toList(), vods, serCats.values.toList(), seriesMap.values.toList(),
            eps.mapValues { (_, v) -> v.sortedWith(compareBy({ it.season }, { it.number })) }, epg)
    }

    override suspend fun liveCategories() = load().cats
    override suspend fun channels() = load().chans
    override suspend fun vodCategories() = load().vodCats
    override suspend fun vods() = load().vods
    override suspend fun seriesCategories() = load().serCats
    override suspend fun series() = load().series
    override suspend fun vodInfo(v: Vod): VodInfo? = null
    override suspend fun seriesInfo(s: Series): SeriesInfo = SeriesInfo(s.plot, null, null, (load().eps[s.seriesId] ?: emptyList()).groupBy { it.season })
    override fun liveUrl(c: Channel) = c.url ?: ""
    override fun vodUrl(v: Vod) = v.url ?: ""
    override fun episodeUrl(e: Episode) = e.url ?: e.id
    override val guideUrl: String? get() = src.epgUrl.nilIfBlank() ?: parsed?.epg
}

/** Streams the provider's XMLTV guide from a file, keeping only programmes from 3 hours ago to 24 hours ahead. */
object GuideParser {
    private val fmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
    private val fmtNoZone = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    private fun date(s: String): Long? {
        val t = s.trim()
        return runCatching { fmt.parse(t).time }.getOrNull() ?: runCatching { fmtNoZone.parse(t.take(14)).time }.getOrNull()
    }

    fun parse(file: File, want: Set<String>): Map<String, List<Program>> {
        val from = System.currentTimeMillis() - 3 * 3600_000L
        val to = System.currentTimeMillis() + 24 * 3600_000L
        val out = HashMap<String, MutableList<Program>>()
        val f = XMLInputFactory.newInstance().apply {
            setProperty(XMLInputFactory.SUPPORT_DTD, false)
            setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
        }
        file.inputStream().buffered().use { input ->
            val r = f.createXMLStreamReader(input)
            var ch: String? = null; var start = 0L; var end = 0L
            var field = ""; val title = StringBuilder(); val desc = StringBuilder()
            while (r.hasNext()) {
                when (r.next()) {
                    XMLStreamConstants.START_ELEMENT -> when (r.localName) {
                        "programme" -> {
                            val c = r.getAttributeValue(null, "channel")?.lowercase()
                            val s = r.getAttributeValue(null, "start")?.let(::date)
                            val e = r.getAttributeValue(null, "stop")?.let(::date)
                            ch = if (c != null && (want.isEmpty() || c in want) && s != null && e != null && e > from && s < to) c else null
                            if (ch != null) { start = s!!; end = e!!; title.setLength(0); desc.setLength(0) }
                        }
                        "title", "desc" -> if (ch != null) field = r.localName
                    }
                    XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA -> if (ch != null) {
                        if (field == "title") title.append(r.text) else if (field == "desc") desc.append(r.text)
                    }
                    XMLStreamConstants.END_ELEMENT -> when (r.localName) {
                        "title", "desc" -> field = ""
                        "programme" -> ch?.let { c ->
                            out.getOrPut(c) { mutableListOf() } += Program(start, end, title.toString().trim(), desc.toString().nilIfBlank())
                            ch = null
                        }
                    }
                }
            }
            r.close()
        }
        return out.mapValues { (_, v) -> v.sortedBy { it.start } }
    }
}
