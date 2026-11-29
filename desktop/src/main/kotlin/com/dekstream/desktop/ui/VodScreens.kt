package com.dekstream.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.dekstream.desktop.data.Episode
import com.dekstream.desktop.data.SavedTitle
import com.dekstream.desktop.data.Series
import com.dekstream.desktop.data.SeriesInfo
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.data.TitleExtras
import com.dekstream.desktop.data.Tmdb
import com.dekstream.desktop.data.Vod
import com.dekstream.desktop.data.VodInfo
import com.dekstream.desktop.data.cleanTitle
import com.dekstream.desktop.data.titleKey

private val vodCat = mutableStateOf<String?>(null)
private val serCat = mutableStateOf<String?>(null)

/** Movies or Series: categories on the left, a poster grid on the right, search on top. */
@Composable
fun VodGridScreen(series: Boolean) {
    var q by remember(series) { mutableStateOf("") }
    var vods by remember { mutableStateOf<List<Vod>>(emptyList()) }
    var shows by remember { mutableStateOf<List<Series>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(series, Catalog.channels.size) {
        loading = true
        if (series) shows = Catalog.allSeries() else vods = Catalog.allVods()
        loading = false
    }
    val catState = if (series) serCat else vodCat
    val cats = if (series) Catalog.seriesCats else Catalog.vodCats
    val cat = catState.value
    Row(Modifier.fillMaxSize().padding(top = 14.dp, end = 14.dp, bottom = 14.dp)) {
        Column(Modifier.width(250.dp).fillMaxHeight().glass(RoundedCornerShape(22.dp)).padding(10.dp)) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                item { CatRow("All ${if (series) "series" else "movies"}", cat == null) { catState.value = null } }
                item { Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(DS.Line)) }
                items(cats, key = { it.id }) { c -> CatRow(cleanTitle(c.name), cat == c.id) { catState.value = c.id } }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(cat?.let { id -> cats.firstOrNull { it.id == id }?.let { cleanTitle(it.name) } } ?: if (series) "Series" else "Movies",
                    color = DS.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                SearchBox(q, { q = it }, "Search ${if (series) "series" else "movies"}", Modifier.width(320.dp))
            }
            val key = q.trim().lowercase()
            if (series) {
                val list = remember(shows, cat, key) { shows.filter { (cat == null || it.categoryId == cat) && (key.isEmpty() || it.name.lowercase().contains(key)) } }
                PosterGrid(loading, list.size) { i -> val s = list[i]; PosterCard(s.name, s.cover, 160.dp, s.releaseDate?.take(4)) { Nav.push(Route.SeriesDetail(s)) } }
            } else {
                val list = remember(vods, cat, key) { vods.filter { (cat == null || it.categoryId == cat) && (key.isEmpty() || it.name.lowercase().contains(key)) } }
                PosterGrid(loading, list.size) { i ->
                    val v = list[i]
                    PosterCard(v.name, v.poster, 160.dp, v.rating?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "★ %.1f".format(it) },
                        Store.resume["vod:${v.streamId}"]?.fraction) { Nav.push(Route.MovieDetail(v)) }
                }
            }
        }
    }
}

@Composable
private fun PosterGrid(loading: Boolean, count: Int, item: @Composable (Int) -> Unit) {
    when {
        loading && count == 0 -> EmptyNote("Loading…", "Big libraries take a moment the first time.")
        count == 0 -> EmptyNote("Nothing here", "Try another category or search.")
        else -> LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(bottom = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            items(count) { i -> item(i) }
        }
    }
}

@Composable
private fun CatRow(name: String, on: Boolean, onClick: () -> Unit) {
    val (src, hovered) = rememberHover()
    Text(name, color = if (on) Color.Black else DS.Text, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(when { on -> Color.White; hovered -> Color(0x14FFFFFF); else -> Color.Transparent })
            .hoverable(src).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 12.dp, vertical = 10.dp))
}

