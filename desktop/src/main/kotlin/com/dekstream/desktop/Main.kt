package com.dekstream.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.dekstream.desktop.data.Catalog
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.ui.AmbientBackground
import com.dekstream.desktop.ui.DS
import com.dekstream.desktop.ui.DekTheme
import com.dekstream.desktop.ui.GameDetailScreen
import com.dekstream.desktop.ui.HomeScreen
import com.dekstream.desktop.ui.LibraryScreen
import com.dekstream.desktop.ui.LiveScreen
import com.dekstream.desktop.ui.MovieDetailScreen
import com.dekstream.desktop.ui.Nav
import com.dekstream.desktop.ui.PlayerScreen
import com.dekstream.desktop.ui.Route
import com.dekstream.desktop.ui.SeriesDetailScreen
import com.dekstream.desktop.ui.SettingsScreen
import com.dekstream.desktop.ui.SportsScreen
import com.dekstream.desktop.ui.Tab
import com.dekstream.desktop.ui.VodGridScreen
import com.dekstream.desktop.ui.rememberHover
import kotlinx.coroutines.delay

fun main() {
    Store.load()
    application {
        val state = rememberWindowState(size = DpSize(1440.dp, 900.dp),
            placement = if (System.getenv("DEKTV_SMOKE") != null) WindowPlacement.Maximized else WindowPlacement.Floating)
        Window(
            onCloseRequest = { Store.save(); exitApplication() },
            state = state,
            title = "DekTV",
            icon = painterResource("icon.png"),
            onPreviewKeyEvent = { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when {
                    e.key == Key.F11 -> { state.placement = if (state.placement == WindowPlacement.Fullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen; true }
                    Nav.playing != null -> com.dekstream.desktop.ui.PlayerKeys.handle(e) { state.placement = if (state.placement == WindowPlacement.Fullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen }
                    e.key == Key.Escape -> Nav.back()
                    else -> false
                }
            },
        ) {
            window.minimumSize = java.awt.Dimension(1000, 640)
            com.dekstream.desktop.ui.fullscreenToggle = { state.placement = if (state.placement == WindowPlacement.Fullscreen) WindowPlacement.Floating else WindowPlacement.Fullscreen }
            DekTheme { App() }
        }
    }
}

/** CI smoke test only: DEKTV_SMOKE=live|player|sports opens that screen so the build can be screenshotted. */
private val smoke = System.getenv("DEKTV_SMOKE")

@Composable
fun App() {
    coil3.compose.setSingletonImageLoaderFactory { ctx ->
        coil3.ImageLoader.Builder(ctx)
            .components { add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { com.dekstream.desktop.data.Net.client })) }
            .build()
    }
    LaunchedEffect(Store.active) { Catalog.ensure(Store.active) }
    LaunchedEffect(Catalog.channels.size) {
        if (smoke == null || Catalog.channels.isEmpty()) return@LaunchedEffect
        when (smoke) {
            "live" -> { com.dekstream.desktop.ui.LiveState.group = "__all"; Nav.go(Tab.Live) }
            "list" -> { com.dekstream.desktop.ui.LiveState.group = "__all"; com.dekstream.desktop.ui.LiveState.guideView = false; Nav.go(Tab.Live) }
            "sports" -> Nav.go(Tab.Sports)
            "settings" -> Nav.go(Tab.Settings)
            "player" -> Nav.play(Catalog.liveRequest(Catalog.channels.first()))
        }
    }
    // Refresh the guide every few hours while the app is open.
    LaunchedEffect(Unit) { while (true) { delay(30 * 60_000L); Catalog.refreshGuideIfStale() } }
    Box(Modifier.fillMaxSize()) {
        AmbientBackground()
        Row(Modifier.fillMaxSize()) {
            Sidebar()
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val top = Nav.stack.lastOrNull()
                AnimatedContent(top ?: Nav.tab, transitionSpec = { fadeIn() togetherWith fadeOut() }) { s ->
                    when (s) {
                        is Route.MovieDetail -> MovieDetailScreen(s.vod)
                        is Route.SeriesDetail -> SeriesDetailScreen(s.series)
                        is Route.GameDetail -> GameDetailScreen(s.game)
                        Tab.Home -> HomeScreen()
                        Tab.Live -> LiveScreen()
                        Tab.Sports -> SportsScreen()
                        Tab.Movies -> VodGridScreen(series = false)
                        Tab.Series -> VodGridScreen(series = true)
                        Tab.Library -> LibraryScreen()
                        Tab.Settings -> SettingsScreen()
                        else -> {}
                    }
                }
            }
        }
        Nav.playing?.let { PlayerScreen(it) }
    }
}

/** Floating frosted side menu with the clock on top and a white pill for the current page. */
@Composable
fun Sidebar() {
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(15_000) } }
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.padding(14.dp).width(232.dp).fillMaxHeight().clip(shape)
            .background(if (Store.glass) Color(0x991C1E24) else Color(0xFF15161B), shape)
            .padding(horizontal = 12.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
            androidx.compose.foundation.Image(painterResource("icon.png"), null, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
            Text("  DekTV", color = DS.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.padding(start = 10.dp, top = 18.dp, bottom = 14.dp)) {
            Text(java.text.SimpleDateFormat("h:mm").format(java.util.Date(now)), color = DS.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Text(java.text.SimpleDateFormat("EEE, MMM d").format(java.util.Date(now)), color = DS.Dim, fontSize = 13.sp)
        }
        Tab.entries.filter { it != Tab.Settings }.forEach { SideItem(it) }
        Spacer(Modifier.weight(1f))
        SideItem(Tab.Settings)
    }
}

@Composable
private fun SideItem(t: Tab) {
    val on = Nav.tab == t
    val (src, hovered) = rememberHover()
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).height(44.dp).clip(shape)
            .background(when { on -> Color.White; hovered -> Color(0x1AFFFFFF); else -> Color.Transparent }, shape)
            .hoverable(src).clickable { Nav.go(t) }.pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(t.icon, null, tint = if (on) Color.Black else DS.Dim, modifier = Modifier.size(21.dp))
        Text("   " + t.label, color = if (on) Color.Black else DS.Text, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
    }
}
