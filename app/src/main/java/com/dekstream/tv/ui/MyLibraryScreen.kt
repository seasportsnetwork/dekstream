package com.dekstream.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dekstream.tv.DekStreamApp
import com.dekstream.tv.data.LibrarySort
import com.dekstream.tv.data.Top10

/** My Library in the side menu: saved movies and series, filtered (All / Movies / Series) and sorted. */
@Composable
fun MyLibraryScreen(state: AppState) {
    val app = DekStreamApp.instance
    val list by app.prefs.myList.collectAsState()
    val sort by app.prefs.librarySort.collectAsState()
    val progress by app.prefs.progress.collectAsState()
    var show by rememberSaveable { mutableIntStateOf(0) } // 0 all, 1 movies, 2 series
    val shown = LibrarySort.apply(list, sort).filter { show == 0 || (show == 1 && it.kind == "movie") || (show == 2 && it.kind == "series") }
    val movies = list.count { it.kind == "movie" }
    val series = list.size - movies

    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 28.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("My Library", color = DS.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("${list.size} saved · hold OK on a title for options", color = DS.TextDim, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("All (${list.size})", show == 0, onClick = { show = 0 })
                    Pill("Movies ($movies)", show == 1, onClick = { show = 1 })
                    Pill("Series ($series)", show == 2, onClick = { show = 2 })
                }
                LazyRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Text("Sort", color = DS.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 9.dp, end = 4.dp)) }
                    items(LibrarySort.names.size) { i -> Pill(LibrarySort.names[i], sort == i, onClick = { app.prefs.setLibrarySort(i) }) }
                }
            }
        }
        if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                if (list.isEmpty()) "Nothing saved yet. Hold OK on any movie or series poster and choose Add to My Library, or press My Library on its page."
                else "No ${if (show == 1) "movies" else "series"} saved yet.",
                color = DS.TextDim, fontSize = 15.sp, modifier = Modifier.padding(top = 20.dp),
            )
        }
        items(shown, key = { it.kind + it.id }) { t ->
            PosterCard(Top10.displayName(t.name), t.poster, 150.dp,
                onClick = { if (t.kind == "movie") state.push(Route.MovieDetail(t.toVod())) else state.push(Route.SeriesDetail(t.toSeries())) },
                progress = if (t.kind == "movie") progress["vod:${t.id}"]?.fraction else null,
                subtitle = if (t.kind == "movie") "Movie" else "Series",
                onLongClick = { state.titleMenu = t })
        }
    }
}