/** Movie page: big art, details, Play/Resume, My Library, cast, trailers and reviews (TMDB when a key is set). */
@Composable
fun MovieDetailScreen(v: Vod) {
    var info by remember(v) { mutableStateOf<VodInfo?>(null) }
    var ex by remember(v) { mutableStateOf<TitleExtras?>(null) }
    LaunchedEffect(v) {
        info = runCatching { Catalog.provider?.vodInfo(v) }.getOrNull()
        val (k, y) = titleKey(v.name)
        ex = Tmdb.extras(false, info?.tmdbId, cleanTitle(v.name).ifBlank { k }, info?.releaseDate?.take(4) ?: y?.toString())
    }
    val art = ex?.backdrop ?: info?.backdrop ?: v.poster
    LaunchedEffect(art) { art?.let { Ambient.image = it } }
    val resume = Store.resume["vod:${v.streamId}"]
    val saved = Store.inLibrary("movie", v.streamId)
    DetailPage(
        art = art, poster = v.poster, title = cleanTitle(v.name),
        meta = listOfNotNull(ex?.year ?: info?.releaseDate?.take(4), ex?.runtime?.let { "${it / 60}h ${it % 60}m" } ?: info?.duration,
            (ex?.rating ?: v.rating?.toDoubleOrNull())?.takeIf { it > 0 }?.let { "★ %.1f".format(it) }),
        genres = ex?.genres?.joinToString(" · ") ?: info?.genre,
        overview = ex?.overview ?: info?.plot,
        people = listOfNotNull(ex?.directors?.takeIf { it.isNotEmpty() }?.let { "Director: " + it.joinToString() } ?: info?.director?.let { "Director: $it" }),
        extras = ex,
        actions = {
            ActionButton(if (resume != null) "Resume" else "Play", Icons.Default.PlayArrow, primary = true) { Nav.play(Catalog.vodRequest(v)) }
            if (resume != null) ActionButton("Start over", Icons.Default.Replay) { Nav.play(Catalog.vodRequest(v, 0)) }
            ActionButton("My Library", if (saved) Icons.Default.Check else Icons.Default.Add) { Store.toggleLibrary(SavedTitle("movie", v.streamId, v.name, v.poster)) }
        },
        progress = resume?.fraction,
    )
}

@Composable
fun SeriesDetailScreen(s: Series) {
    var info by remember(s) { mutableStateOf<SeriesInfo?>(null) }
    var ex by remember(s) { mutableStateOf<TitleExtras?>(null) }
    var season by remember(s) { mutableIntStateOf(-1) }
    LaunchedEffect(s) {
        info = runCatching { Catalog.provider?.seriesInfo(s) }.getOrNull()
        season = info?.seasons?.keys?.filter { it > 0 }?.minOrNull() ?: info?.seasons?.keys?.minOrNull() ?: 1
        ex = Tmdb.extras(true, null, cleanTitle(s.name), s.releaseDate?.take(4))
    }
    val art = ex?.backdrop ?: info?.backdrop ?: s.cover
    LaunchedEffect(art) { art?.let { Ambient.image = it } }
    val saved = Store.inLibrary("series", s.seriesId)
    val eps = info?.seasons?.get(season).orEmpty()
    DetailPage(
        art = art, poster = s.cover, title = cleanTitle(s.name),
        meta = listOfNotNull(ex?.year ?: s.releaseDate?.take(4), (ex?.rating ?: s.rating?.toDoubleOrNull())?.takeIf { it > 0 }?.let { "★ %.1f".format(it) },
            info?.seasons?.size?.takeIf { it > 0 }?.let { "$it season" + if (it == 1) "" else "s" }),
        genres = ex?.genres?.joinToString(" · ") ?: s.genre,
        overview = ex?.overview ?: info?.plot ?: s.plot,
        people = listOfNotNull(ex?.directors?.takeIf { it.isNotEmpty() }?.let { "Created by " + it.joinToString() }),
        extras = ex,
        actions = {
            val first = eps.firstOrNull()
            if (first != null) ActionButton("Play S${first.season} E${first.number}", Icons.Default.PlayArrow, primary = true) { Nav.play(Catalog.episodeRequest(first, s)) }
            ActionButton("My Library", if (saved) Icons.Default.Check else Icons.Default.Add) { Store.toggleLibrary(SavedTitle("series", s.seriesId, s.name, s.cover)) }
        },
        progress = null,
        below = {
            val seasons = info?.seasons?.keys?.sorted().orEmpty()
            if (seasons.isNotEmpty()) {
                Text("Episodes", color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp, bottom = 12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(seasons) { n -> Pill(if (n == 0) "Specials" else "Season $n", n == season) { season = n } } }
                Spacer(Modifier.height(14.dp))
                eps.forEach { e -> EpisodeRow(e, s) }
            } else if (info == null) Text("Loading episodes…", color = DS.Dim, modifier = Modifier.padding(top = 24.dp))
        },
    )
}

