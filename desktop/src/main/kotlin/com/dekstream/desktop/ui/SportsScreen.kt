package com.dekstream.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dekstream.desktop.data.Catalog
import com.dekstream.desktop.data.Game
import com.dekstream.desktop.data.Sports
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.data.Team
import kotlinx.coroutines.delay

fun hexColor(s: String?): Color? = s?.trim()?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SportsScreen() {
    val leagues = leaguesChosen()
    var league by remember { mutableStateOf(leagues.firstOrNull()) }
    var offset by remember { mutableIntStateOf(0) }
    var games by remember { mutableStateOf<List<Game>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val l = league ?: return
    LaunchedEffect(l, offset) {
        loading = true
        while (true) {
            games = Sports.scoreboard(l, Sports.day(System.currentTimeMillis() + offset * 86_400_000L))
            loading = false
            delay(if (games.any { it.isLive }) 30_000 else 300_000)
        }
    }
    val live = Store.favFirst(games.filter { it.isLive })
    val up = Store.favFirst(games.filter { it.state == "pre" }.sortedBy { it.start })
    val fin = Store.favFirst(games.filter { it.state == "post" })
    val featured = live.firstOrNull() ?: up.firstOrNull() ?: fin.firstOrNull()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 26.dp, bottom = 40.dp)) {
        Text("Sports", color = DS.Text, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = H_PAD))
        Spacer(Modifier.height(16.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = H_PAD), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            leagues.forEach { x -> Pill(x.short, x == l) { league = x } }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = H_PAD), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (o in -3..7) {
                val ms = System.currentTimeMillis() + o * 86_400_000L
                val on = o == offset
                val (src, hovered) = rememberHover()
                Column(Modifier.width(62.dp).height(64.dp).clip(RoundedCornerShape(16.dp))
                    .background(when { on -> Color.White; hovered -> DS.PanelStrong; else -> DS.Panel }).border(1.dp, if (on) Color.Transparent else DS.Edge, RoundedCornerShape(16.dp))
                    .hoverable(src).clickable { offset = o }.pointerHoverIcon(PointerIcon.Hand),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(if (o == 0) "TODAY" else java.text.SimpleDateFormat("EEE").format(java.util.Date(ms)).uppercase(),
                        color = if (on) Color.Black.copy(alpha = 0.7f) else DS.Dim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(java.text.SimpleDateFormat("d").format(java.util.Date(ms)), color = if (on) Color.Black else DS.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        when {
            loading && games.isEmpty() -> EmptyNote("Loading…", "Getting ${l.short} games")
            games.isEmpty() -> EmptyNote("No ${l.short} games ${if (offset == 0) "today" else "on " + fmtDay(System.currentTimeMillis() + offset * 86_400_000L)}", "Pick another day or league.")
            else -> {
                featured?.let { FeaturedGame(it, Modifier.padding(horizontal = H_PAD)) }
                listOf("Live" to live, "Coming up" to up, "Final" to fin).forEach { (title, list0) ->
                    val list = list0.filter { it != featured }
                    if (list.isNotEmpty()) {
                        Text(title, color = DS.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = H_PAD, top = 28.dp, bottom = 12.dp))
                        FlowRow(Modifier.padding(horizontal = H_PAD), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), maxItemsInEachRow = 3) {
                            list.forEach { g -> GameTile(g, Modifier.weight(1f)) }
                            repeat((3 - list.size % 3) % 3) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** Big card for the top game, washed in both teams' colours. */
@Composable
fun FeaturedGame(g: Game, modifier: Modifier = Modifier) {
    val a = hexColor(g.away.color) ?: DS.Accent; val h = hexColor(g.home.color) ?: Color(0xFF4B4BC8)
    val shape = RoundedCornerShape(28.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(a.copy(alpha = 0.85f), h.copy(alpha = 0.85f))))
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x66000000)))).border(1.dp, Color(0x33FFFFFF), shape)
        .clickable { Nav.push(Route.GameDetail(g)) }.pointerHoverIcon(PointerIcon.Hand).padding(28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (g.isLive) LiveTag() else Text(if (g.state == "pre") "UP NEXT" else "FINAL", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)).padding(horizontal = 10.dp, vertical = 4.dp))
            Text(g.league.short, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)).padding(horizontal = 10.dp, vertical = 4.dp))
            Spacer(Modifier.weight(1f))
            g.broadcasts.firstOrNull()?.let { NetworkBadge(it) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            BigTeam(g.away, Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                if (g.state == "pre") {
                    Text(fmtTime(g.start), color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
                    Text(fmtDay(g.start), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
                } else {
                    Text("${g.away.score ?: 0}  –  ${g.home.score ?: 0}", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.ExtraBold)
                    Text(g.detail, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            BigTeam(g.home, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BigTeam(t: Team, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(Color(0x22FFFFFF)), contentAlignment = Alignment.Center) { Img(t.logo, Modifier.size(70.dp), fit = true) }
        Text(t.short, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        t.record?.let { Text(it, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp) }
    }
}

@Composable
fun GameDetailScreen(g: Game) {
    val chans = remember(g, Catalog.channels.size) { Sports.channelsFor(g) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(H_PAD)) {
        BackRow("${g.away.abbr} @ ${g.home.abbr}")
        FeaturedGame(g)
        Text("Favorite teams", color = DS.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 24.dp, bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(g.away, g.home).forEach { t ->
                val on = Store.isFavTeam(g.league, t)
                Pill((if (on) "★  " else "☆  ") + t.name, on) { Store.toggleFavTeam(g.league, t) }
            }
        }
        Text("Favorite teams' games are highlighted and shown first on Home and in Sports.", color = DS.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        if (g.broadcasts.isNotEmpty()) Text("On TV: " + g.broadcasts.joinToString(" · "), color = DS.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 18.dp))
        Text(if (chans.isEmpty()) "No matching channels found in your playlist" else "Watch on", color = DS.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 24.dp, bottom = 12.dp))
        chans.forEach { c -> NowNextStrip(c, { Nav.play(Catalog.liveRequest(c)) }, Modifier.padding(bottom = 10.dp)) }
    }
}

@Composable
fun BackRow(title: String) {
    Row(Modifier.padding(bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.AutoMirrored.Filled.ArrowBack) { Nav.back() }
        Text("   $title", color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Start)
    }
}
