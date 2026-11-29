package com.dekstream.desktop.data

private val prefixRx = Regex("""^\s*(?:[\[(|]?[A-Z0-9]{2,4}[\])|]?\s*[-:|]\s+)+""")
private val junkRx = Regex("""\b(4k|uhd|fhd|hd|sd|hdr|hevc|x265|1080p|720p|2160p|multi|multisub|sub|subs|dub|dubbed|vostfr|imax|extended|remastered)\b""", RegexOption.IGNORE_CASE)
private val yearRx = Regex("""[(\[]\s*((?:19|20)\d\d)\s*[)\]]|\s[-–]\s*((?:19|20)\d\d)\s*$|\s((?:19|20)\d\d)\s*$""")
private val parenYearRx = Regex("""\s*[(\[]\s*(?:19|20)\d\d\s*[)\]]""")
private val qualityTailRx = Regex("""\s*\b(4K|UHD|FHD|HD|SD|HDR|1080p|720p|2160p)\b\s*$""", RegexOption.IGNORE_CASE)

/** "4K: The Odyssey (2026) FHD" -> "The Odyssey"; "US: ESPN" -> "ESPN". */
fun cleanTitle(raw: String): String {
    var s = prefixRx.replace(raw, "")
    s = parenYearRx.replace(s, "")
    s = qualityTailRx.replace(s, "")
    return s.trim().ifEmpty { raw.trim() }
}

/** Match key + year, so playlist names and TMDB titles line up. */
fun titleKey(raw: String): Pair<String, Int?> {
    var s = junkRx.replace(prefixRx.replace(raw, ""), " ").trim()
    var year: Int? = null
    yearRx.find(s)?.let { m ->
        year = (1..3).firstNotNullOfOrNull { m.groups[it]?.value?.toIntOrNull() }
        s = s.removeRange(m.range)
    }
    s = s.lowercase().replace("&", " and ").replace(Regex("[^a-z0-9]+"), " ").trim()
    return s to year
}

/** Keeps the titles from `popular` (in order) that the playlist has. */
fun <T> matchPopular(popular: List<Pair<String, Int?>>, all: List<T>, limit: Int, name: (T) -> String, hasArt: (T) -> Boolean): List<T> {
    val index = HashMap<String, MutableList<Pair<T, Int?>>>()
    for (v in all) { val (k, y) = titleKey(name(v)); if (k.length >= 2) index.getOrPut(k) { mutableListOf() } += v to y }
    val out = ArrayList<T>(); val used = HashSet<String>()
    for ((title, year) in popular) {
        val k = titleKey(title).first
        if (k in used) continue
        val cands = index[k] ?: continue
        val ok = cands.filter { c -> year == null || c.second == null || kotlin.math.abs((c.second ?: 0) - year) <= 1 }
        val best = (ok.firstOrNull { hasArt(it.first) } ?: ok.firstOrNull())?.first ?: continue
        out += best; used += k
        if (out.size == limit) break
    }
    return out
}
