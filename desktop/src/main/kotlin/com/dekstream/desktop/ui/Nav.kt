package com.dekstream.desktop.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.dekstream.desktop.data.Game
import com.dekstream.desktop.data.PlayRequest
import com.dekstream.desktop.data.Series
import com.dekstream.desktop.data.Store
import com.dekstream.desktop.data.Vod

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Default.Home),
    Live("Live TV", Icons.Default.LiveTv),
    Sports("Sports", Icons.Default.SportsFootball),
    Movies("Movies", Icons.Default.Movie),
    Series("Series", Icons.Default.Tv),
    Library("My Library", Icons.Default.Bookmark),
    Settings("Settings", Icons.Default.Settings),
}

sealed class Route {
    data class MovieDetail(val vod: Vod) : Route()
    data class SeriesDetail(val series: Series) : Route()
    data class GameDetail(val game: Game) : Route()
}

/** Where the app is: selected tab, pages opened on top of it, and what's playing. */
object Nav {
    var tab by mutableStateOf(Tab.Home)
    val stack = mutableStateListOf<Route>()
    var playing by mutableStateOf<PlayRequest?>(null)

    fun go(t: Tab) { tab = t; stack.clear() }
    fun push(r: Route) { stack += r }
    fun back(): Boolean = if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); true } else false

    fun play(r: PlayRequest) {
        r.channel?.let { Store.watched(it) }
        playing = r
    }
}

/** Picture behind every screen (blurred), set to whatever's featured or open. */
object Ambient {
    var image by mutableStateOf<String?>(null)
}
