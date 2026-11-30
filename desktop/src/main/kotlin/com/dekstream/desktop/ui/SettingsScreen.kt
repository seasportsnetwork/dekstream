package com.dekstream.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.dekstream.desktop.data.Catalog
import com.dekstream.desktop.data.League
import com.dekstream.desktop.data.M3UProvider
import com.dekstream.desktop.data.Source
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.data.Tmdb
import com.dekstream.desktop.data.XtreamProvider
import kotlinx.coroutines.launch

const val APP_VERSION = "1.0"

@Composable
fun SettingsScreen() {
    var editing by remember { mutableStateOf<Source?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pickLeagues by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = H_PAD, end = H_PAD, top = 26.dp, bottom = 40.dp).widthIn(max = 900.dp)) {
        Text("Settings", color = DS.Text, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)

        Section("Playlists") {
            Store.sources.forEach { s ->
                val on = Store.active?.id == s.id
                SettingRow(if (on) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, if (on) DS.Accent else DS.Dim, s.name,
                    (if (s.isXtream) "Xtream Codes" else "M3U link") + if (on) " · In use" else "", onClick = { Store.activeId = s.id; Store.save() }) {
                    RoundIcon(Icons.Default.Edit, 36.dp) { editing = s }
                    Spacer(Modifier.width(6.dp))
                    RoundIcon(Icons.Default.Delete, 36.dp) { Store.remove(s) }
                }
            }
            SettingRow(Icons.Default.Add, Color(0xFF30D158), "Add playlist", "Xtream Codes login or an M3U link", onClick = { adding = true })
            SettingRow(Icons.Default.Refresh, Color(0xFF0A84FF), "Reload playlist",
                if (Catalog.loading) "Loading…" else "${Catalog.channels.size} channels", onClick = { Catalog.ensure(Store.active, force = true) })
            val g = Catalog.guideUpdated
            SettingRow(Icons.Default.Schedule, Color(0xFF64D2FF), "Refresh TV guide",
                when { Catalog.guideLoading -> "Updating…"; g == 0L -> "Not loaded yet"; else -> "Updated ${fmtTime(g)} · ${Catalog.guideCoverage} channels with listings" },
                onClick = { Catalog.loadGuide() })
        }

        Section("Home & Sports") {
            SettingRow(Icons.Default.Star, Color(0xFFFFD60A), "Favorite teams",
                if (Store.favTeams.isEmpty()) "Open any game and star a team" else Store.favTeams.joinToString("  ·  ") { it.substringAfter(':') + " (" + it.substringBefore(':').uppercase() + ")" }) {
                if (Store.favTeams.isNotEmpty()) ActionButton("Clear", null) { Store.favTeams.clear(); Store.save() }
            }
            SettingRow(Icons.Default.SportsFootball, Color(0xFFFF453A), "Leagues",
                Store.leagues?.let { "${it.size} chosen" } ?: "All leagues", onClick = { pickLeagues = true })
        }

        Section("Appearance") {
            SettingRow(Icons.Default.CheckCircle, Color(0xFFBF5AF2), "Glass look", "Blurred art behind every screen, frosted panels") {
                Switch(Store.glass, { Store.glass = it; Store.save() }, colors = SwitchDefaults.colors(checkedTrackColor = DS.Accent))
            }
        }

        Section("Movie & show details") {
            var key by remember { mutableStateOf(Store.tmdbKey) }
            var status by remember { mutableStateOf<String?>(null) }
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text("A free TMDB key adds cast, trailers, reviews and Top 10 this week. Get one at themoviedb.org › Settings › API.",
                    color = DS.Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Field(key, { key = it }, "API key or Read Access Token", Modifier.weight(1f), secret = true)
                    Spacer(Modifier.width(10.dp))
                    ActionButton("Save & test", null, primary = true) {
                        status = "Checking…"
                        scope.launch {
                            val ok = Tmdb.test(key)
                            if (ok) { Store.tmdbKey = key.trim(); Store.save() }
                            status = if (ok) "✓ Key works" else "✗ TMDB didn't accept that key"
                        }
                    }
                }
                status?.let { Text(it, color = DS.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
            }
        }

        Section("Keyboard") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Space" to "Play / pause", "← →" to "Back / forward 10 seconds", "↑ ↓" to "Channel up / down (live TV)",
                    "F or F11" to "Full screen", "M" to "Mute", "Esc" to "Close the player / go back").forEach { (k, v) ->
                    Row { Text(k, color = DS.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.width(110.dp)); Text(v, color = DS.Dim, fontSize = 14.sp) }
                }
            }
        }
        Section("About") {
            var upd by remember { mutableStateOf<String?>(null) }
            SettingRow(Icons.Default.Refresh, Color(0xFF0A84FF), "Check for updates", upd ?: "DekTV for Windows ${com.dekstream.desktop.data.Updater.currentVersion}",
                onClick = { upd = "Checking…"; scope.launch { upd = if (com.dekstream.desktop.data.Updater.check(force = true) == null) "You're up to date" else null } })
        }
    }
    if (adding || editing != null) SourceDialog(editing) { adding = false; editing = null }
    if (pickLeagues) LeagueDialog { pickLeagues = false }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title, color = DS.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp, bottom = 10.dp))
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(6.dp)) { content() }
}

