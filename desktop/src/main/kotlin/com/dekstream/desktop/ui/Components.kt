package com.dekstream.desktop.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.dekstream.desktop.data.Catalog
import com.dekstream.desktop.data.Channel
import com.dekstream.desktop.data.NetworkLogos
import com.dekstream.desktop.data.Program
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.data.cleanTitle

@Composable
fun Img(url: String?, modifier: Modifier = Modifier, fit: Boolean = false, alpha: Float = 1f) {
    if (url.isNullOrBlank()) { Box(modifier.background(if (fit) Color.Transparent else DS.Panel)); return }
    AsyncImage(url, null, modifier, contentScale = if (fit) ContentScale.Fit else ContentScale.Crop, alpha = alpha)
}

/** Blurred art behind the whole app, fading between pictures; a soft accent glow when there's none. */
@Composable
fun AmbientBackground() {
    Box(Modifier.fillMaxSize().background(DS.Bg)) {
        if (!Store.glass) return@Box
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(DS.Accent.copy(alpha = 0.18f), Color.Transparent), radius = 1600f)))
        Crossfade(Ambient.image, animationSpec = tween(800)) { url ->
            if (url != null) Img(url, Modifier.fillMaxSize().blur(70.dp), alpha = 0.75f)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x66000000), Color(0x99000000), Color(0xD9000000)))))
    }
}

/** A channel's logo, whole and centred, over a soft glow of its own colours. */
@Composable
fun LogoGlow(url: String?, modifier: Modifier = Modifier, scale: Float = 0.62f) {
    Box(modifier.background(Color(0xFF23252B)), contentAlignment = Alignment.Center) {
        if (url != null) {
            Img(url, Modifier.fillMaxSize().blur(28.dp), alpha = 0.8f)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x10000000), Color(0x66000000)))))
            Img(url, Modifier.fillMaxWidth(scale).fillMaxHeight(0.56f), fit = true)
        } else Icon(Icons.Default.LiveTv, null, tint = DS.Faint, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, action: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, color = DS.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, color = DS.Dim, fontSize = 13.sp)
        }
        if (action != null && onAction != null) {
            Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onAction).pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(action, color = DS.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = DS.Accent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Capsule button; `selected` turns it solid white. */
@Composable
fun Pill(text: String, selected: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val (src, hovered) = rememberHover()
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape)
            .background(when { selected -> Color.White; hovered -> DS.PanelStrong; else -> DS.Panel }, shape)
            .border(1.dp, if (selected) Color.Transparent else DS.Edge, shape)
            .hoverable(src).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = if (selected) Color.Black else DS.Text, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(7.dp)) }
        Text(text, color = if (selected) Color.Black else DS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Big primary (white) or secondary (glass) action button. */
@Composable
fun ActionButton(text: String, icon: ImageVector?, primary: Boolean = false, onClick: () -> Unit) {
    val (src, hovered) = rememberHover()
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.height(48.dp).clip(shape)
            .background(if (primary) (if (hovered) Color(0xFFE8E8EA) else Color.White) else (if (hovered) DS.PanelStrong else DS.Panel), shape)
            .border(1.dp, if (primary) Color.Transparent else DS.Edge, shape)
            .hoverable(src).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        val fg = if (primary) Color.Black else DS.Text
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ProgressLine(f: Float, modifier: Modifier = Modifier, color: Color = Color.White, track: Color = Color(0x40FFFFFF), height: Dp = 4.dp) {
    Box(modifier.height(height).clip(RoundedCornerShape(height)).background(track)) {
        Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

@Composable
fun LiveTag() {
    Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(DS.Live).padding(horizontal = 6.dp, vertical = 2.dp))
}

/** Keeps a channel's listings filled in (asks the provider when the full guide doesn't cover it). */
@Composable
fun EnsureGuide(c: Channel) { LaunchedEffect(c.streamId) { Catalog.ensureShort(c) } }

/** Channel card: logo art with LIVE and programme progress; name and what's on underneath. */
@Composable
fun ChannelCard(c: Channel, width: Dp, onClick: () -> Unit) {
    EnsureGuide(c)
    val now = Catalog.now(c)
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.width(width).hoverLift().clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).border(1.dp, DS.Edge, shape)) {
            LogoGlow(c.icon, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) { LiveTag() }
            if (now != null) ProgressLine(now.progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp))
        }
        Text(cleanTitle(c.name), color = DS.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp, start = 2.dp))
        Text(now?.let { "${it.title} · until ${fmtTime(it.end)}" } ?: "Live now", color = DS.Dim, fontSize = 13.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp))
    }
}

