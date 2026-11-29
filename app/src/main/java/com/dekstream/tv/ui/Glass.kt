package com.dekstream.tv.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The picture behind the whole app (glass look). Pages set [image] to the art of what's focused or featured;
 * the background softly crossfades to it.
 */
object Ambient {
    var image by mutableStateOf<String?>(null)

    /** Glass look is on and the palette is dark (light palettes stay flat). */
    val on: Boolean get() = Appearance.glass && !DS.Light
}

/**
 * Blur by shrinking: the art is decoded at a tiny size, box-blurred, then stretched over the screen. Works on
 * Android 11 (the Shield), where Compose's real blur does nothing, and costs almost nothing.
 */
internal class SoftBlur : Transformation {
    override val cacheKey = "softblur-v1"
    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = 64
        val h = (w * input.height / input.width.coerceAtLeast(1)).coerceIn(24, 64)
        val small = Bitmap.createScaledBitmap(input, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { boxBlur(px, w, h, 3) }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        if (small !== input) small.recycle()
        return out
    }

    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(px.size)
        pass(px, tmp, w, h, r, horizontal = true)
        pass(tmp, px, w, h, r, horizontal = false)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        for (line in 0 until lines) {
            for (i in 0 until len) {
                var rs = 0; var gs = 0; var bs = 0; var n = 0
                for (k in -r..r) {
                    val j = (i + k).coerceIn(0, len - 1)
                    val c = if (horizontal) src[line * w + j] else src[j * w + line]
                    rs += (c shr 16) and 0xFF; gs += (c shr 8) and 0xFF; bs += c and 0xFF; n++
                }
                val idx = if (horizontal) line * w + i else i * w + line
                dst[idx] = (0xFF shl 24) or ((rs / n) shl 16) or ((gs / n) shl 8) or (bs / n)
            }
        }
    }
}

internal val softBlur = SoftBlur()

@OptIn(FlowPreview::class)
@Composable
fun AmbientBackground() {
    Box(Modifier.fillMaxSize().background(DS.Bg)) {
        if (!Ambient.on) return@Box
        // Wait for focus to settle so flicking along a row doesn't reload the picture for every poster.
        val shown by produceState(Ambient.image) {
            snapshotFlow { Ambient.image }.distinctUntilChanged().debounce(450).collect { value = it }
        }
        // Soft accent glow when there's no art yet.
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(
            listOf(DS.Accent.copy(alpha = 0.22f), Color.Transparent), radius = 1400f,
        )))
        val ctx = LocalContext.current
        Crossfade(shown, animationSpec = tween(700), label = "ambient") { url ->
            if (url != null) {
                AsyncImage(
                    model = ImageRequest.Builder(ctx).data(url).size(320, 180).transformations(softBlur)
                        .memoryCacheKey("ambient:$url").crossfade(false).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    alpha = 0.75f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        // Darken so text and glass panels read on top.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.78f)),
        )))
    }
}

/** Frosted panel fill and edge for floating menus and glass cards. */
object Glass {
    val Panel: Color get() = if (DS.Light) Color(0xF2FAFAFB) else Color(0xFF1C1E24).copy(alpha = 0.62f)
    val Edge: Color get() = if (DS.Light) Color(0x14000000) else Color(0x24FFFFFF)
}