@Composable
private fun SettingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, title: String, sub: String? = null,
                       onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    val (src, hovered) = rememberHover()
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (hovered && onClick != null) Color(0x12FFFFFF) else Color.Transparent)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .hoverable(src).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = DS.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            sub?.let { Text(it, color = DS.Dim, fontSize = 13.sp) }
        }
        trailing()
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, secret: Boolean = false) {
    Box(modifier.height(44.dp).glass(RoundedCornerShape(12.dp)).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Text(hint, color = DS.Faint, fontSize = 14.sp)
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = DS.Text, fontSize = 14.sp), cursorBrush = SolidColor(DS.Accent),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SourceDialog(src: Source?, onClose: () -> Unit) {
    var name by remember { mutableStateOf(src?.name ?: "") }
    var xtream by remember { mutableStateOf(src?.isXtream ?: true) }
    var url by remember { mutableStateOf(src?.url ?: "") }
    var user by remember { mutableStateOf(src?.username ?: "") }
    var pass by remember { mutableStateOf(src?.password ?: "") }
    var epg by remember { mutableStateOf(src?.epgUrl ?: "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.width(520.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF1B1C22)).padding(26.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (src == null) "Add playlist" else "Edit playlist", color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Xtream Codes", xtream) { xtream = true }; Pill("M3U link", !xtream) { xtream = false } }
            Field(name, { name = it }, "Name (optional)", Modifier.fillMaxWidth())
            Field(url, { url = it }, if (xtream) "Server, e.g. http://host:port" else "Playlist link (.m3u)", Modifier.fillMaxWidth())
            if (xtream) { Field(user, { user = it }, "Username", Modifier.fillMaxWidth()); Field(pass, { pass = it }, "Password", Modifier.fillMaxWidth(), secret = true) }
            Field(epg, { epg = it }, "Guide (XMLTV) link, optional", Modifier.fillMaxWidth())
            error?.let { Text(it, color = DS.Live, fontSize = 13.sp) }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                ActionButton("Cancel", null) { onClose() }
                ActionButton(if (busy) "Checking…" else "Save", null, primary = true) {
                    if (busy || url.length < 8) return@ActionButton
                    val s = Source(src?.id ?: java.util.UUID.randomUUID().toString(), name.ifBlank { if (xtream) url.substringAfter("//").substringBefore(':').substringBefore('/') else "My playlist" },
                        if (xtream) "xtream" else "m3u", url.trim(), user.trim(), pass, epg.trim())
                    busy = true; error = null
                    scope.launch {
                        val ok = runCatching { if (xtream) XtreamProvider(s).login() else M3UProvider(s).liveCategories() }
                        busy = false
                        ok.onSuccess { Store.upsert(s); Store.activeId = s.id; Store.save(); Catalog.ensure(s, force = true); onClose() }
                            .onFailure { error = it.message ?: "Couldn't connect" }
                    }
                }
            }
        }
    }
}

/** Choose leagues and their order (Home scores and Sports). */
@Composable
private fun LeagueDialog(onClose: () -> Unit) {
    val order = remember { mutableStateListOf<String>().apply { val saved = Store.leagues ?: League.all.map { it.key }; addAll(saved + League.all.map { it.key }.filter { it !in saved }) } }
    val picked = remember { mutableStateListOf<String>().apply { addAll(Store.leagues ?: League.all.map { it.key }) } }
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.width(460.dp).height(620.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF1B1C22)).padding(22.dp)) {
            Text("Leagues", color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Tick the leagues you follow; arrows change the order.", color = DS.Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                order.forEachIndexed { i, k ->
                    val l = League.byKey(k) ?: return@forEachIndexed
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(k in picked, { if (it) picked += k else picked -= k }, colors = CheckboxDefaults.colors(checkedColor = DS.Accent))
                        Text(l.name, color = DS.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        RoundIcon(Icons.Default.KeyboardArrowUp, 30.dp) { if (i > 0) { order.removeAt(i); order.add(i - 1, k) } }
                        Spacer(Modifier.width(4.dp))
                        RoundIcon(Icons.Default.KeyboardArrowDown, 30.dp) { if (i < order.lastIndex) { order.removeAt(i); order.add(i + 1, k) } }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                ActionButton("Reset", null) { order.clear(); order.addAll(League.all.map { it.key }); picked.clear(); picked.addAll(order) }
                ActionButton("Done", null, primary = true) {
                    val chosen = order.filter { it in picked }
                    Store.leagues = if (chosen.isEmpty() || chosen == League.all.map { it.key }) null else chosen
                    Store.save(); onClose()
                }
            }
        }
    }
}
