package com.dekstream.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Wide screens (tablet landscape, TV): a side rail.
 * Narrow screens (phone / tablet portrait): a bottom bar with the main tabs.
 */
@Composable
fun Shell(state: AppState) {
  Box(Modifier.fillMaxSize()) {
    AmbientBackground()
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val wide = maxWidth >= 720.dp
        if (wide) {
            if (Appearance.sidebarMode == 2) {
                // Auto-hide: the page uses the whole screen. Left at the page's left edge (or a tap on the
                // screen's edge) slides the menu in over it; it slides away when focus leaves it.
                var railOpen by remember { mutableStateOf(false) }
                val fm = androidx.compose.ui.platform.LocalFocusManager.current
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().onKeyEvent { e ->
                        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.DirectionLeft) {
                            if (!fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Left)) railOpen = true
                            true
                        } else false
                    }) { TabContent(state) }
                    Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(14.dp)
                        .pointerInput(Unit) { detectTapGestures { railOpen = true } })
                    AutoHideRail(state, railOpen, onClose = { railOpen = false })
                }
            } else Row(Modifier.fillMaxSize()) {
                SideRail(state)
                Box(Modifier.weight(1f).fillMaxHeight()) { TabContent(state) }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { TabContent(state) }
                BottomBar(state)
            }
        }
    }
  }
}

/**
 * Right from the side menu goes back to the item you left on the page (remembered by focusRing). If that item
 * is gone (scrolled away or a different tab), normal focus movement to the right takes over.
 */
@Composable
private fun Modifier.rightToPage(): Modifier {
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    return this.onPreviewKeyEvent { e ->
        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.DirectionRight) {
            val back = FocusMemory.lastItem?.get()?.let { fr -> runCatching { fr.requestFocus() }.isSuccess } == true
            if (!back) fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)
            true
        } else false
    }
}

@Composable
private fun TabContent(state: AppState) {
    when (state.tab) {
        Tab.Home -> HomeScreen(state)
        Tab.Live -> LiveScreen(state)
        Tab.Favorites -> FavoritesScreen(state)
        Tab.Discover -> DiscoverScreen(state)
        Tab.Guide -> GuideScreen(state)
        Tab.Movies -> VodBrowseScreen(state, isSeries = false)
        Tab.Series -> VodBrowseScreen(state, isSeries = true)
        Tab.Library -> MyLibraryScreen(state)
        Tab.Sports -> SportsScreen(state)
        Tab.Multiview -> MultiviewScreen()
        Tab.Search -> SearchScreen(state)
        Tab.Profile -> ProfileScreen(state)
        Tab.Settings -> SettingsScreen(state)
    }
}

/** Sidebar groups, HolyArrs style: unlabeled top group, then labeled sections. */
private val sidebarGroups: List<Pair<String?, List<Tab>>> = listOf(
    null to listOf(Tab.Home, Tab.Search),
    "Watch" to listOf(Tab.Live, Tab.Favorites, Tab.Guide, Tab.Sports, Tab.Multiview),
    "Library" to listOf(Tab.Discover, Tab.Movies, Tab.Series, Tab.Library),
    "Manage" to listOf(Tab.Settings),
)

private val RAIL_SLIM = 76.dp

