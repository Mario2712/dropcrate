package io.github.mario2712.dropcrate.data.stats

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Zeitraum eines Rückblicks („Wrapped“): [from] inklusive, [to] exklusiv (Epoch-ms). */
data class WrappedPeriod(val key: String, val label: String, val from: Long, val to: Long) {
    companion object {
        fun year(year: Int, zone: ZoneId) = WrappedPeriod(
            "y$year", "$year",
            LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
            LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )

        fun last12Months(now: Long, zone: ZoneId): WrappedPeriod {
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return WrappedPeriod(
                "l12", "Letzte 12 Monate",
                today.minusMonths(12).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            )
        }

        /** Auswahl: Jahre mit Wiedergaben (neueste zuerst) plus „Letzte 12 Monate“. */
        fun available(plays: List<Play>, now: Long, zone: ZoneId): List<WrappedPeriod> {
            val currentYear = Instant.ofEpochMilli(now).atZone(zone).year
            val years = (plays.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).year }.toSet() + currentYear)
                .filter { it <= currentYear }.sortedDescending()
            return years.map { year(it, zone) } + last12Months(now, zone)
        }
    }
}

data class WrappedItem(val key: String, val label: String, val subtitle: String?, val plays: Int, val listenedMs: Long, val coverKey: String? = null)

/** Hörtyp nach der Tageszeit mit der meisten Hörzeit. */
enum class ListenerType(val title: String, val description: String) {
    EARLY_BIRD("Frühaufsteher", "Am meisten hörst du morgens zwischen 5 und 10 Uhr."),
    DAY("Tagmensch", "Am meisten hörst du tagsüber zwischen 10 und 17 Uhr."),
    EVENING("Feierabend-Hörer", "Am meisten hörst du abends zwischen 17 und 22 Uhr."),
    NIGHT_OWL("Nachtmensch", "Am meisten hörst du nachts zwischen 22 und 5 Uhr."),
}

data class WrappedData(
    val period: WrappedPeriod,
    val totalMs: Long,
    val plays: Int,
    val distinctSongs: Int,
    val distinctArtists: Int,
    val topSongs: List<WrappedItem>,
    val topArtists: List<WrappedItem>,
    val topAlbums: List<WrappedItem>,
    /** Genre und Anteil an der Hörzeit (0..1). */
    val topGenres: List<Pair<String, Float>>,
    val listenerType: ListenerType?,
    val peakHour: Int?,
    /** Hörzeit nach Wochentag (0 = Montag) × Stunde. */
    val heatmap: Array<LongArray>,
    val longestStreak: Int,
    /** Titel, die im Zeitraum zum ersten Mal gehört wurden. */
    val newDiscoveries: Int,
    val firstDiscovery: WrappedItem?,
    val favoriteMonth: String?,
    val favoriteMonthMs: Long,
    /** Erste Wiedergabe überhaupt (Beginn des Protokolls). */
    val loggingSince: Long?,
) {
    val isEmpty: Boolean get() = plays == 0 && totalMs == 0L
}

/** Berechnet den Jahresrückblick aus dem Wiedergabe-Protokoll. */
object Wrapped {

