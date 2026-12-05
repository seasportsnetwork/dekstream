package com.dekstream.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dekstream.desktop.data.Catalog
import com.dekstream.desktop.data.Game
import com.dekstream.desktop.data.League
import com.dekstream.desktop.data.PlayRequest
import com.dekstream.desktop.data.SavedTitle
import com.dekstream.desktop.data.Series
import com.dekstream.desktop.data.Sports
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.data.Tmdb
import com.dekstream.desktop.data.Vod
import com.dekstream.desktop.data.Top10Cache
import com.dekstream.desktop.data.cleanTitle
import com.dekstream.desktop.data.matchPopular
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.hoverable

val H_PAD = 28.dp

sealed class Featured {
    abstract val rank: Int
    data class M(val v: Vod, override val rank: Int) : Featured()
    data class S(val s: Series, override val rank: Int) : Featured()
    val title get() = cleanTitle(if (this is M) v.name else (this as S).s.name)
    val poster get() = if (this is M) v.poster else (this as S).s.cover
    val saved get() = if (this is M) SavedTitle("movie", v.streamId, v.name, v.poster) else (this as S).let { SavedTitle("series", it.s.seriesId, it.s.name, it.s.cover) }
}

fun leaguesChosen(): List<League> = (Store.leagues ?: League.all.map { it.key }).mapNotNull { League.byKey(it) }

@Composable
fun HomeScreen() {
    val active = Store.active
    if (active == null) { Welcome(); return }
    // The last Top 10 shows straight away; the fresh one replaces it when ready.
    val saved = remember(active.id) { Top10Cache.load(active.id) }
    var topMovies by remember(active.id) { mutableStateOf(saved?.first ?: emptyList()) }
    var topSeries by remember(active.id) { mutableStateOf(saved?.second ?: emptyList()) }
    var games by remember { mutableStateOf<List<Game>>(emptyList()) }
    var upcoming by remember { mutableStateOf<Map<String, List<Game>>>(emptyMap()) }
    var loadingTop by remember { mutableStateOf(false) }
    LaunchedEffect(Catalog.channels.size, Store.tmdbKey) {
        if (Catalog.channels.isEmpty()) return@LaunchedEffect
        loadingTop = true
        try { coroutineScope {
            val pm = async { Tmdb.popular(false) }; val ps = async { Tmdb.popular(true) }
            val vods = Catalog.allVods(); val ser = Catalog.allSeries()
            val m = matchPopular(pm.await(), vods, 10, { it.name }, { it.poster != null })
            val s = matchPopular(ps.await(), ser, 10, { it.name }, { it.cover != null })
            if (m.isNotEmpty()) topMovies = m
            if (s.isNotEmpty()) topSeries = s
            Top10Cache.save(active.id, topMovies, topSeries)
        } } finally { loadingTop = false }
    }
    LaunchedEffect(Store.leagues) {
        while (true) {
            val ls = leaguesChosen()
            val g = Sports.today(ls); games = g
            val have = g.map { it.league.key }.toSet()
            upcoming = coroutineScope { ls.filter { it.key !in have }.map { l -> async { l.key to Sports.next(l) } }.map { it.await() }.toMap() }
            delay(if (g.any { it.isLive }) 45_000 else 300_000)
        }
    }
    val featured = remember(topMovies, topSeries) {
        val s = topSeries.take(4).mapIndexed { i, x -> Featured.S(x, i + 1) }
        val m = topMovies.take(4).mapIndexed { i, x -> Featured.M(x, i + 1) }
        (0 until maxOf(s.size, m.size)).flatMap { k -> listOfNotNull(s.getOrNull(k), m.getOrNull(k)) }
    }
    val favs = Store.favorites.mapNotNull { Catalog.channel(it) }
    val recents = Store.recents.mapNotNull { Catalog.channel(it) }.take(8)
    val resume = Store.resume.values.sortedByDescending { it.updatedAt }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 26.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(34.dp)) {
        item { Greeting(games.count { it.isLive }) }
        if (featured.isNotEmpty()) item { FeaturedHero(featured) }
        if (Catalog.loading) item { Text("Loading your playlist…", color = DS.Dim, modifier = Modifier.padding(horizontal = H_PAD)) }
        Catalog.error?.let { e -> item { Text(e, color = DS.Live, modifier = Modifier.padding(horizontal = H_PAD)) } }
        if (resume.isNotEmpty() || recents.isNotEmpty()) item {
            Column {
                SectionHeader("Continue watching", modifier = Modifier.padding(horizontal = H_PAD))
                Spacer(Modifier.height(12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = H_PAD), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(recents.take(3), key = { "rc" + it.streamId }) { c -> ChannelCard(c, 300.dp) { Nav.play(Catalog.liveRequest(c)) } }
                    items(resume, key = { "rs" + it.key }) { p ->
                        ResumeCard(p.title, p.poster, p.subtitle, p.fraction) {
                            Nav.play(PlayRequest(p.url, p.title, p.subtitle, false, null, p.key, p.poster, p.position))
                        }
                    }
                    items(recents.drop(3), key = { "rd" + it.streamId }) { c -> ChannelCard(c, 300.dp) { Nav.play(Catalog.liveRequest(c)) } }
                }
            }
        }
        if (favs.isNotEmpty()) item {
            Column {
                SectionHeader("On now", "Your channels", "All channels", { Nav.go(Tab.Live) }, Modifier.padding(horizontal = H_PAD))
                Spacer(Modifier.height(12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = H_PAD), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(favs, key = { "f" + it.streamId }) { c -> ChannelCard(c, 280.dp) { Nav.play(Catalog.liveRequest(c)) } }
                }
            }
        }
        if (favs.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = H_PAD), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader("Now & next", "On your channels", "Guide", { Nav.go(Tab.Live) })
                Spacer(Modifier.height(2.dp))
                favs.take(5).forEach { c -> NowNextStrip(c, { Nav.play(Catalog.liveRequest(c)) }) }
            }
        }
        item { ScoresCard(games, upcoming) }
        if (topSeries.size >= 3) item { Top10Row("Top 10 series", topSeries.map { cleanTitle(it.name) to it.cover }) { i -> Nav.push(Route.SeriesDetail(topSeries[i])) } }
        if (topMovies.size >= 3) item { Top10Row("Top 10 movies", topMovies.map { cleanTitle(it.name) to it.poster }) { i -> Nav.push(Route.MovieDetail(topMovies[i])) } }
        if (Store.library.isNotEmpty()) item {
            Column {
                SectionHeader("My Library", null, "See all", { Nav.go(Tab.Library) }, Modifier.padding(horizontal = H_PAD))
                Spacer(Modifier.height(12.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = H_PAD), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(Store.library.toList(), key = { it.key }) { t -> PosterCard(t.name, t.poster, 150.dp) { openSaved(t) } }
                }
            }
        }
    }
    // What's loading right now (guide, channels, movies); fades out when done.
    val busy = buildList {
        if (Catalog.loading) add("Loading channels")
        if (Catalog.guideLoading) add("Updating guide")
        if (loadingTop) add("Loading movies")
    }
    BusyPill(busy, Modifier.align(Alignment.BottomEnd).padding(bottom = 20.dp, end = 24.dp))
    }
}

