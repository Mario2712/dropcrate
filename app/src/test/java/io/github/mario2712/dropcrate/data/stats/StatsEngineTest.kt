package io.github.mario2712.dropcrate.data.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StatsEngineTest {
    private val zone = ZoneId.of("Europe/Vienna")
    // Mittwoch, 18. November 2026, 12:00
    private val now = at(2026, 11, 18, 12)

    private fun at(y: Int, m: Int, d: Int, h: Int = 10) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun play(song: String, time: Long, ms: Long = 180_000, counted: Boolean = true) = Play(song, time, ms, counted, !counted)
    private fun song(id: String, album: Long? = 1, year: Int? = 1999, cover: Boolean = true, lyrics: Boolean = false, plays: Int = 0) =
        SongInfo(id, "T-$id", "A-$id", album, "Album $album", 200_000, year, cover, lyrics, true, plays)

    private val songs = mapOf("a" to song("a"), "b" to song("b", album = 2, year = 2005, cover = false), "c" to song("c", album = null, year = null, plays = 0))

    private fun engine(plays: List<Play>, extra: StatsInput.() -> StatsInput = { this }) =
        StatsEngine(StatsInput(plays, songs).extra(), zone, now)

    @Test
    fun `overview sums listening per period`() {
        val e = engine(
            listOf(
                play("a", at(2026, 11, 18, 9)),               // heute
                play("a", at(2026, 11, 16)),                  // Montag dieser Woche
                play("b", at(2026, 11, 2)),                   // diesen Monat
                play("b", at(2026, 3, 1)),                    // dieses Jahr
                play("c", at(2025, 12, 31), counted = false), // letztes Jahr, übersprungen
            ),
        )
        val o = e.overview()
        assertEquals(180_000L, o.todayMs)
        assertEquals(360_000L, o.weekMs)
        assertEquals(540_000L, o.monthMs)
        assertEquals(720_000L, o.yearMs)
        assertEquals(900_000L, o.totalMs)
        assertEquals(4, o.plays)
        assertEquals(2, o.distinctSongs)
    }

    @Test
    fun `streak counts consecutive days and tolerates nothing played yet today`() {
        val plays = listOf(at(2026, 11, 17), at(2026, 11, 16), at(2026, 11, 15), at(2026, 11, 13)).map { play("a", it) }
        assertEquals(3, engine(plays).streak())
        assertEquals(4, engine(plays + play("a", at(2026, 11, 18, 8))).streak())
        assertEquals(0, engine(listOf(play("a", at(2026, 11, 10)))).streak())
        // nur übersprungene Titel zählen nicht
        assertEquals(0, engine(listOf(play("a", at(2026, 11, 18, 8), counted = false))).streak())
    }

    @Test
    fun `top songs by count and by time`() {
        val plays = listOf(
            play("a", at(2026, 11, 17)), play("a", at(2026, 11, 16)),
            play("b", at(2026, 11, 17), ms = 600_000),
            play("c", at(2026, 11, 17), counted = false, ms = 900_000),
        )
        val byCount = engine(plays).top(StatPeriod.WEEK, StatCategory.SONGS, StatMetric.COUNT)
        assertEquals(listOf("a", "b"), byCount.map { it.key })
        assertEquals("T-a", byCount[0].label)
        val byTime = engine(plays).top(StatPeriod.WEEK, StatCategory.SONGS, StatMetric.TIME)
        assertEquals(listOf("c", "b", "a"), byTime.map { it.key })
    }

    @Test
    fun `top respects the period`() {
        val plays = listOf(play("a", at(2026, 11, 17)), play("b", at(2026, 10, 1)), play("b", at(2026, 10, 2)))
        assertEquals(listOf("a"), engine(plays).top(StatPeriod.WEEK, StatCategory.SONGS, StatMetric.COUNT).map { it.key })
        assertEquals(listOf("b", "a"), engine(plays).top(StatPeriod.YEAR, StatCategory.SONGS, StatMetric.COUNT).map { it.key })
    }

    @Test
    fun `top artists split multiple artists and albums group songs`() {
        val plays = listOf(play("a", at(2026, 11, 17)), play("b", at(2026, 11, 17)), play("c", at(2026, 11, 17)))
        val e = engine(plays) {
            copy(artists = mapOf("a" to listOf(Ref(1, "Queen")), "b" to listOf(Ref(1, "Queen"), Ref(2, "Bowie")), "c" to listOf(Ref(2, "Bowie"))))
        }
        val artists = e.top(StatPeriod.ALL, StatCategory.ARTISTS, StatMetric.COUNT)
        assertEquals(mapOf("Queen" to 2, "Bowie" to 2), artists.associate { it.label to it.plays })
        val albums = e.top(StatPeriod.ALL, StatCategory.ALBUMS, StatMetric.COUNT)
        assertEquals(listOf("1", "2"), albums.map { it.key }.sorted())
    }

    @Test
    fun `daily weekly and heatmap`() {
        val plays = listOf(play("a", at(2026, 11, 18, 9)), play("a", at(2026, 11, 16, 21)), play("b", at(2026, 11, 9, 21)))
        val e = engine(plays)
        val daily = e.daily(7)
        assertEquals(7, daily.size)
        assertEquals(180_000L, daily.last().second)
        assertEquals(0L, daily[daily.size - 2].second)
        assertEquals(180_000L, daily[daily.size - 3].second)
        val weekly = e.weekly(2)
        assertEquals(listOf(180_000L, 360_000L), weekly.map { it.second })
        val heat = e.heatmap()
        assertEquals(180_000L, heat[2][9])  // Mittwoch 9 Uhr
        assertEquals(360_000L, heat[0][21]) // zwei Montage 21 Uhr
    }

    @Test
    fun `library and tag quality`() {
        val e = engine(emptyList()) {
            copy(genres = mapOf("a" to listOf(Ref(1, "Rock")), "b" to listOf(Ref(1, "Rock"), Ref(2, "Pop"))), localFiles = 2, localBytes = 10)
        }
        val l = e.library()
        assertEquals(3, l.songs)
        assertEquals(2, l.albums)
        assertEquals(listOf("Rock" to 2, "Pop" to 1), l.genres)
        assertEquals(listOf("1990er" to 1, "2000er" to 1), l.decades)
        assertEquals(3, l.neverPlayed)
        val q = e.tagQuality()
        assertEquals(1, q.withoutCover)
        assertEquals(1, q.withoutYear)
        assertEquals(1, q.withoutGenre)
        assertEquals(3, q.withoutLyrics)
    }

    @Test
    fun `listening format`() {
        assertEquals("42 min", StatsEngine.formatListening(42 * 60_000L))
        assertEquals("2:05 h", StatsEngine.formatListening(125 * 60_000L))
    }

    @Test
    fun `skip metric ranks by skips with rate and average`() {
        val e = engine(
            listOf(
                play("a", at(2026, 11, 10), ms = 20_000, counted = false),
                play("a", at(2026, 11, 11), ms = 40_000, counted = false),
                play("a", at(2026, 11, 12)),
                play("b", at(2026, 11, 12)),
            ),
        )
        val top = e.top(StatPeriod.ALL, StatCategory.SONGS, StatMetric.SKIPS)
        assertEquals(listOf("a"), top.map { it.key })
        assertEquals(2, top[0].skips)
        assertEquals(66, top[0].skipPercent)
        assertEquals(30_000L, top[0].avgSkipAfterMs)
    }

    @Test
    fun `decade comparison and unheard albums`() {
        val e = engine(listOf(play("b", at(2026, 11, 2))))
        val d = e.decadeComparison()
        assertEquals(listOf("1990er", "2000er"), d.map { it.label })
        assertEquals(0.5f, d[0].library)
        assertEquals(1f, d[1].listened)
        // Album 1 (Titel a) wurde nie gehört, Album 2 (Titel b) schon; c hat kein Album
        assertEquals(listOf(1L), e.unheardAlbums().map { it.albumId })
    }

    @Test
    fun `milestones for plays hours and streaks`() {
        val plays = (0 until 100).map { i -> play(if (i % 2 == 0) "a" else "b", at(2026, 11, 1) + i * 60_000L, ms = 400_000) } +
            (1..7).map { d -> play("a", at(2026, 11, 2 + d)) }
        val e = engine(plays, extra = { copy(artists = mapOf("a" to listOf(Ref(1, "X")), "b" to listOf(Ref(2, "Y")))) })
        val (reached, next) = e.milestones()
        val titles = reached.map { it.title }
        assertTrue(titles.contains("100. Wiedergabe"))
        assertTrue(titles.contains("10 Stunden Musik"))
        assertTrue(titles.contains("7 Tage in Folge"))
        assertTrue(titles.contains("5 Stunden X"))
        assertEquals("250 Wiedergaben", next.first().title)
    }
}
