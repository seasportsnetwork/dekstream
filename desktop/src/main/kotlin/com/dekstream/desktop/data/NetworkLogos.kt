package com.dekstream.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Network logos for the scores card, taken from the playlist's own channels: "US: ESPN 2 FHD" has ESPN2's logo,
 * so a game on "ESPN2" shows it. Networks with no matching channel (streaming services, etc.) fall back to a label.
 */
object NetworkLogos {
    private var map: Map<String, String> = emptyMap()
    /** Bumped when the index changes, so the card redraws with logos. */
    var version by mutableStateOf(0); private set

    private val prefix = Regex("""^\s*(?:[\[(|]?[A-Za-z0-9]{2,4}[\])|]?\s*[-:|]\s*)+""")
    // "usa" isn't noise (USA Network); a leading "USA |" country tag is removed by [prefix].
    private val noise = Regex("""\b(fhd|uhd|hd|sd|4k|hevc|h265|raw|east|west|pacific|feed|backup|alt|live|us|tv)\b""")

    /** ESPN's short network names → how playlists usually spell them. */
    private val aliases = mapOf(
        "fs1" to listOf("foxsports1"), "fs2" to listOf("foxsports2"), "fsn" to listOf("foxsportsnetwork"),
        "cbssn" to listOf("cbssportsnetwork", "cbssports"), "nbcsn" to listOf("nbcsports", "nbcsportsnetwork"),
        "usanet" to listOf("usanetwork", "usa"), "usa" to listOf("usanetwork"),
        "nflnet" to listOf("nflnetwork"), "nhlnet" to listOf("nhlnetwork"), "mlbnet" to listOf("mlbnetwork"), "nba" to listOf("nbatv"),
        "secn" to listOf("secnetwork"), "accn" to listOf("accnetwork"), "btn" to listOf("bigtennetwork", "bigten"),
        "pac12" to listOf("pac12network"), "espnu" to listOf("espnu"), "espnews" to listOf("espnews"),
        "golf" to listOf("golfchannel", "golf"), "tennis" to listOf("tennischannel"), "truetv" to listOf("trutv"),
        "mnmt" to listOf("monumentalsportsnetwork", "monumentalsports", "monumental"),
        "mnmt2" to listOf("monumentalsportsnetwork2", "monumentalsports2", "monumental2", "monumentalplus"),
        "msg" to listOf("msgnetwork", "msg"), "msg2" to listOf("msg2", "msgplus"), "yes" to listOf("yesnetwork"),
        "nesn" to listOf("nesn"), "sny" to listOf("sny", "snynewyork"), "mymi" to listOf("mymichigan", "mymi"),
        "primevideo" to listOf("primevideo", "amazonprime", "amazonprimevideo", "prime"),
        "espnplus" to listOf("espnplus"), "dazn" to listOf("dazn"), "peacock" to listOf("peacock", "nbcpeacock"),
        "paramountplus" to listOf("paramountplus"),
        "max" to listOf("max", "hbomax"), "netflix" to listOf("netflix"), "fubo" to listOf("fubosports"),
    )
    private var keys: List<String> = emptyList()

    /** ESPN's abbreviated words, spelled out (e.g. NBA local networks: "FanDuel SN SE" → FanDuel Sports Network Southeast). */
    private val words = mapOf(
        "sn" to "sports network", "fdsn" to "fanduel sports network", "net" to "network", "ntwk" to "network", "nw" to "northwest",
        "ne" to "northeast", "se" to "southeast", "sw" to "southwest", "so" to "south", "no" to "north", "chi" to "chicago",
        "la" to "los angeles", "ny" to "new york", "sportsnet" to "sportsnet", "&" to "and",
    )

    /** "US: ESPN 2 FHD" → "espn2"; "NFL Network" → "nflnetwork". */
    fun key(name: String): String =
        name.replace(prefix, "").lowercase().replace("+", "plus").replace(noise, " ").replace(Regex("[^a-z0-9]"), "")

    private fun expandedKey(name: String): String =
        key(name.split(Regex("\\s+")).joinToString(" ") { words[it.lowercase()] ?: it })

    // Streaming services: exact matches only (a loose match picked the wrong logo, e.g. Apple TV).
    private val exactOnly = setOf("apple", "appletv", "appletvplus", "max", "prime", "primevideo", "peacock", "netflix", "fubo", "paramountplus", "victoryplus")

    fun index(channels: List<Channel>) {
        val m = HashMap<String, String>()
        for (c in channels) {
            val icon = c.icon?.takeIf { it.startsWith("http") } ?: continue
            val k = key(c.name)
            if (k.length >= 2 && k !in m) m[k] = icon
        }
        map = m
        keys = m.keys.sortedBy { it.length }
        version++
    }

    fun logo(network: String): String? {
        val k = key(network)
        if (k.length < 2) return null
        if (k in exactOnly) return map[k]
        val x = expandedKey(network)
        val tries = (listOf(k, x) + aliases[k].orEmpty() + listOfNotNull(
            if (k.endsWith("net")) k + "work" else null, k.removeSuffix("network").takeIf { it != k }, k + "network",
            x.removeSuffix("network").takeIf { it != x }, x.replace("network", "").takeIf { it != x },
        )).distinct()
        tries.forEach { t -> map[t]?.let { return it } }
        // Same name with or without the word "network" ("FanDuel Sports Network Southeast" / "FanDuel Sports Southeast").
        val bare = x.replace("network", "")
        if (bare.length >= 6) keys.firstOrNull { it.replace("network", "") == bare }?.let { return map[it] }
        // Numbered or longer names ("ESPN+ 01", "DAZN 1", "NHL Network HD 2"): the shortest channel that starts with it.
        for (t in tries) if (t.length >= 3) keys.firstOrNull { it.startsWith(t) && it.length <= t.length + 4 }?.let { return map[it] }
        return null
    }
}