/** One channel row with now (and progress) and next. */
@Composable
fun NowNextStrip(c: Channel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    EnsureGuide(c)
    val now = Catalog.now(c); val next = Catalog.next(c)
    val (src, hovered) = rememberHover()
    val shape = RoundedCornerShape(16.dp)
    Row(modifier.fillMaxWidth().height(72.dp).hoverable(src).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
        verticalAlignment = Alignment.CenterVertically) {
        LogoGlow(c.icon, Modifier.width(124.dp).fillMaxHeight().clip(shape), scale = 0.72f)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).fillMaxHeight().clip(shape).background(if (hovered) Color(0xD9234641) else Color(0xB31C3B37))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(now?.progress ?: 0f).background(Color(0x12FFFFFF)))
            Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 16.dp)) {
                Text(cleanTitle(c.name) + (now?.let { "  ${fmtTime(it.start)}" } ?: ""), color = DS.Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(now?.title ?: "Live now", color = DS.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (next != null) {
            Spacer(Modifier.width(8.dp))
            Column(Modifier.width(260.dp).fillMaxHeight().clip(shape).background(Color(0xB33A1D37)).padding(horizontal = 16.dp), verticalArrangement = Arrangement.Center) {
                Text("Next · ${fmtTime(next.start)}", color = DS.Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(next.title, color = DS.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Poster tile (2:3) with title. */
@Composable
fun PosterCard(title: String, image: String?, width: Dp, sub: String? = null, progress: Float? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.width(width).hoverLift(1.04f).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape).background(DS.Panel).border(1.dp, DS.Edge, shape)) {
            Img(image, Modifier.fillMaxSize())
            if (progress != null) ProgressLine(progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp), color = DS.Accent)
        }
        Text(cleanTitle(title), color = DS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp))
        if (sub != null) Text(sub, color = DS.Dim, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
    }
}

private object LogoTone {
    val light = mutableStateMapOf<String, Boolean>()
    fun measure(url: String, img: coil3.Image) {
        if (light.containsKey(url)) return
        val bmp = (img as? BitmapImage)?.bitmap ?: run { light[url] = false; return }
        runCatching {
            val w = bmp.width; val h = bmp.height
            var opaque = 0; var white = 0; var total = 0
            val stepX = maxOf(1, w / 32); val stepY = maxOf(1, h / 32)
            for (y in 0 until h step stepY) for (x in 0 until w step stepX) {
                total++
                val c = bmp.getColor(x, y)
                val a = (c ushr 24) and 0xFF
                if (a < 50) continue
                opaque++
                val r = ((c shr 16) and 0xFF) / 255.0; val g = ((c shr 8) and 0xFF) / 255.0; val b = (c and 0xFF) / 255.0
                if (0.299 * r + 0.587 * g + 0.114 * b > 0.82 && maxOf(r, g, b) - minOf(r, g, b) < 0.18) white++
            }
            light[url] = opaque > 0 && white >= opaque * 0.3 && opaque < total * 0.85
        }.onFailure { light[url] = false }
    }
}

/** The network a game is on: its logo from the playlist (dark chip for white logos), drawn ESPN+, or a label. */
@Composable
fun NetworkBadge(name: String) {
    val v = NetworkLogos.version
    val key = remember(name) { name.lowercase().replace("+", "plus").filter { it.isLetterOrDigit() } }
    if (key == "espnplus") {
        Row(Modifier.clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.92f)).padding(horizontal = 5.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("ESPN", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, letterSpacing = (-0.3).sp)
            Text("+", color = Color(0xFFF0B323), fontSize = 12.sp, fontWeight = FontWeight.Black)
        }
        return
    }
    val logo = remember(name, v) { NetworkLogos.logo(name) }
    if (logo == null) {
        Text(name, color = DS.Dim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        return
    }
    val light = LogoTone.light[logo] == true
    val ctx = LocalPlatformContext.current
    val req = remember(logo) { ImageRequest.Builder(ctx).data(logo).build() }
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(if (light) Color(0xE6202228) else Color.White.copy(alpha = 0.92f))
        .then(if (light) Modifier.border(0.5.dp, Color(0x33FFFFFF), RoundedCornerShape(4.dp)) else Modifier)
        .padding(horizontal = 5.dp, vertical = 2.dp)) {
        AsyncImage(req, name, Modifier.height(13.dp).widthIn(max = 44.dp), contentScale = ContentScale.Fit,
            onSuccess = { LogoTone.measure(logo, it.result.image) })
    }
}

@Composable
fun EmptyNote(title: String, message: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = DS.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(message, color = DS.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

fun programProgress(p: Program?) = p?.progress ?: 0f