/** Auto-hide menu: off screen until opened, then slides in over the page (only moved and faded, never re-laid out). */
@Composable
private fun AutoHideRail(state: AppState, open: Boolean, onClose: () -> Unit) {
    val ease = androidx.compose.animation.core.FastOutSlowInEasing
    val progress = androidx.compose.animation.core.animateFloatAsState(if (open) 1f else 0f,
        androidx.compose.animation.core.tween(if (open) 240 else 200, easing = ease), label = "rail")
    val shown by remember { derivedStateOf { progress.value > 0.001f } }
    if (!open && !shown) return
    val first = remember { FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(open) { if (open) { kotlinx.coroutines.delay(16); runCatching { first.requestFocus() } } else hadFocus = false }
    androidx.activity.compose.BackHandler(enabled = open) { fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Right); onClose() }
    val visible = visibleTabs()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }
            .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.45f to Color.Transparent)))
        Column(
            Modifier
                .graphicsLayer { translationX = -(1f - progress.value) * RAIL_OPEN.toPx() }
                .onFocusChanged { if (it.hasFocus) hadFocus = true else if (hadFocus) { hadFocus = false; onClose() } }
                .width(RAIL_OPEN + if (Ambient.on) 28.dp else 0.dp)
                .fillMaxHeight()
                .then(if (Ambient.on) Modifier.padding(14.dp).clip(GlassShape).background(Glass.Panel.copy(alpha = 0.9f)).border(1.dp, Glass.Edge, GlassShape)
                      else Modifier.background(if (DS.Light) Color(0xFFFAFAFB) else Appearance.palette.surface.copy(alpha = 0.98f)))
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            Box(Modifier.padding(start = 6.dp, bottom = 12.dp).height(34.dp), contentAlignment = Alignment.CenterStart) { BrandMark(26.dp, nameSize = 18) }
            if (Ambient.on) SidebarClock(Modifier.padding(start = 8.dp, bottom = 6.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                sidebarGroups.forEach { (label, tabs) ->
                    val shownTabs = tabs.filter { it in visible }
                    if (shownTabs.isEmpty()) return@forEach
                    if (label != null) Text(label, color = DS.TextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 10.dp, top = 16.dp, bottom = 6.dp))
                    shownTabs.forEach { t ->
                        Box((if (t == state.tab || (state.tab !in visible && t == shownTabs.first())) Modifier.focusRequester(first) else Modifier).rightToPage()) {
                            SidebarItem(t, state.tab == t, 1f, menuFocused = true) {
                                state.tab = t
                                fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)
                                onClose()
                            }
                        }
                    }
                }
            }
            com.dekstream.tv.DekStreamApp.instance.session?.let { s ->
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(12.dp)
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp).onFocusChanged { focused = it.isFocused }
                        .clip(shape).background(if (focused) DS.Invert else Color.Transparent)
                        .clickable { state.tab = Tab.Profile; onClose() }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(s.profile, 34.dp)
                    Column(Modifier.padding(start = 10.dp).weight(1f)) {
                        Text(s.profile.name, color = if (focused) DS.OnInvert else DS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(s.source.name, color = if (focused) DS.OnInvert.copy(alpha = 0.7f) else DS.TextDim, fontSize = 12.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
private val RAIL_OPEN = 228.dp

@Composable
private fun SideRail(state: AppState, overlay: Boolean = false) {
    var railFocused by remember { mutableStateOf(false) }
    val open = when (Appearance.sidebarMode) {
        1 -> false
        2 -> railFocused
        else -> !(state.tab == Tab.Discover && !railFocused) // Discover runs near full screen
    }
    // Smooth slide: width eases between the slim strip and the open menu; labels fade in after it widens.
    val ease = androidx.compose.animation.core.FastOutSlowInEasing
    val width by androidx.compose.animation.core.animateDpAsState(if (open) RAIL_OPEN else RAIL_SLIM,
        androidx.compose.animation.core.tween(280, easing = ease), label = "rail")
    val labels by androidx.compose.animation.core.animateFloatAsState(if (open) 1f else 0f,
        androidx.compose.animation.core.tween(if (open) 220 else 120, delayMillis = if (open) 80 else 0, easing = ease), label = "labels")
    val scrim by androidx.compose.animation.core.animateFloatAsState(if (overlay && open) 1f else 0f,
        androidx.compose.animation.core.tween(280, easing = ease), label = "scrim")
    val visible = visibleTabs()
    Box(Modifier.fillMaxHeight()) {
        // Soft shade over the page while the overlay menu is open.
        if (scrim > 0.01f) Box(Modifier.fillMaxHeight().width(RAIL_OPEN + 220.dp).graphicsLayer { alpha = scrim }
            .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent))))
        Row(Modifier.fillMaxHeight()) {
            Column(
                Modifier
                    .onFocusChanged { railFocused = it.hasFocus }
                    .width(width + if (Ambient.on) 28.dp else 0.dp)
                    .fillMaxHeight()
                    .then(if (Ambient.on) Modifier.padding(14.dp).clip(GlassShape).background(Glass.Panel).border(1.dp, Glass.Edge, GlassShape)
                          else Modifier.background(
                        if (DS.Light) Color(0xFFFAFAFB)
                        else if (overlay) Appearance.palette.surface.copy(alpha = 0.97f)
                        else Appearance.palette.surface.copy(alpha = 0.55f)
                    ))
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            ) {
                // Brand + collapse toggle
                Row(Modifier.fillMaxWidth().height(40.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (labels > 0.5f) {
                        Box(Modifier.graphicsLayer { alpha = (labels - 0.5f) * 2 }.padding(start = 6.dp)) { BrandMark(26.dp, nameSize = 18) }
                        Spacer(Modifier.weight(1f))
                    } else Spacer(Modifier.width(10.dp))
                    if (Appearance.sidebarMode != 2) {
                        val shape = RoundedCornerShape(10.dp)
                        Box(
                            Modifier.size(32.dp).focusRing(shape).clip(shape).background(DS.Card).border(1.dp, DS.Line, shape)
                                .clickable { Appearance.sidebarCollapsed = open },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(if (open) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                "Toggle sidebar", tint = DS.TextDim, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (Ambient.on && labels > 0.5f) SidebarClock(Modifier.graphicsLayer { alpha = (labels - 0.5f) * 2 }.padding(start = 8.dp, top = 2.dp, bottom = 4.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    sidebarGroups.forEach { (label, tabs) ->
                        val shown = tabs.filter { it in visible }
                        if (shown.isEmpty()) return@forEach
                        if (label != null) {
                            Box(Modifier.fillMaxWidth().height(34.dp), contentAlignment = Alignment.BottomStart) {
                                if (labels > 0.5f) Text(label, color = DS.TextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false,
                                    modifier = Modifier.graphicsLayer { alpha = (labels - 0.5f) * 2 }.padding(start = 10.dp, bottom = 6.dp))
                                else Box(Modifier.padding(start = 14.dp, bottom = 12.dp).width(24.dp).height(1.dp).background(DS.Line))
                            }
                        }
                        shown.forEach { t -> Box(Modifier.rightToPage()) { SidebarItem(t, state.tab == t, labels, menuFocused = railFocused) { state.tab = t } } }
                    }
                }
                // Profile card at the bottom
                com.dekstream.tv.DekStreamApp.instance.session?.let { s ->
                    var focused by remember { mutableStateOf(false) }
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp).onFocusChanged { focused = it.isFocused }
                            .clip(shape).background(if (focused) DS.Invert else if (state.tab == Tab.Profile) DS.Card else Color.Transparent)
                            .clickable { state.tab = Tab.Profile }.padding(start = 9.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(s.profile, 34.dp)
                        if (labels > 0.01f) Row(Modifier.weight(1f).graphicsLayer { alpha = labels }, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(s.profile.name, color = if (focused) DS.OnInvert else DS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, softWrap = false)
                                Text(s.source.name, color = if (focused) DS.OnInvert.copy(alpha = 0.7f) else DS.TextDim, fontSize = 12.sp, maxLines = 1,
                                    softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Default.UnfoldMore, null, tint = if (focused) DS.OnInvert else DS.TextDim, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            if (!Ambient.on) Box(Modifier.fillMaxHeight().width(1.dp).background(DS.Line))
        }
    }
}

@Composable
private fun SidebarItem(t: Tab, selected: Boolean, labels: Float, menuFocused: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val glass = Ambient.on
    val shape = if (glass) RoundedCornerShape(50) else RoundedCornerShape(10.dp)
    // Glass: the current page is a white pill while you're on the page; in the menu the white pill follows focus
    // and the current page keeps a faint one.
    val solid = focused || (glass && selected && !menuFocused)
    // Same layout open or closed (icon never moves), so the slide stays smooth; the label just fades.
    Row(
        Modifier
            .padding(vertical = 1.dp)
            .fillMaxWidth()
            .height(46.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(
                when {
                    solid -> DS.Invert
                    glass && selected -> Color.White.copy(alpha = 0.14f)
                    selected -> if (DS.Light) Color(0xFFEDEDF0) else Appearance.palette.surface2
                    else -> Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            t.icon, contentDescription = t.label,
            tint = when { solid -> DS.OnInvert; glass && selected -> Color.White; selected -> DS.Accent; else -> DS.TextDim },
            modifier = Modifier.size(20.dp),
        )
        if (labels > 0.01f) {
            Text(
                t.label, fontSize = 14.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                color = when { solid -> DS.OnInvert; else -> DS.Text },
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.padding(start = 14.dp).graphicsLayer { alpha = labels },
            )
        }
    }
}

private val bottomTabs = listOf(Tab.Home, Tab.Live, Tab.Guide, Tab.Movies, Tab.Series, Tab.Sports)

@Composable
private fun BottomBar(state: AppState) {
    // The less common tabs (Multiview, Search, Settings) live behind "More" on Home.
    NavigationBar(containerColor = DS.Surface) {
        bottomTabs.filter { it in visibleTabs() }.forEach { t ->
            NavigationBarItem(
                selected = state.tab == t,
                onClick = { state.tab = t },
                icon = { Icon(t.icon, contentDescription = t.label) },
                label = { Text(t.label, fontSize = 10.sp, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = DS.Accent,
                    selectedTextColor = DS.Text,
                    unselectedIconColor = DS.TextDim,
                    unselectedTextColor = DS.TextDim,
                    indicatorColor = DS.AccentSoft,
                ),
            )
        }
    }
}

/** Tabs for this playlist and profile (e.g. no Movies tab if the playlist doesn't load movies). */
fun visibleTabs(): List<Tab> {
    val session = com.dekstream.tv.DekStreamApp.instance.session
        ?: return Tab.entries.filter { it != Tab.Multiview || com.dekstream.tv.data.PlaybackPrefs.multiview }
    val src = session.source
    return Tab.entries.filter { t ->
        when (t) {
            Tab.Multiview -> src.loadLive && com.dekstream.tv.data.PlaybackPrefs.multiview
            Tab.Live, Tab.Guide, Tab.Favorites -> src.loadLive
            Tab.Movies -> src.loadMovies
            Tab.Series -> src.loadShows
            Tab.Library -> src.loadMovies || src.loadShows
            Tab.Discover -> false // addons are off for now; Discover's titles play through addons
            Tab.Settings -> true
            else -> true
        }
    }
}

private val GlassShape = RoundedCornerShape(28.dp)

/** Big clock at the top of the glass menu. */
@Composable
private fun SidebarClock(modifier: Modifier = Modifier) {
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(15_000) }
    }
    val time = remember(now / 60_000) { java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(now)) }
    val day = remember(now / 3_600_000) { java.text.SimpleDateFormat("EEE, MMM d", java.util.Locale.getDefault()).format(java.util.Date(now)) }
    Column(modifier) {
        Text(time, color = DS.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        Text(day, color = DS.TextDim, fontSize = 12.sp, maxLines = 1, softWrap = false)
    }
}
