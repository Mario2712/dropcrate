package io.github.mario2712.dropcrate.data.stats

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Ein Wiedergabe-Eintrag (aus `play_event`). */
data class Play(val songId: String, val startedAt: Long, val listenedMs: Long, val counted: Boolean, val skipped: Boolean)

/** Metadaten eines Songs für die Auswertung. */
data class SongInfo(
    val songId: String,
    val title: String?,
    val artist: String?,
    val albumId: Long?,
    val albumTitle: String?,
    val durationMs: Long,
    val year: Int?,
    val hasCover: Boolean,
    val hasLyrics: Boolean,
    val available: Boolean,
    val playCount: Int,
    val coverKey: String? = null,
)

/** Zuordnung Song → Interpreten/Genres/… mit ID (für die Navigation) und Name. */
data class Ref(val id: Long, val name: String)

data class StatsInput(
    val plays: List<Play>,
    val songs: Map<String, SongInfo>,
    val artists: Map<String, List<Ref>> = emptyMap(),
    val composers: Map<String, List<Ref>> = emptyMap(),
    val genres: Map<String, List<Ref>> = emptyMap(),
    val collections: Map<String, List<Ref>> = emptyMap(),
    val localFiles: Int = 0,
    val localBytes: Long = 0,
    val dropboxFiles: Int = 0,
    val dropboxBytes: Long = 0,
)

enum class StatPeriod(val label: String) { WEEK("Woche"), MONTH("Monat"), YEAR("Jahr"), ALL("Gesamt") }
enum class StatCategory(val label: String) { SONGS("Titel"), ARTISTS("Interpreten"), ALBUMS("Alben"), GENRES("Genres"), COLLECTIONS("Sammlungen"), COMPOSERS("Komponisten") }
enum class StatMetric(val label: String) { COUNT("Anzahl"), TIME("Hörzeit") }

data class Overview(
    val todayMs: Long,
    val weekMs: Long,
    val monthMs: Long,
    val yearMs: Long,
    val totalMs: Long,
    val plays: Int,
    val distinctSongs: Int,
    val avgPerDayMs: Long,
    val streakDays: Int,
    val firstPlay: Long?,
)

/** Eintrag einer Top-Liste; [key] = Song-ID bzw. ID von Interpret/Album/Genre/… für die Navigation. */
data class TopEntry(val key: String, val label: String, val subtitle: String?, val plays: Int, val listenedMs: Long)

data class LibraryStats(
    val songs: Int,
    val albums: Int,
    val artists: Int,
    val totalDurationMs: Long,
    val localFiles: Int,
    val localBytes: Long,
    val dropboxFiles: Int,
    val dropboxBytes: Long,
    val genres: List<Pair<String, Int>>,
    val decades: List<Pair<String, Int>>,
    val neverPlayed: Int,
)

data class TagQuality(val withoutCover: Int, val withoutYear: Int, val withoutGenre: Int, val withoutLyrics: Int)

/** Auswertung des Wiedergabe-Protokolls und der Bibliothek (STA-01 … STA-05). Reine Logik, Zeitzone als Parameter. */
class StatsEngine(private val input: StatsInput, private val zone: ZoneId, private val now: Long) {

