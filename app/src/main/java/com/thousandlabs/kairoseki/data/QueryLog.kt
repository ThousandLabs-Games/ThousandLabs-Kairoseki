package com.thousandlabs.kairoseki.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Une requête vue par le filtre. Le journal reste en mémoire : rien n'est écrit sur le disque. */
data class LogEntry(
    val time: Long,
    val domain: String,
    val type: String,
    val blocked: Boolean,
    val app: String?,
)

data class Stats(val total: Long, val blocked: Long, val allTimeBlocked: Long)

object QueryLog {
    private const val MAX = 400

    private val buffer = ArrayDeque<LogEntry>(MAX)

    /** Change à chaque nouvelle entrée, pour rafraîchir l'écran. */
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    private val _stats = MutableStateFlow(Stats(0, 0, 0))
    val stats: StateFlow<Stats> = _stats.asStateFlow()

    private var day = -1
    private var unsaved = 0

    @Synchronized
    fun loadStats() {
        val today = Prefs.todayKey()
        day = today
        _stats.value = if (Prefs.statsDay() == today) {
            Stats(Prefs.statsTotal(), Prefs.statsBlocked(), Prefs.statsAllBlocked())
        } else {
            Stats(0, 0, Prefs.statsAllBlocked())
        }
    }

    @Synchronized
    fun record(entry: LogEntry) {
        val today = Prefs.todayKey()
        var s = _stats.value
        if (today != day) {
            day = today
            s = Stats(0, 0, s.allTimeBlocked)
        }
        s = Stats(
            s.total + 1,
            s.blocked + if (entry.blocked) 1 else 0,
            s.allTimeBlocked + if (entry.blocked) 1 else 0,
        )
        _stats.value = s
        if (++unsaved >= 25) flush()
        if (Prefs.logEnabled) {
            if (buffer.size >= MAX) buffer.removeFirst()
            buffer.addLast(entry)
            _version.value = _version.value + 1
        }
    }

    @Synchronized
    fun flush() {
        unsaved = 0
        val s = _stats.value
        Prefs.saveStats(day, s.total, s.blocked, s.allTimeBlocked)
    }

    /** Les plus récentes d'abord. */
    @Synchronized
    fun entries(): List<LogEntry> = buffer.reversed()

    @Synchronized
    fun clear() {
        buffer.clear()
        _version.value = _version.value + 1
    }
}
