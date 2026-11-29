package com.dekstream.desktop.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dekstream.desktop.data.Catalog
import com.dekstream.desktop.data.Channel
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.data.cleanTitle
import kotlinx.coroutines.launch

object LiveState {
    var group by mutableStateOf("__fav")
    var guideView by mutableStateOf(true)
}

@Composable
fun LiveScreen() {
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (Store.favorites.isEmpty() && LiveState.group == "__fav") LiveState.group = "__all" }
    val list: List<Channel> = remember(LiveState.group, q, Catalog.channels, Store.favorites.size, Store.recents.size) {
        if (q.isNotBlank()) {
            val l = q.lowercase()
            Catalog.channels.filter { it.name.lowercase().contains(l) || Catalog.now(it)?.title?.lowercase()?.contains(l) == true }.take(500)
        } else when (LiveState.group) {
            "__fav" -> Store.favorites.mapNotNull { Catalog.channel(it) }
            "__recent" -> Store.recents.mapNotNull { Catalog.channel(it) }
            "__all" -> Catalog.channels
            else -> Catalog.channels(LiveState.group)
        }
    }
    Row(Modifier.fillMaxSize().padding(top = 14.dp, end = 14.dp, bottom = 14.dp)) {
        Groups(Modifier.width(250.dp).fillMaxHeight())
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(groupName(LiveState.group), color = DS.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Pill("Guide", LiveState.guideView, Icons.Default.CalendarMonth) { LiveState.guideView = true }
                Spacer(Modifier.width(6.dp))
                Pill("List", !LiveState.guideView, Icons.AutoMirrored.Filled.ViewList) { LiveState.guideView = false }
            }
            SearchBox(q, { q = it }, "Search channels and shows", Modifier.fillMaxWidth().padding(bottom = 12.dp))
            when {
                list.isEmpty() && Catalog.loading -> EmptyNote("Loading channels…", "This can take a moment for big playlists.")
                list.isEmpty() -> EmptyNote(if (LiveState.group == "__fav") "No favorites yet" else "Nothing here",
                    if (LiveState.group == "__fav") "Click the heart on any channel to add it." else "Try another group or search.")
                LiveState.guideView -> GuideGrid(list, Modifier.weight(1f))
                else -> ChannelList(list, Modifier.weight(1f))
            }
        }
    }
}

fun groupName(id: String) = when (id) {
    "__fav" -> "Favorites"; "__recent" -> "Recently watched"; "__all" -> "All channels"
    else -> Catalog.liveCats.firstOrNull { it.id == id }?.let { cleanTitle(it.name) } ?: "Channels"
}

@Composable
fun SearchBox(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    Row(modifier.height(42.dp).glass(RoundedCornerShape(50)).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Search, null, tint = DS.Dim, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, color = DS.Faint, fontSize = 14.sp)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = DS.Text, fontSize = 14.sp), cursorBrush = SolidColor(DS.Accent),
                modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Channel groups down the left, with Favorites / Recent / All on top. Repeated names get a number. */
@Composable
private fun Groups(modifier: Modifier) {
    var filter by remember { mutableStateOf("") }
    val labelled = remember(Catalog.liveCats) {
        val seen = HashMap<String, Int>()
        Catalog.liveCats.map { c ->
            val n = cleanTitle(c.name); val k = (seen[n] ?: 0) + 1; seen[n] = k
            c.id to (if (k > 1) "$n ($k)" else n)
        }
    }
    Column(modifier.glass(RoundedCornerShape(22.dp)).padding(10.dp)) {
        SearchBox(filter, { filter = it }, "Find a group", Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (filter.isBlank()) {
                item { GroupRow("Favorites", "__fav", Icons.Default.Favorite) }
                item { GroupRow("Recent", "__recent", Icons.Default.History) }
                item { GroupRow("All channels", "__all", Icons.Default.Apps) }
                item { Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(DS.Line)) }
            }
            items(labelled.filter { filter.isBlank() || it.second.contains(filter, true) }, key = { it.first }) { (id, name) -> GroupRow(name, id, null) }
        }
    }
}