@Composable
private fun EpisodeRow(e: Episode, s: Series) {
    val (src, hovered) = rememberHover()
    val r = Store.resume["ep:${e.id}"]
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp)).background(if (hovered) DS.PanelStrong else DS.Panel)
        .hoverable(src).clickable { Nav.play(Catalog.episodeRequest(e, s)) }.pointerHoverIcon(PointerIcon.Hand).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(200.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            Img(e.image ?: s.cover, Modifier.fillMaxSize())
            Icon(Icons.Default.PlayCircle, null, tint = Color.White.copy(alpha = if (hovered) 1f else 0.8f), modifier = Modifier.align(Alignment.Center).size(40.dp))
            r?.let { ProgressLine(it.fraction, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp), color = DS.Accent) }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("${e.number}. ${cleanTitle(e.title)}", color = DS.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            e.duration?.let { Text(it, color = DS.Dim, fontSize = 12.sp) }
            e.plot?.let { Text(it, color = DS.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailPage(
    art: String?, poster: String?, title: String, meta: List<String>, genres: String?, overview: String?, people: List<String>,
    extras: TitleExtras?, actions: @Composable () -> Unit, progress: Float?, below: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(520.dp)) {
            Img(art, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33000000), Color.Transparent, Color(0xE6000000)))))
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xCC000000), Color.Transparent), endX = 1400f)))
            Box(Modifier.padding(24.dp)) { RoundIcon(Icons.AutoMirrored.Filled.ArrowBack) { Nav.back() } }
            Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 40.dp, vertical = 30.dp), verticalAlignment = Alignment.Bottom) {
                Img(poster, Modifier.width(170.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).border(1.dp, DS.Edge, RoundedCornerShape(14.dp)))
                Spacer(Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, fontSize = 46.sp, lineHeight = 50.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        meta.forEach { m -> Text(m, color = if (m.startsWith("★")) Color(0xFFFFD60A) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF)).padding(horizontal = 12.dp, vertical = 5.dp)) }
                    }
                    genres?.let { Text(it, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
                    Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
                    if (progress != null) ProgressLine(progress, Modifier.width(320.dp).padding(top = 12.dp), color = DS.Accent)
                }
            }
        }
        Column(Modifier.padding(horizontal = 40.dp, vertical = 10.dp)) {
            overview?.let { Text(it, color = DS.Text.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 23.sp, modifier = Modifier.width(900.dp)) }
            people.forEach { Text(it, color = DS.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
            below()
            if (extras == null && !Tmdb.hasKey) Text("Add a free TMDB key in Settings for cast, trailers and reviews.", color = DS.Faint, fontSize = 13.sp, modifier = Modifier.padding(top = 24.dp))
            extras?.let { ex ->
                if (ex.trailers.isNotEmpty()) {
                    Text("Trailers", color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp, bottom = 12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(ex.trailers) { t ->
                            Column(Modifier.width(300.dp).hoverLift().clickable { openUrl("https://www.youtube.com/watch?v=${t.youtubeId}") }) {
                                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))) {
                                    Img("https://img.youtube.com/vi/${t.youtubeId}/hqdefault.jpg", Modifier.fillMaxSize())
                                    Icon(Icons.Default.PlayCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(48.dp))
                                }
                                Text(t.name, color = DS.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
                if (ex.cast.isNotEmpty()) {
                    Text("Cast", color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp, bottom = 12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(ex.cast) { p ->
                            Column(Modifier.width(110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Img(p.photo, Modifier.size(96.dp).clip(CircleShape))
                                Text(p.name, color = DS.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                                p.character?.let { Text(it, color = DS.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
                if (ex.reviews.isNotEmpty()) {
                    Text("Reviews", color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp, bottom = 12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(ex.reviews) { r ->
                            Column(Modifier.width(360.dp).height(190.dp).glass().padding(16.dp)) {
                                Row { Text(r.author, color = DS.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    r.rating?.let { Text("★ %.0f/10".format(it), color = Color(0xFFFFD60A), fontSize = 13.sp, fontWeight = FontWeight.Bold) } }
                                Text(r.content, color = DS.Dim, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(50.dp))
        }
    }
}

fun openUrl(u: String) { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(u)) } }

/** My Library: saved movies and series, with All / Movies / Series. */
@Composable
fun LibraryScreen() {
    var kind by remember { mutableStateOf("all") }
    val list = Store.library.filter { kind == "all" || it.kind == kind }
    Column(Modifier.fillMaxSize().padding(start = H_PAD, end = H_PAD, top = 26.dp)) {
        Text("My Library", color = DS.Text, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("All", kind == "all") { kind = "all" }; Pill("Movies", kind == "movie") { kind = "movie" }; Pill("Series", kind == "series") { kind = "series" }
        }
        if (list.isEmpty()) EmptyNote("Nothing saved yet", "Use “My Library” on any movie or show to keep it here.")
        else LazyVerticalGrid(GridCells.Adaptive(160.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
            contentPadding = PaddingValues(bottom = 30.dp)) {
            items(list, key = { it.key }) { t -> PosterCard(t.name, t.poster, 160.dp, if (t.kind == "movie") "Movie" else "Series") { openSaved(t) } }
        }
    }
}