suspend fun findVod(id: Int) = Catalog.allVods().firstOrNull { it.streamId == id }
suspend fun findSeries(id: Int) = Catalog.allSeries().firstOrNull { it.seriesId == id }

val uiScope = kotlinx.coroutines.MainScope()

fun openSaved(t: SavedTitle) {
    uiScope.launch {
        if (t.kind == "movie") findVod(t.id)?.let { Nav.push(Route.MovieDetail(it)) } else findSeries(t.id)?.let { Nav.push(Route.SeriesDetail(it)) }
    }
}

@Composable
private fun Greeting(live: Int) {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val part = when { h < 5 -> "Late night"; h < 12 -> "Good morning"; h < 18 -> "Good afternoon"; else -> "Good evening" }
    Column(Modifier.padding(horizontal = H_PAD)) {
        Text(java.text.SimpleDateFormat("EEEE, MMMM d").format(java.util.Date()).uppercase() + (if (live > 0) "  ·  $live LIVE" else ""),
            color = if (live > 0) DS.Accent else DS.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(part, color = DS.Text, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** Wide featured panel: rank, title and buttons on the left; poster on the right. Arrows move between picks. */
@Composable
private fun FeaturedHero(items: List<Featured>) {
    var idx by remember { mutableIntStateOf(0) }
    val f = items[idx.coerceIn(0, items.size - 1)]
    LaunchedEffect(f.poster) { f.poster?.let { Ambient.image = it } }
    val shape = RoundedCornerShape(28.dp)
    val saved = Store.inLibrary(f.saved.kind, f.saved.id)
    Row(Modifier.padding(horizontal = H_PAD).fillMaxWidth().height(380.dp).glass(shape)) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(36.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.size(32.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFE50914)),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("TOP", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Black, lineHeight = 8.sp)
                    Text("10", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, lineHeight = 15.sp)
                }
                Text("   #${f.rank} in ${if (f is Featured.M) "Movies" else "Series"} today", color = DS.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Text(f.title, color = DS.Text, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 16.dp))
            val meta = when (f) {
                is Featured.M -> f.v.rating?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "★ %.1f".format(it) }
                is Featured.S -> listOfNotNull(f.s.releaseDate?.take(4), f.s.genre?.split(',', '/')?.firstOrNull()?.trim()).joinToString("  ·  ").ifBlank { null }
            }
            meta?.let { Text(it, color = DS.Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp)) }
            (f as? Featured.S)?.s?.plot?.let { Text(it, color = DS.Text.copy(alpha = 0.8f), fontSize = 14.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)) }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionButton(if (f is Featured.M) "Play" else "Episodes", if (f is Featured.M) Icons.Default.PlayArrow else Icons.AutoMirrored.Filled.List, primary = true) {
                    when (f) { is Featured.M -> Nav.play(Catalog.vodRequest(f.v)); is Featured.S -> Nav.push(Route.SeriesDetail(f.s)) }
                }
                ActionButton("My Library", if (saved) Icons.Default.Check else Icons.Default.Add) { Store.toggleLibrary(f.saved) }
                ActionButton("Details", Icons.Default.Info) {
                    when (f) { is Featured.M -> Nav.push(Route.MovieDetail(f.v)); is Featured.S -> Nav.push(Route.SeriesDetail(f.s)) }
                }
                Spacer(Modifier.weight(1f))
                if (items.size > 1) {
                    RoundIcon(Icons.AutoMirrored.Filled.KeyboardArrowLeft) { idx = (idx - 1 + items.size) % items.size }
                    Text("${idx + 1} / ${items.size}", color = DS.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    RoundIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight) { idx = (idx + 1) % items.size }
                }
            }
        }
        Box(Modifier.fillMaxHeight().aspectRatio(2f / 3f)) {
            Img(f.poster, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0x66000000), Color.Transparent), endX = 160f)))
        }
    }
}

