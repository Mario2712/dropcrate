package io.github.mario2712.dropcrate.data.lookup

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProvidersTest {

    private val itunesJson = """
        {"resultCount":2,"results":[
          {"collectionName":"The Avengers (Original Motion Picture Soundtrack)","artistName":"Alan Silvestri",
           "releaseDate":"2012-04-30T07:00:00Z","artworkUrl100":"https://is1.mzstatic.com/image/thumb/x/100x100bb.jpg"},
          {"collectionName":"Ohne Bild","artistName":"X"}
        ]}
    """.trimIndent()

    private val mbJson = """
        {"releases":[
          {"id":"abc-123","title":"City of Evil","date":"2005-06-06","artist-credit":[{"name":"Avenged Sevenfold"}]},
          {"title":"ohne id"}
        ]}
    """.trimIndent()

    private val lrclibJson = """
        [
          {"id":1,"trackName":"My Limb","artistName":"Hayley Williams","albumName":"Flowers for Vases / Descansos","duration":215.0,
           "instrumental":false,"plainLyrics":"Line A\nLine B","syncedLyrics":"[00:01.00] Line A\n[00:02.00] Line B"},
          {"id":2,"trackName":"My Limb (Live)","artistName":"Someone","albumName":null,"duration":300.0,
           "instrumental":false,"plainLyrics":null,"syncedLyrics":"[00:01.00]Only synced"},
          {"id":3,"trackName":"My Limb","artistName":"Hayley Williams","duration":216.0,"instrumental":true,"plainLyrics":null,"syncedLyrics":null}
        ]
    """.trimIndent()

    @Test
    fun `itunes parsing and artwork sizes`() {
        val r = ItunesCovers.parse(itunesJson)
        assertEquals(1, r.size)
        assertEquals("Alan Silvestri", r[0].artist)
        assertEquals("2012", r[0].year)
        assertTrue(r[0].fullUrl.endsWith("1200x1200bb.jpg"))
        assertTrue(r[0].thumbnailUrl.endsWith("400x400bb.jpg"))
    }

    @Test
    fun `musicbrainz parsing builds cover art archive urls`() {
        val r = CoverArtArchive.parse(mbJson)
        assertEquals(1, r.size)
        assertEquals("https://coverartarchive.org/release/abc-123/front-1200", r[0].fullUrl)
        assertEquals("Avenged Sevenfold", r[0].artist)
        assertEquals("2005", r[0].year)
    }

    @Test
    fun `invalid json yields empty lists`() {
        assertTrue(ItunesCovers.parse("nonsense").isEmpty())
        assertTrue(CoverArtArchive.parse("{}").isEmpty())
        assertTrue(Lrclib.parse("{\"error\":1}").isEmpty())
    }

    @Test
    fun `urls are encoded`() {
        assertEquals(
            "https://itunes.apple.com/search?media=music&entity=album&limit=25&term=AC%2FDC+Back+in+Black",
            ItunesCovers.searchUrl("AC/DC Back in Black"),
        )
        assertTrue(CoverArtArchive.searchUrl("Hail to the King", "Avenged Sevenfold").contains("release%3A%22Hail+to+the+King%22+AND+artist%3A%22Avenged+Sevenfold%22"))
        assertEquals(
            "https://lrclib.net/api/search?track_name=My+Limb&artist_name=Hayley+Williams",
            Lrclib.searchUrl("My Limb", "Hayley Williams", null),
        )
    }

    @Test
    fun `lrclib parsing and plain text fallback`() {
        val r = Lrclib.parse(lrclibJson)
        assertEquals(3, r.size)
        assertEquals("Line A\nLine B", r[0].plainText())
        assertEquals("Only synced", r[1].plainText())
        assertNull(r[2].plainText())
        assertTrue(r[2].instrumental)
    }

    @Test
    fun `ranking prefers exact title, artist and duration`() {
        val r = Lrclib.rank(Lrclib.parse(lrclibJson), "My Limb", "Hayley Williams", 215_000)
        assertEquals(listOf(1L, 2L, 3L), r.map { it.id })
    }

    @Test
    fun `service combines sources and filters instrumental without text`() = runBlocking {
        val http = FakeHttp(
            mapOf(
                "itunes.apple.com" to itunesJson,
                "musicbrainz.org" to mbJson,
                "lrclib.net" to lrclibJson,
            ),
        )
        val service = MetadataLookupService(http)
        val covers = service.covers("Alan Silvestri", "The Avengers")
        assertEquals(listOf(ItunesCovers.SOURCE, CoverArtArchive.SOURCE), covers.map { it.source })
        val lyrics = service.lyrics("My Limb", "Hayley Williams", "Flowers", 215_000)
        assertEquals(listOf(1L, 2L), lyrics.map { it.id })
        assertTrue(service.covers(null, null).isEmpty())
        assertTrue(service.lyrics("", null, null).isEmpty())
    }

    @Test
    fun `free query searches all sources and errors are tolerated`() = runBlocking {
        val http = FakeHttp(mapOf("itunes.apple.com" to itunesJson), failing = setOf("musicbrainz.org"))
        val covers = MetadataLookupService(http).covers("A", "B", freeQuery = "custom")
        assertEquals(1, covers.size) // Album- und Song-Suche liefern dasselbe Cover → zusammengefasst
        assertTrue(http.requested.any { it.contains("entity=song") })
        assertTrue(http.requested.any { it.contains("musicbrainz") })
        val failing = MetadataLookupService(FakeHttp(emptyMap(), failing = setOf("itunes.apple.com", "musicbrainz.org")))
        assertTrue(failing.covers("A", "B").isEmpty())
    }

    @Test
    fun `lyrics search retries without album`() = runBlocking {
        val http = object : HttpFetcher {
            val urls = mutableListOf<String>()
            override suspend fun text(url: String): String { urls += url; return if (url.contains("album_name")) "[]" else lrclibJson }
            override suspend fun bytes(url: String, maxBytes: Long) = ByteArray(0)
        }
        val r = MetadataLookupService(http).lyrics("My Limb", "Hayley Williams", "Wrong Album")
        assertEquals(2, http.urls.size)
        assertEquals(2, r.size)
    }

    @Test
    fun `compilation artists are ignored and song search is used`() = runBlocking {
        val http = FakeHttp(mapOf("itunes.apple.com" to itunesJson, "musicbrainz.org" to mbJson))
        MetadataLookupService(http).covers(
            albumArtist = "Various Artists",
            album = "Music from and Inspired by Mission: Impossible 2",
            trackArtist = "Metallica",
            title = "I Disappear",
        )
        assertTrue(http.requested.none { it.contains("Various", ignoreCase = true) })
        assertTrue(http.requested.any { it.contains("entity=song") && it.contains("Metallica+I+Disappear") })
        assertTrue(http.requested.any { it.contains("musicbrainz") && !it.contains("artist%3A") })
        assertTrue(CompilationArtists.isCompilation(" Various Artists "))
        assertTrue(CompilationArtists.isCompilation("VA"))
        assertTrue(!CompilationArtists.isCompilation("Metallica"))
    }

    @Test
    fun `lyrics with identical text are merged`() {
        val base = LyricsCandidate(1, "I Disappear", "Metallica", "A", 266.0, "Hey, hey, hey\nHere I go now", null, false)
        val list = listOf(
            base,
            base.copy(id = 2, track = "I disappear", plainLyrics = "hey hey hey\nhere i go now!"),
            base.copy(id = 3, plainLyrics = "Completely different"),
            base.copy(id = 4, plainLyrics = null, syncedLyrics = "[00:01.00]Hey, hey, hey\n[00:02.00]Here I go now"),
        )
        assertEquals(listOf(1L, 3L), Lrclib.dedupe(list).map { it.id })
    }

    private class FakeHttp(private val responses: Map<String, String>, private val failing: Set<String> = emptySet()) : HttpFetcher {
        val requested = mutableListOf<String>()
        override suspend fun text(url: String): String {
            requested += url
            failing.firstOrNull { url.contains(it) }?.let { throw java.io.IOException("offline") }
            return responses.entries.firstOrNull { url.contains(it.key) }?.value ?: throw java.io.IOException("404")
        }
        override suspend fun bytes(url: String, maxBytes: Long) = ByteArray(0)
    }
}