@Composable
private fun GroupRow(name: String, id: String, icon: androidx.compose.ui.graphics.vector.ImageVector?) {
    val on = LiveState.group == id
    val (src, hovered) = rememberHover()
    Row(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp))
        .background(when { on -> Color.White; hovered -> Color(0x14FFFFFF); else -> Color.Transparent })
        .hoverable(src).clickable { LiveState.group = id }.pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = if (on) Color.Black else DS.Accent, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(10.dp)) }
        Text(name, color = if (on) Color.Black else DS.Text, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** List view: each channel with now/next; the arrow opens the rest of its day inline. */
@Composable
private fun ChannelList(list: List<Channel>, modifier: Modifier) {
    var open by remember { mutableStateOf<Int?>(null) }
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
        items(list, key = { it.streamId }) { c ->
            EnsureGuide(c)
            val now = Catalog.now(c); val next = Catalog.next(c)
            val (src, hovered) = rememberHover()
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (hovered) DS.PanelStrong else DS.Panel).hoverable(src)) {
                Row(Modifier.fillMaxWidth().clickable { Nav.play(Catalog.liveRequest(c)) }.pointerHoverIcon(PointerIcon.Hand).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    LogoGlow(c.icon, Modifier.width(110.dp).height(62.dp).clip(RoundedCornerShape(12.dp)), 0.72f)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(cleanTitle(c.name), color = DS.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(now?.title ?: "Live now", color = DS.Text.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (now != null) ProgressLine(now.progress, Modifier.fillMaxWidth(0.6f).padding(vertical = 5.dp), color = DS.Accent, height = 3.dp)
                        next?.let { Text("Next ${fmtTime(it.start)} · ${it.title}", color = DS.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    if (c.num > 0) Text("${c.num}", color = DS.Faint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp))
                    RoundIcon(if (Store.isFavorite(c)) Icons.Default.Favorite else Icons.Default.FavoriteBorder, 36.dp, if (Store.isFavorite(c)) DS.Accent else DS.Text) { Store.toggleFavorite(c) }
                    Spacer(Modifier.width(6.dp))
                    RoundIcon(if (open == c.streamId) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, 36.dp) { open = if (open == c.streamId) null else c.streamId }
                }
                if (open == c.streamId) {
                    Column(Modifier.padding(start = 134.dp, end = 16.dp, bottom = 14.dp)) {
                        now?.desc?.let { Text(it, color = DS.Text.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 4, modifier = Modifier.padding(bottom = 10.dp)) }
                        val up = Catalog.programs(c).filter { it.start > System.currentTimeMillis() }.take(6)
                        if (up.isEmpty()) Text("No more listings for this channel.", color = DS.Dim, fontSize = 13.sp)
                        up.forEach { p ->
                            Row(Modifier.padding(vertical = 5.dp)) {
                                Text(fmtTime(p.start), color = DS.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(80.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.title, color = DS.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    p.desc?.let { Text(it, color = DS.Dim, fontSize = 12.sp, maxLines = 2) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val PER_HOUR = 320.dp
private val ROW_H = 72.dp
private val COL_W = 200.dp
private const val HOURS = 10

/** TV-style guide: channel column pinned left, the time row pinned on top, one shared timeline, a line for now. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GuideGrid(list: List<Channel>, modifier: Modifier) {
    val h = rememberScrollState()
    val scope = rememberCoroutineScope()
    val start = remember { (System.currentTimeMillis() / 1_800_000L) * 1_800_000L - 1_800_000L }
    val end = start + HOURS * 3600_000L
    val density = LocalDensity.current
    val pxPerMs = with(density) { PER_HOUR.toPx() } / 3600_000f
    // Open at "now" (half an hour of past visible).
    LaunchedEffect(Unit) { h.scrollTo(with(density) { (PER_HOUR / 2).toPx() }.toInt() - 40) }
    Column(modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp))) {
        Row(Modifier.fillMaxWidth().height(44.dp).background(Color(0x14FFFFFF)), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.width(COL_W).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fmtDay(System.currentTimeMillis()), color = DS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("Now", color = DS.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { scope.launch { h.animateScrollTo(((System.currentTimeMillis() - start - 1_200_000L) * pxPerMs).toInt().coerceAtLeast(0)) } }
                        .pointerHoverIcon(PointerIcon.Hand))
            }
            Row(Modifier.weight(1f).horizontalScroll(h)) {
                repeat(HOURS * 2) { k ->
                    Box(Modifier.width(PER_HOUR / 2).height(44.dp), contentAlignment = Alignment.CenterStart) {
                        Box(Modifier.width(1.dp).height(14.dp).background(DS.Line))
                        Text(fmtTime(start + k * 1_800_000L), color = DS.Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.streamId }) { c -> GuideRow(c, h, start, end, pxPerMs) }
            }
            // Line for now.
            val nowX = with(density) { ((System.currentTimeMillis() - start) * pxPerMs - h.value).toDp() }
            if (nowX > 0.dp) Box(Modifier.offset(x = COL_W + nowX).width(2.dp).fillMaxHeight().background(DS.Live))
        }
    }
}

@Composable
private fun GuideRow(c: Channel, h: ScrollState, start: Long, end: Long, pxPerMs: Float) {
    EnsureGuide(c)
    val density = LocalDensity.current
    val progs = Catalog.programs(c).filter { it.end > start && it.start < end }
    Row(Modifier.fillMaxWidth().height(ROW_H).border(0.5.dp, Color(0x0DFFFFFF)), verticalAlignment = Alignment.CenterVertically) {
        val (src, hovered) = rememberHover()
        Row(Modifier.width(COL_W).fillMaxHeight().background(if (hovered) Color(0x14FFFFFF) else Color.Transparent).hoverable(src)
            .clickable { Nav.play(Catalog.liveRequest(c)) }.pointerHoverIcon(PointerIcon.Hand).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LogoGlow(c.icon, Modifier.width(84.dp).fillMaxHeight().clip(RoundedCornerShape(10.dp)), 0.74f)
            Text("  " + cleanTitle(c.name), color = DS.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f))
            if (Store.isFavorite(c)) Icon(Icons.Default.Favorite, null, tint = DS.Accent, modifier = Modifier.size(12.dp))
        }
        Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(h)) {
            Box(Modifier.width(with(density) { ((end - start) * pxPerMs).toDp() }).fillMaxHeight()) {
                if (progs.isEmpty()) {
                    val x = with(density) { ((System.currentTimeMillis() - start) * pxPerMs).toDp() } - 60.dp
                    Row(Modifier.offset(x = x.coerceAtLeast(0.dp)).padding(vertical = 6.dp).width(PER_HOUR * 2).fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp)).background(DS.Accent.copy(alpha = 0.18f)).clickable { Nav.play(Catalog.liveRequest(c)) }
                        .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(DS.Live))
                        Text("  Live now", color = DS.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                progs.forEach { p ->
                    val x = with(density) { ((maxOf(p.start, start) - start) * pxPerMs).toDp() }
                    val w = with(density) { ((minOf(p.end, end) - maxOf(p.start, start)) * pxPerMs).toDp() } - 4.dp
                    val (ps, ph) = rememberHover()
                    Box(Modifier.offset(x = x + 2.dp).padding(vertical = 6.dp).width(w.coerceAtLeast(24.dp)).fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(when { p.isNow && ph -> DS.Accent.copy(alpha = 0.38f); p.isNow -> DS.Accent.copy(alpha = 0.24f); ph -> Color(0x26FFFFFF); else -> Color(0x12FFFFFF) })
                        .hoverable(ps).clickable { Nav.play(Catalog.liveRequest(c)) }.pointerHoverIcon(PointerIcon.Hand)) {
                        if (p.isNow) Box(Modifier.fillMaxHeight().fillMaxWidth(p.progress).background(DS.Accent.copy(alpha = 0.16f)))
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(p.title, color = DS.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (p.isNow) "Now · until ${fmtTime(p.end)}" else "${fmtTime(p.start)} – ${fmtTime(p.end)}", color = DS.Dim, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
