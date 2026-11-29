package com.dekstream.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The active playlist: channels, movies, series and the TV guide. */
object Catalog {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var provider: Provider? = null; private set
    private var loadedFor: Source? = null

    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var liveCats by mutableStateOf<List<Category>>(emptyList()); private set
    var channels by mutableStateOf<List<Channel>>(emptyList()); private set
    var vodCats by mutableStateOf<List<Category>>(emptyList()); private set
    var seriesCats by mutableStateOf<List<Category>>(emptyList()); private set
    private var byId: Map<Int, Channel> = emptyMap()
    private var byCat: Map<String, List<Channel>> = emptyMap()

    var guide by mutableStateOf<Map<String, List<Program>>>(emptyMap()); private set
    var guideLoading by mutableStateOf(false); private set
    var guideUpdated by mutableStateOf(0L); private set
    private val short = mutableStateMapOf<Int, List<Program>>()
    private val shortAsked = HashMap<Int, Long>()

    private var vodsCache: List<Vod>? = null
    private var seriesCache: List<Series>? = null
    private val lock = Mutex()

    fun ensure(src: Source?, force: Boolean = false) {
        if (src == null) { clear(); return }
        if (!force && src == loadedFor && channels.isNotEmpty()) return
        loadedFor = src
        val p = makeProvider(src); provider = p
        clear(keepProvider = true)
        loading = true; error = null
        scope.launch {
            try {
                if (p is XtreamProvider) p.login()
                val cats = async { p.liveCategories() }
                val chans = async { p.channels() }
                val vc = async { runCatching { p.vodCategories() }.getOrDefault(emptyList()) }
                val sc = async { runCatching { p.seriesCategories() }.getOrDefault(emptyList()) }
                liveCats = cats.await()
                applyChannels(chans.await())
                vodCats = vc.await(); seriesCats = sc.await()
                loading = false
                loadGuide()
            } catch (e: Exception) {
                error = e.message ?: "Couldn't load the playlist"
                loading = false
            }
        }
    }

    private fun clear(keepProvider: Boolean = false) {
        if (!keepProvider) { provider = null; loadedFor = null }
        liveCats = emptyList(); applyChannels(emptyList()); vodCats = emptyList(); seriesCats = emptyList()
        guide = emptyMap(); short.clear(); shortAsked.clear(); vodsCache = null; seriesCache = null
    }

    private fun applyChannels(list: List<Channel>) {
        val distinct = list.distinctBy { it.streamId }
        channels = distinct
        byId = distinct.associateBy { it.streamId }
        byCat = distinct.groupBy { it.categoryId }
        NetworkLogos.index(distinct)
    }

    fun channel(id: Int) = byId[id]
    fun channels(cat: String) = byCat[cat] ?: emptyList()

    suspend fun allVods(): List<Vod> = lock.withLock {
        vodsCache ?: (runCatching { provider?.vods() }.getOrNull() ?: emptyList()).distinctBy { it.streamId }.also { vodsCache = it }
    }
    suspend fun allSeries(): List<Series> = lock.withLock {
        seriesCache ?: (runCatching { provider?.series() }.getOrNull() ?: emptyList()).distinctBy { it.seriesId }.also { seriesCache = it }
    }

    // ---- Guide ----

    fun loadGuide() {
        val p = provider ?: return
        val url = p.guideUrl ?: return
        if (guideLoading) return
        guideLoading = true
        scope.launch {
            val want = channels.mapNotNull { it.epgId?.lowercase() }.toSet()
            val result = runCatching {
                val f = Net.download(url)
                withContext(Dispatchers.Default) { GuideParser.parse(f, want).also { f.delete() } }
            }.getOrNull()
            if (!result.isNullOrEmpty() || guide.isEmpty()) guide = result ?: emptyMap()
            guideUpdated = System.currentTimeMillis()
            guideLoading = false
        }
    }

    fun refreshGuideIfStale() {
        if (guideUpdated > 0 && System.currentTimeMillis() - guideUpdated < 4 * 3600_000L) return
        loadGuide()
    }

    fun programs(c: Channel): List<Program> {
        val g = c.epgId?.let { guide[it.lowercase()] } ?: emptyList()
        return g.ifEmpty { short[c.streamId] ?: emptyList() }
    }
    fun now(c: Channel) = programs(c).firstOrNull { it.isNow }
    fun next(c: Channel): Program? { val n = System.currentTimeMillis(); return programs(c).firstOrNull { it.start > n } }
    val guideCoverage: Int get() = channels.count { now(it) != null }

    /** Asks the provider for one channel's upcoming shows when the full guide has nothing for it. */
    suspend fun ensureShort(c: Channel) {
        val g = c.epgId?.let { guide[it.lowercase()] } ?: emptyList()
        if (g.any { it.end > System.currentTimeMillis() }) return
        val asked = shortAsked[c.streamId]
        val wait = if (short[c.streamId].isNullOrEmpty()) 600_000L else 1_800_000L
        if (asked != null && System.currentTimeMillis() - asked < wait) return
        val p = provider ?: return
        shortAsked[c.streamId] = System.currentTimeMillis()
        val list = p.shortGuide(c)
        if (list.isNotEmpty()) short[c.streamId] = list
    }

    // ---- Requests ----

    fun liveRequest(c: Channel) = PlayRequest(provider?.liveUrl(c) ?: "", cleanTitle(c.name), now(c)?.title, true, c)
    fun vodRequest(v: Vod, from: Long? = null): PlayRequest {
        val key = "vod:${v.streamId}"
        return PlayRequest(provider?.vodUrl(v) ?: "", cleanTitle(v.name), "Movie", false, null, key, v.poster, from ?: Store.resume[key]?.position ?: 0)
    }
    fun episodeRequest(e: Episode, show: Series, from: Long? = null): PlayRequest {
        val key = "ep:${e.id}"
        return PlayRequest(provider?.episodeUrl(e) ?: "", "${cleanTitle(show.name)} · S${e.season} E${e.number}", e.title, false, null, key,
            e.image ?: show.cover, from ?: Store.resume[key]?.position ?: 0)
    }
}
