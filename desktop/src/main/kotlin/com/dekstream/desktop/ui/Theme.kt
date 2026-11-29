package com.dekstream.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dekstream.desktop.data.Store

object DS {
    val Bg = Color(0xFF0B0C10)
    val Accent = Color(0xFFFF3B47)
    val Live = Color(0xFFFF453A)
    val Text = Color(0xFFF5F5F7)
    val Dim = Color(0xFFA1A1AA)
    val Faint = Color(0xFF6B6B76)
    val Line = Color(0x1FFFFFFF)
    /** Frosted panel fill: see-through in glass mode, solid otherwise. */
    val Panel: Color get() = if (Store.glass) Color(0x14FFFFFF) else Color(0xFF17181D)
    val PanelStrong: Color get() = if (Store.glass) Color(0x24FFFFFF) else Color(0xFF202128)
    val Edge = Color(0x22FFFFFF)
}

@Composable
fun DekTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = DS.Accent, background = DS.Bg, surface = Color(0xFF15161B), onSurface = DS.Text),
        content = content,
    )
}

/** Frosted card: see-through fill, hairline edge, rounded. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(18.dp), strong: Boolean = false): Modifier =
    this.clip(shape).background(if (strong) DS.PanelStrong else DS.Panel, shape).border(1.dp, DS.Edge, shape)

/** Mouse hover: hand cursor and a gentle lift. */
fun Modifier.hoverLift(scale: Float = 1.03f): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    this.hoverable(src).pointerHoverIcon(PointerIcon.Hand).graphicsLayer {
        val s = if (hovered) scale else 1f
        scaleX = s; scaleY = s
    }
}

/** Remembers whether the pointer is over this element. */
@Composable
fun rememberHover(): Pair<MutableInteractionSource, Boolean> {
    val src = remember { MutableInteractionSource() }
    val h by src.collectIsHoveredAsState()
    return src to h
}

fun fmtTime(ms: Long): String = java.text.SimpleDateFormat("h:mm a").format(java.util.Date(ms))
fun fmtDay(ms: Long): String {
    val cal = java.util.Calendar.getInstance()
    val today = cal.get(java.util.Calendar.DAY_OF_YEAR) to cal.get(java.util.Calendar.YEAR)
    cal.timeInMillis = ms
    val d = cal.get(java.util.Calendar.DAY_OF_YEAR) to cal.get(java.util.Calendar.YEAR)
    return when {
        d == today -> "Today"
        d.second == today.second && d.first == today.first + 1 -> "Tomorrow"
        d.second == today.second && d.first == today.first - 1 -> "Yesterday"
        else -> java.text.SimpleDateFormat("EEE, MMM d").format(java.util.Date(ms))
    }
}
fun fmtClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

val Dp.half get() = this / 2
