package com.dekstream.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dekstream.desktop.data.Catalog
import com.dekstream.desktop.data.PlayRequest
import com.dekstream.desktop.data.ResumePoint
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.data.cleanTitle
import kotlinx.coroutines.delay
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallbackAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import java.io.File
import java.nio.ByteBuffer

data class Track(val id: Int, val name: String)

/** libVLC wrapped for Compose: frames are copied into an image the UI draws, so controls can sit on top. */
class Vlc {
    var frame by mutableStateOf<ImageBitmap?>(null); private set
    var playing by mutableStateOf(false); private set
    var buffering by mutableStateOf(true); private set
    var error by mutableStateOf<String?>(null)
    var time by mutableLongStateOf(0L); private set
    var length by mutableLongStateOf(0L); private set
    var height by mutableIntStateOf(0); private set
    var audio by mutableStateOf<List<Track>>(emptyList()); private set
    var subs by mutableStateOf<List<Track>>(emptyList()); private set
    var audioSel by mutableIntStateOf(-1); private set
    var subSel by mutableIntStateOf(-1); private set
    var muted by mutableStateOf(false); private set
    var volume by mutableIntStateOf(Store.volume); private set
    var rate by mutableFloatStateOf(1f); private set
    /** Resolution, HDR, audio format… of what is playing. */
    var tags by mutableStateOf<List<String>>(emptyList()); private set
    var name = ""

    private var factory: MediaPlayerFactory? = null
    private var mp: EmbeddedMediaPlayer? = null
    private var w = 0; private var h = 0
    private var bytes = ByteArray(0)

    companion object {
        /** Finds libVLC: the copy shipped inside the app first, then an installed VLC. */
        fun prepareNatives(): Boolean {
            val res = System.getProperty("compose.application.resources.dir")
            if (res != null && File(res, "libvlc.dll").exists()) {
                com.sun.jna.NativeLibrary.addSearchPath("libvlc", res)
                com.sun.jna.NativeLibrary.addSearchPath("libvlccore", res)
                return true
            }
            return NativeDiscovery().discover()
        }
    }