@Composable
fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, size: androidx.compose.ui.unit.Dp = 42.dp, tint: Color = DS.Text, onClick: () -> Unit) {
    val (src, hovered) = rememberHover()
    Box(Modifier.size(size).clip(RoundedCornerShape(50)).background(if (hovered) DS.PanelStrong else DS.Panel).border(1.dp, DS.Edge, RoundedCornerShape(50))
        .hoverable(src).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun ResumeCard(title: String, image: String?, sub: String?, f: Float, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.width(300.dp).hoverLift().clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).border(1.dp, DS.Edge, shape)) {
            Img(image, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))))
            ProgressLine(f, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp))
        }
        Text(cleanTitle(title), color = DS.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp, start = 2.dp))
        Text(sub ?: "Movie", color = DS.Dim, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
    }
}

@Composable
private fun Top10Row(title: String, list: List<Pair<String, String?>>, onOpen: (Int) -> Unit) {
    Column {
        SectionHeader(title, "Most watched this week", modifier = Modifier.padding(horizontal = H_PAD))
        Spacer(Modifier.height(12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = H_PAD), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list.size) { i ->
                Row(Modifier.hoverLift().clickable { onOpen(i) }, verticalAlignment = Alignment.Bottom) {
                    Text("${i + 1}", color = Color.White.copy(alpha = 0.85f), fontSize = 110.sp, fontWeight = FontWeight.Black, lineHeight = 100.sp,
                        modifier = Modifier.padding(end = 0.dp).width(if (i == 9) 120.dp else 70.dp))
                    val shape = RoundedCornerShape(12.dp)
                    Img(list[i].second, Modifier.width(130.dp).aspectRatio(2f / 3f).clip(shape).border(1.dp, DS.Edge, shape))
                }
            }
        }
    }
}

