package com.dekstream.desktop.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

data class League(val key: String, val name: String, val short: String, val path: String) {
    companion object {
        val all = listOf(
            League("nfl", "NFL", "NFL", "football/nfl"),
            League("nba", "NBA", "NBA", "basketball/nba"),
            League("mlb", "MLB", "MLB", "baseball/mlb"),
            League("nhl", "NHL", "NHL", "hockey/nhl"),
            League("wnba", "WNBA", "WNBA", "basketball/wnba"),
            League("cfb", "College Football", "NCAAF", "football/college-football"),
            League("cbb", "College Basketball", "NCAAM", "basketball/mens-college-basketball"),
            League("mls", "MLS", "MLS", "soccer/usa.1"),
            League("nwsl", "NWSL", "NWSL", "soccer/usa.nwsl"),
            League("epl", "Premier League", "EPL", "soccer/eng.1"),
            League("ucl", "Champions League", "UCL", "soccer/uefa.champions"),
            League("uel", "Europa League", "UEL", "soccer/uefa.europa"),
            League("laliga", "La Liga", "La Liga", "soccer/esp.1"),
            League("seriea", "Serie A", "Serie A", "soccer/ita.1"),
            League("bundesliga", "Bundesliga", "Bundesliga", "soccer/ger.1"),
            League("ligue1", "Ligue 1", "Ligue 1", "soccer/fra.1"),
            League("ligamx", "Liga MX", "Liga MX", "soccer/mex.1"),
        )
        fun byKey(k: String) = all.firstOrNull { it.key == k }
    }
}

data class Team(val name: String, val short: String, val abbr: String, val logo: String?, val score: String?, val record: String?, val color: String?)

data class Game(
    val id: String, val league: League, val start: Long, val state: String, val detail: String,
    val home: Team, val away: Team, val broadcasts: List<String>,
) {
    val isLive get() = state == "in"
    val key get() = league.key + ":" + id
}

/** ESPN's public scoreboard. */
object Sports {
    private fun dayFmt() = SimpleDateFormat("yyyyMMdd", Locale.US)
    fun day(ms: Long): String = dayFmt().format(Date(ms))

    suspend fun scoreboard(l: League, dates: String): List<Game> {
        val o = runCatching { Net.json("https://site.api.espn.com/apis/site/v2/sports/${l.path}/scoreboard?dates=$dates&limit=300", ttlSec = 45) }
            .getOrNull()?.obj() ?: return emptyList()
        return o.a("events").mapNotNull { e ->
            val id = e.str("id") ?: return@mapNotNull null
            val comp = e.a("competitions").firstOrNull() ?: return@mapNotNull null
            val teams = comp.a("competitors")
            fun team(side: String): Team? {
                val c = teams.firstOrNull { it.str("homeAway") == side } ?: return null
                val t = c.o("team") ?: return null
                return Team(t.str("displayName") ?: "", t.str("shortDisplayName") ?: t.str("name") ?: "", t.str("abbreviation") ?: "",
                    t.str("logo"), c.str("score"), c.a("records").firstOrNull()?.str("summary"), t.str("color"))
            }
            val h = team("home") ?: return@mapNotNull null
            val a = team("away") ?: return@mapNotNull null
            val st = e.o("status")?.o("type")
            val start = e.str("date")?.let { d -> runCatching { Instant.parse(d).toEpochMilli() }.getOrNull() } ?: System.currentTimeMillis()
            val casts = comp.a("broadcasts").flatMap { b -> b["names"].arr().mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } } +
                comp.a("geoBroadcasts").mapNotNull { it.o("media")?.str("shortName") }
            Game(id, l, start, st?.str("state") ?: "pre", st?.str("shortDetail") ?: "", h, a, casts.distinct())
        }.sortedWith(compareBy({ if (it.isLive) 0 else if (it.state == "pre") 1 else 2 }, { it.start }))
    }

    suspend fun today(leagues: List<League>): List<Game> = coroutineScope {
        val all = leagues.map { async { scoreboard(it, day(System.currentTimeMillis())) } }.awaitAll().flatten()
        val cutoff = System.currentTimeMillis() - 7 * 3600_000L
        all.filter { it.state != "post" || it.start > cutoff }
    }

    /** The next game day this week for a league. */
    suspend fun next(l: League): List<Game> {
        val from = day(System.currentTimeMillis() + 86_400_000L); val to = day(System.currentTimeMillis() + 7 * 86_400_000L)
        val g = scoreboard(l, "$from-$to").filter { it.state == "pre" }.sortedBy { it.start }
        val first = g.firstOrNull() ?: return emptyList()
        val d = day(first.start)
        return g.filter { day(it.start) == d }
    }

    /** Channels likely showing a game: guide titles mentioning a team, or a listed network. */
    fun channelsFor(g: Game): List<Channel> {
        val words = listOf(g.home.short, g.away.short, g.home.name, g.away.name).map { it.lowercase() }.filter { it.length > 3 }
        val all = Catalog.channels
        val byGuide = all.filter { c ->
            val t = (Catalog.now(c) ?: Catalog.next(c))?.title?.lowercase() ?: return@filter false
            words.any { it in t }
        }
        val nets = g.broadcasts.map { it.lowercase() }
        val byNet = all.filter { c -> val n = c.name.lowercase(); nets.any { it.isNotEmpty() && it in n } }
        return (byGuide + byNet).distinctBy { it.streamId }.take(30)
    }
}