    fun start(): Boolean {
        if (mp != null) return true
        return try {
            prepareNatives()
            val f = MediaPlayerFactory("--no-video-title-show", "--quiet", "--no-osd", "--avcodec-hw=any")
            val p = f.mediaPlayers().newEmbeddedMediaPlayer()
            val surface = f.videoSurfaces().newVideoSurface(object : BufferFormatCallbackAdapter() {
                override fun getBufferFormat(sourceWidth: Int, sourceHeight: Int): BufferFormat {
                    // Cap the copy at 1080p; VLC scales bigger video down for us.
                    val scale = minOf(1f, 1920f / sourceWidth.coerceAtLeast(1), 1080f / sourceHeight.coerceAtLeast(1))
                    w = (sourceWidth * scale).toInt().coerceAtLeast(2); h = (sourceHeight * scale).toInt().coerceAtLeast(2)
                    bytes = ByteArray(w * h * 4)
                    height = sourceHeight
                    return RV32BufferFormat(w, h)
                }
            }, object : RenderCallback {
                override fun display(mediaPlayer: MediaPlayer, nativeBuffers: Array<ByteBuffer>, bufferFormat: BufferFormat) {
                    val b = nativeBuffers[0]; b.rewind()
                    if (b.remaining() < bytes.size) return
                    b.get(bytes)
                    val img = org.jetbrains.skia.Image.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bytes, w * 4)
                    frame = img.toComposeImageBitmap()
                }
            }, true)
            p.videoSurface().set(surface)
            p.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
                override fun playing(mediaPlayer: MediaPlayer) { playing = true; buffering = false; error = null; loadTracks() }
                override fun paused(mediaPlayer: MediaPlayer) { playing = false }
                override fun stopped(mediaPlayer: MediaPlayer) { playing = false }
                override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) { buffering = newCache < 100f }
                override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) { time = newTime; if (buffering) buffering = false }
                override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) { length = newLength }
                override fun error(mediaPlayer: MediaPlayer) { error = "This stream couldn't be played."; buffering = false }
                override fun finished(mediaPlayer: MediaPlayer) { playing = false }
                override fun elementaryStreamAdded(mediaPlayer: MediaPlayer, type: uk.co.caprica.vlcj.media.TrackType, id: Int) { loadTracks() }
            })
            p.audio().setVolume(volume)
            factory = f; mp = p
            true
        } catch (t: Throwable) {
            error = "Video components are missing. Reinstall DekTV, or install VLC from videolan.org."
            false
        }
    }

    fun play(url: String, live: Boolean, startMs: Long, title: String = "") {
        if (!start()) return
        name = title
        tags = mediaLabels(0, "", "", 0, 0.0, title)
        error = null; buffering = true; time = 0; length = 0; audio = emptyList(); subs = emptyList(); frame = null
        val opts = mutableListOf(":network-caching=${if (live) 2500 else 1500}", ":http-user-agent=DekTV Windows", ":http-reconnect")
        if (!live && startMs > 5000) opts += ":start-time=${startMs / 1000}"
        mp?.media()?.play(url, *opts.toTypedArray())
        mp?.controls()?.setRate(rate)
    }

    private fun loadTracks() {
        val p = mp ?: return
        runCatching {
            val info = p.media().info()
            val v = info?.videoTracks()?.firstOrNull()
            val a = info?.audioTracks()?.firstOrNull()
            tags = mediaLabels(
                height = v?.let { minOf(it.width(), it.height()) }?.takeIf { it > 0 } ?: height,
                videoCodec = (v?.codecName() ?: "") + " " + (v?.codecDescription() ?: ""),
                audioCodec = (a?.codecName() ?: "") + " " + (a?.codecDescription() ?: ""),
                channels = a?.channels() ?: 0, fps = v?.let { if (it.frameRateBase() > 0) it.frameRate().toDouble() / it.frameRateBase() else 0.0 } ?: 0.0,
                name = name,
            )
        }
        audio = p.audio().trackDescriptions().filter { it.id() >= 0 }.map { Track(it.id(), it.description()) }
        subs = p.subpictures().trackDescriptions().filter { it.id() >= 0 }.map { Track(it.id(), it.description()) }
        audioSel = p.audio().track(); subSel = p.subpictures().track()
    }

    fun toggle() { mp?.controls()?.pause() }
    fun seek(ms: Long) { mp?.controls()?.setTime(ms.coerceIn(0, if (length > 0) length - 1000 else Long.MAX_VALUE)); time = ms }
    fun skip(ms: Long) = seek(time + ms)
    fun setVol(v: Int) { volume = v.coerceIn(0, 150); mp?.audio()?.setVolume(volume); Store.volume = volume; if (muted && v > 0) toggleMute() }
    fun toggleMute() { muted = !muted; mp?.audio()?.isMute = muted }
    fun selectAudio(id: Int) { mp?.audio()?.setTrack(id); audioSel = id }
    fun selectSub(id: Int) { mp?.subpictures()?.setTrack(id); subSel = id }
    fun setSpeed(r: Float) { rate = r; mp?.controls()?.setRate(r) }
    fun stop() { mp?.controls()?.stop() }
    fun release() { runCatching { mp?.controls()?.stop(); mp?.release(); factory?.release() }; mp = null; factory = null }
}

/** Keyboard shortcuts while the player is open. */
object PlayerKeys {
    var actions: Map<Key, () -> Unit> = emptyMap()
    fun handle(e: KeyEvent, fullscreen: () -> Unit): Boolean {
        if (e.key == Key.F) { fullscreen(); return true }
        val a = actions[e.key] ?: return false
        a(); return true
    }
}

