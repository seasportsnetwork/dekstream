package com.dekstream.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File

@Serializable
private data class Saved(
    val sources: List<Source> = emptyList(),
    val activeId: String? = null,
    val favorites: List<Int> = emptyList(),
    val recents: List<Int> = emptyList(),
    val library: List<SavedTitle> = emptyList(),
    val resume: List<ResumePoint> = emptyList(),
    val tmdbKey: String = "",
    val leagues: List<String>? = null,
    val glass: Boolean = true,
    val volume: Int = 100,
    val homeOrder: List<String>? = null,
    val homeHidden: List<String> = emptyList(),
    val favTeams: List<String> = emptyList(),
    val skippedUpdate: Int = 0,
)

/** Everything the user sets up, saved as JSON in %APPDATA%\DekTV (nothing is preset in the app). */
object Store {
    private val dir = File(System.getenv("APPDATA") ?: (System.getProperty("user.home") + File.separator + ".config"), "DekTV").apply { mkdirs() }
    private val file = File(dir, "settings.json")

    val sources = mutableStateListOf<Source>()
    var activeId by mutableStateOf<String?>(null)
    val favorites = mutableStateListOf<Int>()
    val recents = mutableStateListOf<Int>()
    val library = mutableStateListOf<SavedTitle>()
    val resume = mutableStateMapOf<String, ResumePoint>()
    var tmdbKey by mutableStateOf("")
    var leagues by mutableStateOf<List<String>?>(null)
    var glass by mutableStateOf(true)
    var volume by mutableStateOf(100)
    var homeOrder by mutableStateOf<List<String>?>(null)
    var homeHidden by mutableStateOf<List<String>>(emptyList())
    /** Favourite teams as "league:ABBR"; their games are highlighted and listed first. */
    val favTeams = mutableStateListOf<String>()
    var skippedUpdate by mutableStateOf(0)

    val active: Source? get() = sources.firstOrNull { it.id == activeId } ?: sources.firstOrNull()

    fun load() {
        val s = runCatching { Net.json.decodeFromString<Saved>(file.readText()) }.getOrNull() ?: Saved()
        sources.clear(); sources += s.sources
        activeId = s.activeId
        favorites.clear(); favorites += s.favorites
        recents.clear(); recents += s.recents
        library.clear(); library += s.library
        resume.clear(); s.resume.forEach { resume[it.key] = it }
        tmdbKey = s.tmdbKey; leagues = s.leagues; glass = s.glass; volume = s.volume
        homeOrder = s.homeOrder; homeHidden = s.homeHidden
        favTeams.clear(); favTeams += s.favTeams; skippedUpdate = s.skippedUpdate
    }

    fun save() {
        val s = Saved(sources.toList(), activeId, favorites.toList(), recents.toList(), library.toList(),
            resume.values.sortedByDescending { it.updatedAt }.take(200), tmdbKey, leagues, glass, volume, homeOrder, homeHidden, favTeams.toList(), skippedUpdate)
        runCatching {
            val tmp = File(dir, "settings.json.tmp")
            tmp.writeText(Net.json.encodeToString(s))
            tmp.copyTo(file, overwrite = true); tmp.delete()
        }
    }

    fun upsert(src: Source) {
        val i = sources.indexOfFirst { it.id == src.id }
        if (i >= 0) sources[i] = src else sources += src
        if (activeId == null || i < 0) activeId = src.id
        save()
    }

    fun remove(src: Source) {
        sources.removeAll { it.id == src.id }
        if (activeId == src.id) activeId = sources.firstOrNull()?.id
        save()
    }

    fun isFavorite(c: Channel) = c.streamId in favorites
    fun toggleFavorite(c: Channel) { if (!favorites.remove(c.streamId)) favorites.add(0, c.streamId); save() }

    fun watched(c: Channel) {
        recents.remove(c.streamId); recents.add(0, c.streamId)
        while (recents.size > 30) recents.removeAt(recents.lastIndex)
        save()
    }

    fun inLibrary(kind: String, id: Int) = library.any { it.kind == kind && it.id == id }
    fun toggleLibrary(t: SavedTitle) { if (!library.removeAll { it.key == t.key }) library.add(0, t); save() }

    fun saveResume(p: ResumePoint) {
        // Finished (or nearly) → drop it from Continue watching.
        if (p.duration > 0 && p.position > p.duration * 0.95) resume.remove(p.key) else resume[p.key] = p
        save()
    }
    fun removeResume(key: String) { resume.remove(key); save() }

    fun teamKey(l: League, t: Team) = "${l.key}:${t.abbr.uppercase()}"
    fun isFavTeam(l: League, t: Team) = teamKey(l, t) in favTeams
    fun toggleFavTeam(l: League, t: Team) { val k = teamKey(l, t); if (!favTeams.remove(k)) favTeams += k; save() }
    fun hasFav(g: Game) = isFavTeam(g.league, g.home) || isFavTeam(g.league, g.away)
    fun favFirst(list: List<Game>) = list.filter { hasFav(it) } + list.filter { !hasFav(it) }
}
