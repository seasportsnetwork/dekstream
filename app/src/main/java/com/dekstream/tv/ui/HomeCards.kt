package com.dekstream.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import kotlinx.coroutines.joinAll
import com.dekstream.tv.data.Channel
import com.dekstream.tv.data.Program

private fun progressOf(p: Program?): Float =
    if (p == null || p.endMs <= p.startMs) 0f
    else ((System.currentTimeMillis() - p.startMs).toFloat() / (p.endMs - p.startMs)).coerceIn(0f, 1f)

/**
 * A channel's logo, whole and centred, over a soft glow made from the logo's own colours.
 * The logo is fitted inside a fixed box, so it is never blown up or cropped.
 */
@Composable
fun LogoGlow(url: String?, modifier: Modifier = Modifier, scale: Float = 0.6f, hFrac: Float = 0.55f) {
    val ctx = LocalContext.current
    Box(modifier.background(Color(0xFF23252B)), contentAlignment = Alignment.Center) {
        if (url != null) {
            val glow = remember(url) {
                ImageRequest.Builder(ctx).data(url).size(160, 90).transformations(softBlur).memoryCacheKey("glow:$url").build()
            }
            AsyncImage(glow, null, contentScale = ContentScale.Crop, alpha = 0.85f, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x14000000), Color(0x66000000)))))
            AsyncImage(url, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth(scale).fillMaxHeight(hFrac))
        } else {
            Icon(Icons.Default.LiveTv, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(32.dp))
        }
    }
}

/** Channel card: logo art with a LIVE tag and programme progress, channel name and what's on underneath. */
@Composable
fun ChannelArtCard(c: Channel, now: Program?, width: Dp, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.width(width)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).focusRing(shape, 1.06f).clip(shape)
                .tvClickable(onClick = onClick, onLongClick = onLongClick),
        ) {
            LogoGlow(c.icon, Modifier.fillMaxSize())
            Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(4.dp)).background(DS.Live)
                    .padding(horizontal = 6.dp, vertical = 2.dp))
            if (now != null) {
                Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp).fillMaxWidth().height(4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f))) {
                    Box(Modifier.fillMaxWidth(progressOf(now)).fillMaxHeight().background(Color.White))
                }
            }
        }
        Text(c.name, color = DS.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp, start = 2.dp))
        Text(now?.let { "${it.title} · until ${fmtTime(it.endMs)}" } ?: "Live now", color = DS.TextDim, fontSize = 13.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp))
    }
}