private val blankCursor by lazy {
    PointerIcon(java.awt.Toolkit.getDefaultToolkit().createCustomCursor(java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB), java.awt.Point(0, 0), "blank"))
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(start: PlayRequest) {
    var req by remember { mutableStateOf(start) }
    val vlc = remember { Vlc() }
    var controls by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var fill by remember { mutableStateOf(false) }
    var showChannels by remember { mutableStateOf(false) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    val live = req.isLive
    val zapList = remember(req.channel?.categoryId) { req.channel?.let { c -> Catalog.channels(c.categoryId).ifEmpty { listOf(c) } } ?: emptyList() }

    fun close() { saveResume(req, vlc); vlc.release(); Nav.playing = null }
    fun switchTo(c: com.dekstream.desktop.data.Channel) { Store.watched(c); req = Catalog.liveRequest(c) }
    fun zap(step: Int) {
        val c = req.channel ?: return
        val i = zapList.indexOfFirst { it.streamId == c.streamId }.takeIf { it >= 0 } ?: return
        switchTo(zapList[(i + step + zapList.size) % zapList.size])
    }

    LaunchedEffect(req.url) { vlc.play(req.url, req.isLive, req.startAt, req.title + " " + (req.channel?.name ?: "")) }
    DisposableEffect(Unit) { onDispose { vlc.release() } }
    // Hide the controls (and cursor) after a few quiet seconds.
    LaunchedEffect(touch, vlc.playing) { controls = true; delay(3500); if (vlc.playing && scrub == null && !showChannels && System.getenv("DEKTV_SMOKE") == null) controls = false }
    // Save the spot in movies and episodes.
    LaunchedEffect(req.resumeKey) { while (req.resumeKey != null) { delay(5000); saveResume(req, vlc) } }
    req.channel?.let { EnsureGuide(it) }
    PlayerKeys.actions = mapOf(
        Key.Spacebar to { vlc.toggle(); touch++ },
        Key.DirectionLeft to { if (!live) vlc.skip(-10_000); touch++ },
        Key.DirectionRight to { if (!live) vlc.skip(10_000); touch++ },
        Key.DirectionUp to { if (live) zap(-1) else vlc.setVol(vlc.volume + 10); touch++ },
        Key.DirectionDown to { if (live) zap(1) else vlc.setVol(vlc.volume - 10); touch++ },
        Key.M to { vlc.toggleMute(); touch++ },
        Key.Escape to { close() },
    )

    val now = req.channel?.let { Catalog.now(it) }
    val next = req.channel?.let { Catalog.next(it) }
    Box(Modifier.fillMaxSize().background(Color.Black)
        .onPointerEvent(PointerEventType.Move) { touch++ }
        .pointerHoverIcon(if (controls) PointerIcon.Default else blankCursor)
        .clickable(remember { MutableInteractionSource() }, null) { if (controls) vlc.toggle(); touch++ }) {
        vlc.frame?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = if (fill) ContentScale.Crop else ContentScale.Fit) }
        if (vlc.buffering && vlc.error == null) CircularProgressIndicator(Modifier.align(Alignment.Center).size(48.dp), color = Color.White, strokeWidth = 3.dp)

        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xB3000000), 0.25f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color(0xF0000000))))
                // Top bar
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ctrl(Icons.AutoMirrored.Filled.ArrowBack) { close() }
                    Spacer(Modifier.weight(1f))
                    if (live && zapList.size > 1) { Ctrl(Icons.Default.KeyboardArrowUp) { zap(-1); touch++ }; Spacer(Modifier.width(10.dp)); Ctrl(Icons.Default.KeyboardArrowDown) { zap(1); touch++ }; Spacer(Modifier.width(10.dp)) }
                    Row(Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(Color(0x24FFFFFF)).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ctrl(if (vlc.muted || vlc.volume == 0) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, flat = true) { vlc.toggleMute(); touch++ }
                        Slider(if (vlc.muted) 0f else vlc.volume.toFloat(), { vlc.setVol(it.toInt()); touch++ }, valueRange = 0f..150f, modifier = Modifier.width(130.dp),
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0x44FFFFFF)))
                        Spacer(Modifier.width(8.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Ctrl(Icons.Default.Fullscreen) { fullscreenToggle(); touch++ }
                }
                // Bottom
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f).padding(end = 24.dp)) {
                            val ch = req.channel
                            if (ch != null) Row(verticalAlignment = Alignment.CenterVertically) {
                                if (ch.icon != null) {
                                    Box(Modifier.height(38.dp).widthIn(min = 56.dp, max = 80.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.92f)).padding(5.dp)) {
                                        Img(ch.icon, Modifier.fillMaxSize(), fit = true)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                }
                                Text(cleanTitle(ch.name), color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            } else req.subtitle?.let { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                            Text(if (live) now?.title ?: req.title else req.title, color = Color.White, fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                            if (live) now?.desc?.let { Text(it, color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
                            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (live) LiveTag()
                                vlc.tags.forEach { MediaBadge(it) }
                                if (vlc.rate != 1f) Badge("${vlc.rate}x")
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!live) Ctrl(Icons.Default.Replay10) { vlc.skip(-10_000); touch++ }
                            Ctrl(if (vlc.playing) Icons.Default.Pause else Icons.Default.PlayArrow, big = true) { vlc.toggle(); touch++ }
                            if (!live) Ctrl(Icons.Default.Forward10) { vlc.skip(10_000); touch++ }
                            Row(Modifier.height(56.dp).clip(RoundedCornerShape(28.dp)).background(Color(0x1FFFFFFF)).border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(28.dp))
                                .padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                req.channel?.let { c ->
                                    val fav = Store.isFavorite(c)
                                    Ctrl(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, flat = true, tint = if (fav) DS.Accent else Color.White) { Store.toggleFavorite(c); touch++ }
                                }
                                if (live && zapList.size > 1) Ctrl(Icons.AutoMirrored.Filled.FormatListBulleted, flat = true) { showChannels = !showChannels; touch++ }
                                TrackMenu(Icons.Default.Subtitles, listOf(Track(-1, "Off")) + vlc.subs, vlc.subSel, { vlc.selectSub(it) }) { touch++ }
                                TrackMenu(Icons.Default.GraphicEq, vlc.audio, vlc.audioSel, { vlc.selectAudio(it) }) { touch++ }
                                if (!live) TrackMenu(Icons.Default.Speed, listOf(75, 100, 125, 150, 200).map { Track(it, if (it == 100) "Normal" else "${it / 100f}x") },
                                    (vlc.rate * 100).toInt(), { vlc.setSpeed(it / 100f) }) { touch++ }
                                Ctrl(Icons.Default.AspectRatio, flat = true) { fill = !fill; touch++ }
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    if (!live && vlc.length > 0) {
                        Slider(scrub ?: vlc.time.toFloat(), { scrub = it; touch++ }, valueRange = 0f..vlc.length.toFloat(),
                            onValueChangeFinished = { scrub?.let { vlc.seek(it.toLong()) }; scrub = null },
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0x44FFFFFF)))
                        Row {
                            Text(fmtClock((scrub ?: vlc.time.toFloat()).toLong()), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                            Spacer(Modifier.weight(1f))
                            Text("-" + fmtClock(vlc.length - (scrub ?: vlc.time.toFloat()).toLong()), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                        }
                    } else if (live) {
                        if (now != null) ProgressLine(now.progress, Modifier.fillMaxWidth(), height = 5.dp)
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            now?.let { Text(fmtTime(it.start) + "   ", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp) }
                            Box(Modifier.size(8.dp).clip(CircleShape).background(DS.Live))
                            Text(" LIVE   ", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            now?.let { Text(fmtTime(it.end), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp) }
                            Spacer(Modifier.weight(1f))
                            next?.let { Text("Next ${fmtTime(it.start)} – ${it.title}", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
        }

        // Channel list (live)
        if (showChannels) {
            Column(Modifier.align(Alignment.CenterEnd).padding(20.dp).width(380.dp).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(Color(0xE6141519)).padding(12.dp)) {
                Text(req.channel?.let { c -> Catalog.liveCats.firstOrNull { it.id == c.categoryId }?.let { cleanTitle(it.name) } } ?: "Channels",
                    color = DS.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(zapList, key = { it.streamId }) { c ->
                        EnsureGuide(c)
                        val on = c.streamId == req.channel?.streamId
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) DS.Accent.copy(alpha = 0.25f) else Color(0x0FFFFFFF))
                            .clickable { switchTo(c); touch++ }.pointerHoverIcon(PointerIcon.Hand).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LogoGlow(c.icon, Modifier.width(76.dp).height(44.dp).clip(RoundedCornerShape(8.dp)), 0.75f)
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(cleanTitle(c.name), color = DS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(Catalog.now(c)?.title ?: "Live now", color = DS.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        vlc.error?.let { e ->
            Column(Modifier.align(Alignment.Center).clip(RoundedCornerShape(22.dp)).background(Color(0xE61B1C22)).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(e, color = Color.White, fontSize = 16.sp)
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Try again", null, primary = true) { vlc.play(req.url, req.isLive, vlc.time) }
                    ActionButton("Close", null) { close() }
                }
            }
        }
    }
}

/** Set by the window so the player's full-screen button works. */
var fullscreenToggle: () -> Unit = {}

private fun saveResume(r: PlayRequest, v: Vlc) {
    val key = r.resumeKey ?: return
    if (v.time < 5000) return
    Store.saveResume(ResumePoint(key, r.title, r.subtitle, r.poster, r.url, v.time, v.length, System.currentTimeMillis()))
}

@Composable
private fun Ctrl(icon: ImageVector, big: Boolean = false, flat: Boolean = false, tint: Color = Color.White, onClick: () -> Unit) {
    val (src, hovered) = rememberHover()
    val size = if (big) 64.dp else 48.dp
    Box(Modifier.size(size).clip(CircleShape)
        .background(when { hovered -> Color.White; flat -> Color.Transparent; else -> Color(0x24FFFFFF) })
        .hoverable(src).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = if (hovered) Color.Black else tint, modifier = Modifier.size(if (big) 32.dp else 24.dp))
    }
}

@Composable
private fun TrackMenu(icon: ImageVector, items: List<Track>, selected: Int, onPick: (Int) -> Unit, onOpen: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Ctrl(icon, flat = true, tint = if (items.size < 2) Color(0x66FFFFFF) else Color.White) { if (items.isNotEmpty()) { open = true; onOpen() } }
        DropdownMenu(open, { open = false }) {
            items.forEach { t ->
                DropdownMenuItem(text = { Text((if (t.id == selected) "✓  " else "     ") + t.name) }, onClick = { onPick(t.id); open = false })
            }
        }
    }
}

@Composable
private fun Badge(t: String) {
    Text(t, color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0x2EFFFFFF)).padding(horizontal = 7.dp, vertical = 3.dp))
}

/** Labels for the stream: resolution, HDR, audio format, codec, frame rate (names like "4K HDR Atmos" fill gaps). */
fun mediaLabels(height: Int, videoCodec: String, audioCodec: String, channels: Int, fps: Double, name: String): List<String> {
    val out = LinkedHashSet<String>()
    val n = name.lowercase(); val vc = videoCodec.lowercase(); val ac = audioCodec.lowercase()
    fun has(p: String) = Regex(p).containsMatchIn(n)
    when {
        height >= 2000 -> out += "4K"; height >= 1400 -> out += "1440p"; height >= 1000 -> out += "1080p"; height >= 700 -> out += "720p"
        height > 0 -> out += "SD"; has("""\b(4k|uhd|2160p?)\b""") -> out += "4K"
    }
    when {
        vc.contains("dvh") || vc.contains("dolby vision") || has("""\b(dv|dovi|dolby ?vision)\b""") -> out += "DOLBY VISION"
        has("""hdr10(\+|plus)""") -> out += "HDR10+"
        has("""\bhdr(10)?\b""") -> out += "HDR10"
    }
    when {
        n.contains("atmos") || ac.contains("atmos") -> out += "DOLBY ATMOS"
        ac.contains("mlp") || ac.contains("truehd") -> out += "DOLBY TRUEHD"
        ac.contains("eac3") || ac.contains("e-ac-3") -> out += "DOLBY DIGITAL+"
        ac.contains("a52") || ac.contains("ac3") || ac.contains("ac-3") -> out += "DOLBY DIGITAL"
        ac.contains("dts") -> out += if (ac.contains("hd") || ac.contains("dtsh")) "DTS-HD" else "DTS"
    }
    when { channels >= 8 -> out += "7.1"; channels in 6..7 -> out += "5.1"; channels == 2 -> out += "STEREO" }
    when { vc.contains("av01") || vc.contains("av1") -> out += "AV1"; vc.contains("hevc") || vc.contains("h265") || vc.contains("dvh") -> out += "HEVC" }
    if (fps >= 47) out += "${kotlin.math.round(fps).toInt()} FPS"
    return out.toList()
}

@Composable
fun MediaBadge(text: String) {
    val shape = RoundedCornerShape(6.dp)
    val base = Modifier.height(24.dp).clip(shape)
    when {
        text == "4K" || text.endsWith("p") || text == "SD" -> Text(text, color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Black,
            modifier = base.background(if (text == "4K") Color(0xFFFFD60A) else Color.White).padding(horizontal = 8.dp, vertical = 3.dp))
        text.startsWith("DOLBY ") -> Row(base.background(Color(0xD9000000)).border(1.dp, Color(0x66FFFFFF), shape).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("DOLBY", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            Text(" " + text.removePrefix("DOLBY "), color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Light, letterSpacing = 1.sp)
        }
        text.startsWith("HDR") || text == "HLG" -> Text(text, color = Color(0xFFFFD60A), fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = base.border(1.dp, Color(0xAAFFD60A), shape).padding(horizontal = 8.dp, vertical = 4.dp))
        else -> Text(text, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = base.border(1.dp, Color(0x55FFFFFF), shape).padding(horizontal = 8.dp, vertical = 4.dp))
    }
}