/** Scores: league tabs; "All" shows a row per league, a single league lays its games out in a grid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScoresCard(games: List<Game>, upcoming: Map<String, List<Game>>) {
    var league by remember { mutableStateOf<String?>(null) }
    val leagues = leaguesChosen()
    val today = games.groupBy { it.league.key }
    Column(Modifier.padding(horizontal = H_PAD).fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Scores", color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(18.dp))
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("All", league == null) { league = null }
                leagues.forEach { l -> Pill(l.short, league == l.key) { league = l.key } }
            }
            Text("Sports", color = DS.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 12.dp).clickable { Nav.go(Tab.Sports) }.pointerHoverIcon(PointerIcon.Hand))
        }
        Spacer(Modifier.height(16.dp))
        val shown = leagues.filter { league == null || it.key == league }
        var any = false
        shown.forEach { l ->
            val t = today[l.key].orEmpty(); val n = upcoming[l.key].orEmpty()
            val list = Store.favFirst(if (t.isEmpty()) n.take(if (league == null) 3 else 30) else t)
            if (list.isEmpty() && league == null) return@forEach
            any = true
            Text(
                (if (league == null) l.short + " · " else "") + when {
                    t.any { it.isLive } -> "Live now"
                    t.isNotEmpty() && t.all { it.state == "post" } -> "Final"
                    t.isNotEmpty() -> "Today"
                    n.isNotEmpty() -> "Next · " + fmtDay(n.first().start)
                    else -> "No games this week"
                },
                color = DS.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp, top = 4.dp),
            )
            if (league == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    list.forEach { g -> GameTile(g, Modifier.width(250.dp)) }
                }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 4) {
                    list.forEach { g -> GameTile(g, Modifier.weight(1f).fillMaxWidth()) }
                    repeat((4 - list.size % 4) % 4) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (!any) Text("No games today", color = DS.Dim, fontSize = 14.sp)
    }
}

@Composable
fun GameTile(g: Game, modifier: Modifier = Modifier) {
    val (src, hovered) = rememberHover()
    val shape = RoundedCornerShape(14.dp)
    val fav = Store.hasFav(g)
    Column(modifier.clip(shape).background(if (hovered) Color(0x1FFFFFFF) else Color(0x0FFFFFFF))
        .border(if (fav) 1.5.dp else 1.dp, if (fav) Color(0xC0FFD60A) else DS.Edge, shape)
        .hoverable(src).clickable { Nav.push(Route.GameDetail(g)) }.pointerHoverIcon(PointerIcon.Hand)
        .padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (g.state == "pre") fmtTime(g.start) else g.detail, color = if (g.isLive) DS.Live else DS.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, modifier = Modifier.weight(1f))
            g.broadcasts.firstOrNull()?.let { NetworkBadge(it) }
        }
        Spacer(Modifier.height(8.dp))
        TeamLine(g, g.away, g.home); Spacer(Modifier.height(6.dp)); TeamLine(g, g.home, g.away)
    }
}

@Composable
private fun TeamLine(g: Game, t: com.dekstream.desktop.data.Team, o: com.dekstream.desktop.data.Team) {
    val lost = g.state == "post" && (t.score?.toIntOrNull() ?: 0) < (o.score?.toIntOrNull() ?: 0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Img(t.logo, Modifier.size(22.dp), fit = true)
        Text("  " + t.short + if (Store.isFavTeam(g.league, t)) "  ★" else "", color = if (lost) DS.Dim else DS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
        t.record?.let { Text(it + "  ", color = DS.Faint, fontSize = 11.sp) }
        if (g.state != "pre") Text(t.score ?: "0", color = if (lost) DS.Dim else DS.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Welcome() {
    Column(Modifier.fillMaxSize().padding(60.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Welcome to DekTV", color = DS.Text, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
        Text("Add your IPTV playlist to get started.", color = DS.Dim, fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp, bottom = 28.dp))
        ActionButton("Add playlist", Icons.Default.Add, primary = true) { Nav.go(Tab.Settings) }
    }
}


/** Small status pill: what's loading, then a brief "Up to date", then it fades away. */
@Composable
fun BusyPill(tasks: List<String>, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(emptyList<String>()) }
    var done by remember { mutableStateOf(false) }
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(tasks) {
        if (tasks.isNotEmpty()) {
            if (shown.isEmpty()) delay(600)
            shown = tasks; seen = true; done = false
        } else {
            shown = emptyList()
            if (seen) { done = true; delay(1800); done = false; seen = false }
        }
    }
    androidx.compose.animation.AnimatedVisibility(shown.isNotEmpty() || done, modifier,
        enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xB3101014)).padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (shown.isNotEmpty()) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(12.dp), color = Color.White.copy(alpha = 0.85f), strokeWidth = 1.5.dp)
                Text("  ${shown.first()}…" + if (shown.size > 1) "  +${shown.size - 1}" else "", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            } else {
                Text("✓", color = Color(0xFF34C759), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("  Up to date", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            }
        }
    }
}
