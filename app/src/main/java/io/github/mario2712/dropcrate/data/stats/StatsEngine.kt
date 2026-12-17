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
enum class StatMetric(val label: String) { COUNT("Anzahl"), TIME("Hörzeit"), SKIPS("Übersprungen") }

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
data class TopEntry(
    val key: String,
    val label: String,
    val subtitle: String?,
    val plays: Int,
    val listenedMs: Long,
    /** Übersprungene Wiedergaben und alle gestarteten Wiedergaben (für die Skip-Quote). */
    val skips: Int = 0,
    val started: Int = 0,
    /** Durchschnittlich gehörte Zeit vor dem Überspringen. */
    val avgSkipAfterMs: Long = 0,
) {
    val skipPercent: Int get() = if (started == 0) 0 else skips * 100 / started
}

/** Anteil eines Jahrzehnts an der Bibliothek (nach Titeln) und an der Hörzeit, je 0..1. */
data class DecadeShare(val label: String, val library: Float, val listened: Float)

/** Album, aus dem noch kein Titel gehört wurde. */
data class UnheardAlbum(
    val albumId: Long,
    val title: String,
    val artist: String?,
    val year: Int?,
    val songCount: Int,
    val durationMs: Long,
    val coverKey: String?,
)

/** Erreichter Meilenstein ([reachedAt]) bzw. nächstes Ziel ([reachedAt] = null, [detail] = was noch fehlt). */
data class Milestone(val title: String, val detail: String, val reachedAt: Long?)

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
        data class Acc(var plays: Int = 0, var ms: Long = 0, var skips: Int = 0, var started: Int = 0, var skipMs: Long = 0)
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
                a.started++
                if (p.skipped) { a.skips++; a.skipMs += p.listenedMs }
                labels[key] = label
            }
        }
        val entries = acc.map { (k, a) ->
            TopEntry(k, labels[k]!!.first, labels[k]!!.second, a.plays, a.ms, a.skips, a.started, if (a.skips > 0) a.skipMs / a.skips else 0)
        }
        val sorted = when (metric) {
            StatMetric.COUNT -> entries.filter { it.plays > 0 }.sortedWith(compareByDescending<TopEntry> { it.plays }.thenByDescending { it.listenedMs })
            StatMetric.TIME -> entries.sortedWith(compareByDescending<TopEntry> { it.listenedMs }.thenByDescending { it.plays })
            StatMetric.SKIPS -> entries.filter { it.skips > 0 }
                .sortedWith(compareByDescending<TopEntry> { it.skips }.thenByDescending { it.skipPercent })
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

    /** Jahrzehnte: Anteil an der Bibliothek (Titel) gegenüber dem Anteil an der Hörzeit (gesamt). */
    fun decadeComparison(): List<DecadeShare> {
        fun decadeOf(year: Int?) = year?.takeIf { it in 1000..9999 }?.let { (it / 10) * 10 }
        val library = input.songs.values.filter { it.available }.mapNotNull { decadeOf(it.year) }.groupingBy { it }.eachCount()
        val listened = HashMap<Int, Long>()
        for (p in input.plays) decadeOf(input.songs[p.songId]?.year)?.let { listened.merge(it, p.listenedMs, Long::plus) }
        val libTotal = library.values.sum().coerceAtLeast(1)
        val lisTotal = listened.values.sum().coerceAtLeast(1)
        return (library.keys + listened.keys).sorted().map { d ->
            DecadeShare("${d}er", (library[d] ?: 0).toFloat() / libTotal, (listened[d] ?: 0L).toFloat() / lisTotal)
        }
    }

    /** Alben, aus denen noch kein vorhandener Titel gehört wurde. */
    fun unheardAlbums(): List<UnheardAlbum> {
        val played = input.plays.mapTo(HashSet()) { it.songId }
        return input.songs.values.filter { it.available && it.albumId != null }.groupBy { it.albumId!! }
            .filterValues { songs -> songs.all { it.playCount == 0 && it.songId !in played } }
            .map { (id, songs) ->
                UnheardAlbum(
                    albumId = id,
                    title = songs.first().albumTitle ?: "Unbekannt",
                    artist = songs.mapNotNull { it.artist }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
                    year = songs.mapNotNull { it.year }.minOrNull(),
                    songCount = songs.size,
                    durationMs = songs.sumOf { it.durationMs },
                    coverKey = songs.firstNotNullOfOrNull { it.coverKey },
                )
            }
    }

    /** Erreichte Meilensteine (neueste zuerst) und die nächsten Ziele. */
    fun milestones(): Pair<List<Milestone>, List<Milestone>> {
        val plays = input.plays.sortedBy { it.startedAt }
        val reached = mutableListOf<Milestone>()
        val next = mutableListOf<Milestone>()
        fun fmt(n: Int) = "%,d".format(java.util.Locale.GERMANY, n)

        // Wiedergaben
        val playSteps = listOf(100, 250, 500, 1_000, 2_500, 5_000, 10_000, 25_000, 50_000)
        val counted = plays.filter { it.counted }
        playSteps.forEach { n -> counted.getOrNull(n - 1)?.let { reached += Milestone("${fmt(n)}. Wiedergabe", counted[n - 1].let { p -> input.songs[p.songId]?.title ?: "" }, it.startedAt) } }
        playSteps.firstOrNull { it > counted.size }?.let { n -> next += Milestone("${fmt(n)} Wiedergaben", "noch ${fmt(n - counted.size)}", null) }

        // Hörzeit gesamt
        val hourSteps = listOf(10, 25, 50, 100, 250, 500, 1_000, 2_500)
        var sum = 0L
        var stepIndex = 0
        for (p in plays) {
            sum += p.listenedMs
            while (stepIndex < hourSteps.size && sum >= hourSteps[stepIndex] * 3_600_000L) {
                reached += Milestone("${fmt(hourSteps[stepIndex])} Stunden Musik", "insgesamt gehört", p.startedAt)
                stepIndex++
            }
        }
        hourSteps.getOrNull(stepIndex)?.let { h -> next += Milestone("${fmt(h)} Stunden Musik", "noch ${formatListening(h * 3_600_000L - sum)}", null) }

        // Serien
        val days = plays.filter { it.counted }.map { dayOf(it.startedAt) }.toSortedSet()
        val streakSteps = listOf(7, 30, 100, 365)
        var run = 0
        var prev: LocalDate? = null
        var streakIndex = 0
        for (d in days) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            prev = d
            while (streakIndex < streakSteps.size && run >= streakSteps[streakIndex]) {
                reached += Milestone("${streakSteps[streakIndex]} Tage in Folge", "jeden Tag Musik gehört", startOf(d))
                streakIndex++
            }
        }

        // Stunden je Interpret (je Interpret nur die höchste erreichte Stufe)
        val artistSteps = listOf(5, 10, 25, 50, 100, 250)
        val perArtist = HashMap<Long, Long>()
        val best = HashMap<Long, Pair<Int, Long>>()
        val names = HashMap<Long, String>()
        for (p in plays) for (ref in input.artists[p.songId].orEmpty()) {
            names[ref.id] = ref.name
            val before = perArtist[ref.id] ?: 0L
            val after = before + p.listenedMs
            perArtist[ref.id] = after
            artistSteps.lastOrNull { after >= it * 3_600_000L && before < it * 3_600_000L }?.let { best[ref.id] = it to p.startedAt }
        }
        best.entries.sortedByDescending { it.value.first }.take(5).forEach { (id, v) ->
            reached += Milestone("${v.first} Stunden ${names[id]}", "Interpret", v.second)
        }
        return reached.sortedByDescending { it.reachedAt } to next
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