    fun compute(input: StatsInput, period: WrappedPeriod, zone: ZoneId): WrappedData {
        val all = input.plays
        val plays = all.filter { it.startedAt >= period.from && it.startedAt < period.to }

        // Top-Titel
        val bySong = plays.groupBy { it.songId }
        val topSongs = bySong.mapNotNull { (id, ps) ->
            val s = input.songs[id] ?: return@mapNotNull null
            WrappedItem(id, s.title ?: "Unbekannt", s.artist, ps.count { it.counted }, ps.sumOf { it.listenedMs }, s.coverKey)
        }.sortedWith(compareByDescending<WrappedItem> { it.plays }.thenByDescending { it.listenedMs }).filter { it.plays > 0 }.take(5)

        // Top-Interpreten (Cover: meistgehörter Titel des Interpreten)
        data class Acc(var plays: Int = 0, var ms: Long = 0, val songMs: HashMap<String, Long> = HashMap())
        val artistAcc = LinkedHashMap<Long, Pair<String, Acc>>()
        for (p in plays) for (ref in input.artists[p.songId].orEmpty()) {
            val a = artistAcc.getOrPut(ref.id) { ref.name to Acc() }.second
            if (p.counted) a.plays++
            a.ms += p.listenedMs
            a.songMs.merge(p.songId, p.listenedMs, Long::plus)
        }
        val topArtists = artistAcc.map { (id, v) ->
            val cover = v.second.songMs.entries.sortedByDescending { it.value }.firstNotNullOfOrNull { input.songs[it.key]?.coverKey }
            WrappedItem(id.toString(), v.first, null, v.second.plays, v.second.ms, cover)
        }.sortedWith(compareByDescending<WrappedItem> { it.listenedMs }.thenByDescending { it.plays }).take(5)

        // Top-Alben
        val albumAcc = LinkedHashMap<Long, Pair<SongInfo, Acc>>()
        for (p in plays) {
            val s = input.songs[p.songId] ?: continue
            val id = s.albumId ?: continue
            val a = albumAcc.getOrPut(id) { s to Acc() }.second
            if (p.counted) a.plays++
            a.ms += p.listenedMs
        }
        val topAlbums = albumAcc.map { (id, v) ->
            val cover = v.first.coverKey ?: input.songs.values.firstOrNull { it.albumId == id && it.coverKey != null }?.coverKey
            WrappedItem(id.toString(), v.first.albumTitle ?: "Unbekannt", v.first.artist, v.second.plays, v.second.ms, cover)
        }.sortedWith(compareByDescending<WrappedItem> { it.listenedMs }.thenByDescending { it.plays }).take(5)

        // Genre-Mix
        val genreMs = HashMap<String, Long>()
        for (p in plays) for (g in input.genres[p.songId].orEmpty()) genreMs.merge(g.name, p.listenedMs, Long::plus)
        val genreTotal = genreMs.values.sum().coerceAtLeast(1)
        val topGenres = genreMs.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value.toFloat() / genreTotal }

        // Tageszeit
        val heat = Array(7) { LongArray(24) }
        val hours = LongArray(24)
        for (p in plays) {
            val t = Instant.ofEpochMilli(p.startedAt).atZone(zone)
            heat[t.dayOfWeek.value - 1][t.hour] += p.listenedMs
            hours[t.hour] += p.listenedMs
        }
        val peakHour = hours.indices.maxByOrNull { hours[it] }?.takeIf { hours[it] > 0 }
        fun sum(range: List<Int>) = range.sumOf { hours[it] }
        val buckets = mapOf(
            ListenerType.EARLY_BIRD to sum((5..9).toList()),
            ListenerType.DAY to sum((10..16).toList()),
            ListenerType.EVENING to sum((17..21).toList()),
            ListenerType.NIGHT_OWL to sum((22..23).toList() + (0..4).toList()),
        )
        val listenerType = buckets.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key

        // Längste Serie im Zeitraum
        val days = plays.filter { it.counted }.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }.toSortedSet()
        var longest = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in days) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            longest = maxOf(longest, run)
            prev = d
        }

        // Neu entdeckt: erste Wiedergabe überhaupt liegt im Zeitraum
        val firstPlay = HashMap<String, Long>()
        for (p in all) firstPlay.merge(p.songId, p.startedAt, ::minOf)
        val discovered = firstPlay.filterValues { it >= period.from && it < period.to }
        val loggingSince = all.minOfOrNull { it.startedAt }
        val firstDiscovery = discovered.keys
            .mapNotNull { id -> bySong[id]?.let { ps -> id to ps } }
            .maxByOrNull { (_, ps) -> ps.sumOf { it.listenedMs } }
            ?.let { (id, ps) -> input.songs[id]?.let { s -> WrappedItem(id, s.title ?: "Unbekannt", s.artist, ps.count { it.counted }, ps.sumOf { it.listenedMs }, s.coverKey) } }

        // Lieblingsmonat
        val byMonth = plays.groupBy { YearMonth.from(Instant.ofEpochMilli(it.startedAt).atZone(zone)) }
            .mapValues { (_, v) -> v.sumOf { it.listenedMs } }
        val favMonth = byMonth.maxByOrNull { it.value }

        return WrappedData(
            period = period,
            totalMs = plays.sumOf { it.listenedMs },
            plays = plays.count { it.counted },
            distinctSongs = bySong.size,
            distinctArtists = artistAcc.size,
            topSongs = topSongs,
            topArtists = topArtists,
            topAlbums = topAlbums,
            topGenres = topGenres,
            listenerType = listenerType,
            peakHour = peakHour,
            heatmap = heat,
            longestStreak = longest,
            newDiscoveries = discovered.size,
            firstDiscovery = firstDiscovery,
            favoriteMonth = favMonth?.key?.month?.getDisplayName(TextStyle.FULL_STANDALONE, Locale.GERMAN),
            favoriteMonthMs = favMonth?.value ?: 0,
            loggingSince = loggingSince,
        )
    }
}