/** One row of the Now & next strip: logo, what's on now (with progress behind it), what's next. */
@Composable
fun NowNextStrip(c: Channel, now: Program?, next: Program?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().height(76.dp).focusRing(shape, 1.02f).clip(shape).tvClickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LogoGlow(c.icon, Modifier.width(132.dp).fillMaxHeight().clip(RoundedCornerShape(16.dp)), scale = 0.72f)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color(0xBF1C3B37))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progressOf(now)).background(Color.White.copy(alpha = 0.07f)))
            Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.name, color = DS.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, false))
                    if (now != null) Text("  ${fmtTime(now.startMs)}", color = DS.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(6.dp).clip(CircleShape).background(DS.Live))
                }
                Text(now?.title ?: "Live now", color = DS.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (next != null) {
            Spacer(Modifier.width(8.dp))
            Column(
                Modifier.width(240.dp).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color(0xBF3A1D37)).padding(horizontal = 16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                Text("Next · ${fmtTime(next.startMs)}", color = DS.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(next.title, color = DS.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

// ---------- Featured header (top of Home) ----------

sealed class Featured {
    abstract val rank: Int
    data class Movie(val v: com.dekstream.tv.data.Vod, override val rank: Int) : Featured()
    data class Show(val s: com.dekstream.tv.data.Series, override val rank: Int) : Featured()
    val title: String get() = com.dekstream.tv.data.Top10.displayName(if (this is Movie) v.name else (this as Show).s.name)
    val poster: String? get() = if (this is Movie) v.poster else (this as Show).s.cover
    val kindLabel: String get() = if (this is Movie) "Movies" else "Series"
    val saved: com.dekstream.tv.data.SavedTitle get() =
        if (this is Movie) com.dekstream.tv.data.SavedTitle.of(v) else com.dekstream.tv.data.SavedTitle.of((this as Show).s)
    val detail: String? get() = when (this) {
        is Movie -> v.rating?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "★ " + String.format(java.util.Locale.US, "%.1f", it) }
        is Show -> listOfNotNull(s.releaseDate?.take(4)?.takeIf { it.isNotBlank() },
            s.genre?.split(',', '/', '&')?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() },
            s.rating?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "★ " + String.format(java.util.Locale.US, "%.1f", it) })
            .joinToString("  ·  ").ifBlank { null }
    }
    val plot: String? get() = if (this is Show) s.plot?.takeIf { it.isNotBlank() } else null
}

/** Look up and download the hero art for every pick at once, so flipping through is instant. */
suspend fun prefetchHeroArt(ctx: android.content.Context, items: List<Featured>) = com.dekstream.tv.data.Busy.track("Loading artwork") { kotlinx.coroutines.coroutineScope {
    val loader = coil.Coil.imageLoader(ctx)
    items.map { f ->
        launch {
            val a = com.dekstream.tv.data.Stremio.heroArt(ctx, f is Featured.Show, f.title) ?: return@launch
            listOfNotNull(a.backdrop, a.logo).forEach { loader.enqueue(ImageRequest.Builder(ctx).data(it).build()) }
        }
    }.joinAll()
} }

/**
 * Wide featured header, like the iPhone's: text-free movie art across the whole card, the title logo,
 * a genre line and the buttons on the left. Left/right on the buttons (or the arrows) move between picks.
 */
@Composable
fun FeaturedHeader(
    items: List<Featured>, index: Int, saved: Boolean, onIndex: (Int) -> Unit,
    onPlay: (Featured) -> Unit, onOpen: (Featured) -> Unit, onSave: (Featured) -> Unit, modifier: Modifier = Modifier,
) {
    val f = items.getOrNull(index) ?: return
    val ctx = LocalContext.current
    val art by androidx.compose.runtime.produceState(com.dekstream.tv.data.Stremio.heroArtNow(f is Featured.Show, f.title), f.title) {
        value = com.dekstream.tv.data.Stremio.heroArtNow(f is Featured.Show, f.title)
            ?: com.dekstream.tv.data.Stremio.heroArt(ctx, f is Featured.Show, f.title)
    }
    val backdrop = art?.backdrop
    androidx.compose.runtime.LaunchedEffect(f.poster, backdrop) { (backdrop ?: f.poster)?.let { Ambient.image = it } }
    val shape = RoundedCornerShape(28.dp)
    fun step(d: Int) = onIndex((index + d + items.size) % items.size)
    val shadow = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), blurRadius = 12f))
    Box(modifier.fillMaxWidth().height(400.dp).clip(shape).background(Color(0xFF0B0B0F)).androidxBorder(shape)) {
        // Art: the wide backdrop when TMDB has one; otherwise the poster, blurred across the card and sharp on the right.
        if (backdrop != null) {
            AsyncImage(ImageRequest.Builder(ctx).data(backdrop).crossfade(300).build(), null,
                contentScale = ContentScale.Crop, alignment = Alignment.TopEnd, modifier = Modifier.fillMaxSize())
        } else if (f.poster != null) {
            AsyncImage(ImageRequest.Builder(ctx).data(f.poster).transformations(SoftBlur()).build(), null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.7f })
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().aspectRatio(2f / 3f)) {
                AsyncImage(f.poster, f.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xCC0B0B0F), Color.Transparent), endX = 220f)))
            }
        }
        // Darken the left and bottom so the text reads on any art.
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xE6000000), 0.45f to Color(0x99000000), 0.75f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x99000000))))

        Column(Modifier.fillMaxHeight().fillMaxWidth(0.58f).padding(horizontal = 36.dp, vertical = 30.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.size(30.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFE50914)),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                    Text("TOP", color = Color.White, fontSize = 7.sp, fontWeight = FontWeight.Black, lineHeight = 8.sp)
                    Text("10", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, lineHeight = 14.sp)
                }
                Text("   #${f.rank} in ${f.kindLabel} today", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, style = shadow)
            }
            Spacer(Modifier.weight(1f))
            val logo = art?.logo
            if (logo != null) {
                AsyncImage(ImageRequest.Builder(ctx).data(logo).crossfade(250).build(), f.title, contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart, modifier = Modifier.fillMaxWidth(0.8f).height(110.dp))
            } else {
                Text(f.title, color = Color.White, fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, style = shadow)
            }
            val meta = listOfNotNull(
                if (f is Featured.Movie) "Movie" else "Series",
                art?.genre,
                art?.year,
                f.detail?.split("  ·  ")?.firstOrNull { it.startsWith("★") },
            ).joinToString("  •  ")
            Text(meta, color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, style = shadow,
                modifier = Modifier.padding(top = 12.dp))
            (art?.overview ?: f.plot)?.let {
                Text(it, color = Color.White.copy(alpha = 0.78f), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = shadow, modifier = Modifier.padding(top = 8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 20.dp)) {
                HeroButton(if (f is Featured.Movie) "Play" else "Episodes",
                    if (f is Featured.Movie) Icons.Default.PlayArrow else Icons.AutoMirrored.Filled.List, primary = true,
                    onLeft = if (index > 0) ({ step(-1) }) else null) { if (f is Featured.Movie) onPlay(f) else onOpen(f) }
                HeroButton("My Library", if (saved) Icons.Default.Check else Icons.Default.Add) { onSave(f) }
                HeroButton("Details", Icons.Default.Info) { onOpen(f) }
                if (items.size > 1) {
                    Spacer(Modifier.width(4.dp))
                    HeroButton(null, Icons.AutoMirrored.Filled.KeyboardArrowLeft) { step(-1) }
                    HeroButton(null, Icons.AutoMirrored.Filled.KeyboardArrowRight, onRight = { step(1) }) { step(1) }
                }
            }
        }
        // Page dots, bottom right.
        if (items.size > 1) Row(Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = 26.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            items.indices.forEach { i ->
                Box(Modifier.height(7.dp).width(if (i == index) 26.dp else 7.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = if (i == index) 1f else 0.55f)))
            }
        }
    }
}

