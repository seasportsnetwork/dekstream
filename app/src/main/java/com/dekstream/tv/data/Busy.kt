package com.dekstream.tv.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the app is loading or refreshing right now (shown as a small pill on Home). */
object Busy {
    private val counts = LinkedHashMap<String, Int>()
    private val _tasks = MutableStateFlow<List<String>>(emptyList())
    val tasks: StateFlow<List<String>> = _tasks

    @Synchronized fun start(label: String) { counts[label] = (counts[label] ?: 0) + 1; _tasks.value = counts.keys.toList() }
    @Synchronized fun end(label: String) {
        val n = (counts[label] ?: 1) - 1
        if (n <= 0) counts.remove(label) else counts[label] = n
        _tasks.value = counts.keys.toList()
    }

    suspend fun <T> track(label: String, block: suspend () -> T): T {
        start(label)
        try { return block() } finally { end(label) }
    }

    fun labelFor(cacheName: String): String = when {
        cacheName.startsWith("channels") || cacheName.startsWith("live") -> "Updating channels"
        cacheName.startsWith("vod") || cacheName.startsWith("movie") -> "Updating movies"
        cacheName.startsWith("series") -> "Updating shows"
        else -> "Updating playlist"
    }
}