    private val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    private fun startOf(day: LocalDate): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Beginn des Zeitraums (Woche ab Montag, Monat/Jahr ab dem 1.). */
    fun periodStart(period: StatPeriod): Long = when (period) {
        StatPeriod.WEEK -> startOf(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
        StatPeriod.MONTH -> startOf(today.withDayOfMonth(1))
        StatPeriod.YEAR -> startOf(today.withDayOfYear(1))
        StatPeriod.ALL -> Long.MIN_VALUE
    }

    private fun listenedSince(start: Long) = input.plays.filter { it.startedAt >= start }.sumOf { it.listenedMs }

    fun overview(): Overview {
        val plays = input.plays
        val first = plays.minOfOrNull { it.startedAt }
        val total = plays.sumOf { it.listenedMs }
        val days = first?.let { ChronoUnit.DAYS.between(dayOf(it), today) + 1 } ?: 1
        return Overview(
            todayMs = listenedSince(startOf(today)),
            weekMs = listenedSince(periodStart(StatPeriod.WEEK)),
            monthMs = listenedSince(periodStart(StatPeriod.MONTH)),
            yearMs = listenedSince(periodStart(StatPeriod.YEAR)),
            totalMs = total,
            plays = plays.count { it.counted },
            distinctSongs = plays.filter { it.counted }.map { it.songId }.toSet().size,
            avgPerDayMs = total / days.coerceAtLeast(1),
            streakDays = streak(),
            firstPlay = first,
        )
    }

    /** Tage in Folge mit mindestens einer gezählten Wiedergabe – bis heute (oder bis gestern, falls heute noch nichts lief). */
    fun streak(): Int {
        val days = input.plays.filter { it.counted }.map { dayOf(it.startedAt) }.toHashSet()
        var day = if (today in days) today else today.minusDays(1)
        var count = 0
        while (day in days) { count++; day = day.minusDays(1) }
        return count
    }

    fun top(period: StatPeriod, category: StatCategory, metric: StatMetric, limit: Int = 50): List<TopEntry> {
        val start = periodStart(period)
        val plays = input.plays.filter { it.startedAt >= start }
        data class Acc(var plays: Int = 0, var ms: Long = 0)
        val acc = LinkedHashMap<String, Acc>()
        val labels = HashMap<String, Pair<String, String?>>()
        for (p in plays) {
            val song = input.songs[p.songId] ?: continue
            val keys: List<Pair<String, Pair<String, String?>>> = when (category) {
                StatCategory.SONGS -> listOf(p.songId to ((song.title ?: "Unbekannt") to song.artist))
                StatCategory.ALBUMS -> song.albumId?.let { listOf(it.toString() to ((song.albumTitle ?: "Unbekannt") to null)) }.orEmpty()
                StatCategory.ARTISTS -> input.artists[p.songId].orEmpty().map { it.id.toString() to (it.name to null) }
                StatCategory.COMPOSERS -> input.composers[p.songId].orEmpty().map { it.id.toString() to (it.name to null) }
                StatCategory.GENRES -> input.genres[p.songId].orEmpty().map { it.id.toString() to (it.name to null) }
                StatCategory.COLLECTIONS -> input.collections[p.songId].orEmpty().map { it.id.toString() to (it.name to null) }
            }
            for ((key, label) in keys) {
                val a = acc.getOrPut(key) { Acc() }
                if (p.counted) a.plays++
                a.ms += p.listenedMs
                labels[key] = label
            }
        }
        val entries = acc.map { (k, a) -> TopEntry(k, labels[k]!!.first, labels[k]!!.second, a.plays, a.ms) }
        val sorted = when (metric) {
            StatMetric.COUNT -> entries.filter { it.plays > 0 }.sortedWith(compareByDescending<TopEntry> { it.plays }.thenByDescending { it.listenedMs })
            StatMetric.TIME -> entries.sortedWith(compareByDescending<TopEntry> { it.listenedMs }.thenByDescending { it.plays })
        }
        return sorted.take(limit)
    }

    /** Hörzeit der letzten [days] Tage (ältester zuerst). */
    fun daily(days: Int = 30): List<Pair<LocalDate, Long>> {
        val byDay = input.plays.groupBy { dayOf(it.startedAt) }.mapValues { (_, v) -> v.sumOf { it.listenedMs } }
        return (days - 1 downTo 0).map { today.minusDays(it.toLong()) }.map { it to (byDay[it] ?: 0L) }
    }

    /** Hörzeit der letzten [weeks] Wochen (Wochenbeginn Montag, älteste zuerst). */
    fun weekly(weeks: Int = 12): List<Pair<LocalDate, Long>> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val byWeek = input.plays.groupBy { dayOf(it.startedAt).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            .mapValues { (_, v) -> v.sumOf { it.listenedMs } }
        return (weeks - 1 downTo 0).map { monday.minusWeeks(it.toLong()) }.map { it to (byWeek[it] ?: 0L) }
    }

    /** Hörzeit nach Wochentag (0 = Montag) × Stunde. */
    fun heatmap(): Array<LongArray> {
        val grid = Array(7) { LongArray(24) }
        for (p in input.plays) {
            val t = Instant.ofEpochMilli(p.startedAt).atZone(zone)
            grid[t.dayOfWeek.value - 1][t.hour] += p.listenedMs
        }
        return grid
    }

    fun library(): LibraryStats {
        val available = input.songs.values.filter { it.available }
        val ids = available.map { it.songId }.toSet()
        val genreCounts = input.genres.filterKeys { it in ids }.values.flatten().groupingBy { it.name }.eachCount()
            .entries.sortedByDescending { it.value }.take(10).map { it.key to it.value }
        val decades = available.mapNotNull { it.year?.takeIf { y -> y in 1000..9999 } }.groupingBy { (it / 10) * 10 }.eachCount()
            .entries.sortedBy { it.key }.map { "${it.key}er" to it.value }
        return LibraryStats(
            songs = available.size,
            albums = available.mapNotNull { it.albumId }.toSet().size,
            artists = input.artists.filterKeys { it in ids }.values.flatten().map { it.id }.toSet().size,
            totalDurationMs = available.sumOf { it.durationMs },
            localFiles = input.localFiles, localBytes = input.localBytes,
            dropboxFiles = input.dropboxFiles, dropboxBytes = input.dropboxBytes,
            genres = genreCounts,
            decades = decades,
            neverPlayed = available.count { it.playCount == 0 },
        )
    }

    fun tagQuality(): TagQuality {
        val available = input.songs.values.filter { it.available }
        return TagQuality(
            withoutCover = available.count { !it.hasCover },
            withoutYear = available.count { it.year == null },
            withoutGenre = available.count { input.genres[it.songId].isNullOrEmpty() },
            withoutLyrics = available.count { !it.hasLyrics },
        )
    }

    companion object {
        /** „h:mm h“ bzw. „m min“. */
        fun formatListening(ms: Long): String {
            val minutes = ms / 60_000
            return if (minutes >= 60) "%d:%02d h".format(minutes / 60, minutes % 60) else "$minutes min"
        }
    }
}