private fun Modifier.androidxBorder(shape: androidx.compose.ui.graphics.Shape) = this.border(1.dp, Glass.Edge, shape)

@Composable
private fun HeroButton(
    label: String?, icon: androidx.compose.ui.graphics.vector.ImageVector, primary: Boolean = false,
    onLeft: (() -> Unit)? = null, onRight: (() -> Unit)? = null, onClick: () -> Unit,
) {
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier.height(52.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    androidx.compose.ui.input.key.Key.DirectionLeft -> onLeft?.let { it(); true } ?: false
                    androidx.compose.ui.input.key.Key.DirectionRight -> onRight?.let { it(); true } ?: false
                    else -> false
                }
            }
            .graphicsLayer { val sc = if (focused) 1.06f else 1f; scaleX = sc; scaleY = sc }
            .clip(shape)
            .background(when { focused -> Color.White; primary -> Color.White.copy(alpha = 0.9f); else -> Color.White.copy(alpha = 0.14f) })
            .tvClickable(onClick = onClick)
            .padding(horizontal = if (label == null) 14.dp else 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (focused || primary) Color.Black else Color.White
        Icon(icon, label, tint = fg, modifier = Modifier.size(22.dp))
        if (label != null) Text("  $label", color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}


/**
 * Small status pill: what's loading right now ("Updating guide…"), then a brief "Up to date" and it fades away.
 */
@Composable
fun BusyPill(modifier: Modifier = Modifier) {
    val tasks by com.dekstream.tv.data.Busy.tasks.collectAsState()
    var done by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var seen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // Ignore blips shorter than ~0.6s so it doesn't flash for cached loads.
    var shownTasks by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(emptyList<String>()) }
    androidx.compose.runtime.LaunchedEffect(tasks) {
        if (tasks.isNotEmpty()) {
            if (shownTasks.isEmpty()) kotlinx.coroutines.delay(600)
            shownTasks = tasks; seen = true; done = false
        } else {
            shownTasks = emptyList()
            if (seen) { done = true; kotlinx.coroutines.delay(1800); done = false; seen = false }
        }
    }
    val visible = shownTasks.isNotEmpty() || done
    androidx.compose.animation.AnimatedVisibility(visible, modifier,
        enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Row(Modifier.clip(CircleShape).background(Color(0xB3101014)).border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (shownTasks.isNotEmpty()) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(12.dp), color = Color.White.copy(alpha = 0.85f), strokeWidth = 1.5.dp)
                val extra = if (shownTasks.size > 1) "  +${shownTasks.size - 1}" else ""
                Text("  ${shownTasks.first()}…$extra", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            } else {
                Icon(Icons.Default.Check, null, tint = Color(0xFF34C759), modifier = Modifier.size(14.dp))
                Text("  Up to date", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
