package io.github.mario2712.dropcrate.data.library

import androidx.room.Room
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.db.FileStatus
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.tags.ByteArraySource
import io.github.mario2712.dropcrate.data.tags.MultiValueSplitter
import io.github.mario2712.dropcrate.data.tags.TestAudio
import io.github.mario2712.dropcrate.data.tags.TestAudio.Frame
import io.github.mario2712.dropcrate.data.tags.TestAudio.apicData
import io.github.mario2712.dropcrate.data.tags.TestAudio.textFrameData
import io.github.mario2712.dropcrate.data.tags.TestAudio.txxxData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import android.app.Application
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class LibraryIndexerTest {

    private lateinit var db: DropcrateDatabase
    private lateinit var indexer: LibraryIndexer
    private val covers = FakeCoverStore()
    private var now = 1_000L
    private var idCounter = 0

    /** Simuliertes Dateisystem: relativer Pfad → (Bytes, mtime). */
    private val files = linkedMapOf<String, Pair<ByteArray, Long>>()
    private var openCount = 0

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        indexer = LibraryIndexer(db, covers, clock = { now }, newId = { "song-${++idCounter}" })
    }

    @After
    fun tearDown() = db.close()

    // ---------- Hilfen ----------

    private fun mp3(
        title: String? = "Title",
        artist: String? = "Artist",
        album: String? = "Album",
        albumArtist: String? = null,
        genre: String? = null,
        grouping: String? = null,
        composer: String? = null,
        year: String? = null,
        track: String? = null,
        dropcrateId: String? = null,
        cover: ByteArray? = null,
        audioSeed: Int = 1,
        frames: Int = 40,
        extra: List<Frame> = emptyList(),
    ): ByteArray {
        val f = mutableListOf<Frame>()
        f += extra
        title?.let { f += Frame("TIT2", textFrameData(3, it)) }
        artist?.let { f += Frame("TPE1", textFrameData(3, it)) }
        album?.let { f += Frame("TALB", textFrameData(3, it)) }
        albumArtist?.let { f += Frame("TPE2", textFrameData(3, it)) }
        genre?.let { f += Frame("TCON", textFrameData(3, it)) }
        grouping?.let { f += Frame("TIT1", textFrameData(3, it)) }
        composer?.let { f += Frame("TCOM", textFrameData(3, it)) }
        year?.let { f += Frame("TDRC", textFrameData(3, it)) }
        track?.let { f += Frame("TRCK", textFrameData(3, it)) }
        dropcrateId?.let { f += Frame("TXXX", txxxData("DROPCRATE_ID", it)) }
        cover?.let { f += Frame("APIC", apicData(it)) }
        return TestAudio.tag(4, f, padding = 64) + TestAudio.audioStream(frames, seed = audioSeed)
    }

    private fun put(path: String, bytes: ByteArray, mtime: Long = now) {
        files[path] = bytes to mtime
    }

    private fun scan(
        splitter: MultiValueSplitter = MultiValueSplitter(),
        source: FileSource = FileSource.LOCAL,
    ): IndexResult = runBlocking {
        now += 1000
        indexer.indexSource(
            source = source,
            discovered = files.map { (path, v) -> DiscoveredFile(path, v.first.size.toLong(), v.second) },
            splitter = splitter,
            open = { openCount++; ByteArraySource(files.getValue(it.relativePath).first) },
        )
    }

    private fun markFavorite(songId: String) =
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO user_song_state (songId, favorite, playCount, skipCount) VALUES (?, 1, 0, 0)",
            arrayOf(songId),
        )

    private fun songs() = runBlocking { db.indexDao().allSongs() }
    private fun filesOf(songId: String) = runBlocking { db.indexDao().filesOfSong(songId) }
    private fun localFiles() = runBlocking { db.indexDao().filesBySource(FileSource.LOCAL) }
    private fun persons(role: PersonRole) = runBlocking { db.browseDao().observePersons(role, 0, "").first() }

    // ---------- Grundfunktion ----------

    @Test
    fun `new files create songs albums persons genres and collections`() {
        put(
            "Avenged Sevenfold/2005_City of Evil/01 Beast.mp3",
            mp3(
                title = "Beast and the Harlot", artist = "Avenged Sevenfold", album = "City of Evil",
                genre = "Heavy Metal; Hard Rock", grouping = "Lieblingsalben", composer = "The Rev & M. Shadows",
                year = "2005", track = "1/11",
            ),
        )
        val r = scan()
        assertEquals(1, r.added)

        val song = songs().single()
        assertEquals("Beast and the Harlot", song.title)
        assertEquals(2005, song.year)
        assertEquals(1, song.trackNo)
        assertEquals(11, song.trackTotal)
        assertEquals("Avenged Sevenfold", song.artistDisplay)
        assertNotNull(song.audioFingerprint)
        assertNotNull(song.metadataKey)

        val albums = runBlocking { db.browseDao().observeAlbums(0, "").first() }
        assertEquals("City of Evil", albums.single().title)
        assertEquals("Avenged Sevenfold", albums.single().albumArtistDisplay)
        assertEquals(2005, albums.single().year)

        assertEquals(listOf("Avenged Sevenfold"), persons(PersonRole.ARTIST).map { it.name })
        assertEquals(listOf("M. Shadows", "The Rev"), persons(PersonRole.COMPOSER).map { it.name })
        assertEquals(listOf("Hard Rock", "Heavy Metal"), runBlocking { db.browseDao().observeGenres(0, "").first() }.map { it.name })
        assertEquals(listOf("Lieblingsalben"), runBlocking { db.browseDao().observeCollections(0, "").first() }.map { it.name })
    }

    @Test
    fun `album artist is inferred from first artist when missing`() {
        put("a.mp3", mp3(artist = "Hayley Williams; Phoebe Bridgers", albumArtist = null))
        scan()
        val albumArtists = persons(PersonRole.ALBUM_ARTIST)
        assertEquals(listOf("Hayley Williams"), albumArtists.map { it.name })
        val songId = songs().single().songId
        val refs = runBlocking {
            db.query("SELECT inferred FROM song_person WHERE songId = ? AND role = 'ALBUM_ARTIST'", arrayOf(songId))
                .use { c -> c.moveToFirst(); c.getInt(0) }
        }
        assertEquals(1, refs)
    }

    @Test
    fun `tagged album artist is not inferred and groups album`() {
        put("1.mp3", mp3(title = "T1", artist = "Guest A", albumArtist = "Alan Silvestri", album = "The Avengers", track = "1", audioSeed = 1))
        put("2.mp3", mp3(title = "T2", artist = "Guest B", albumArtist = "Alan Silvestri", album = "The Avengers", track = "2", audioSeed = 2))
        scan()
        val albums = runBlocking { db.browseDao().observeAlbums(0, "").first() }
        assertEquals(1, albums.size)
        assertEquals(2, albums.single().songCount)
        assertEquals(listOf("Alan Silvestri"), persons(PersonRole.ALBUM_ARTIST).map { it.name })
    }

    @Test
    fun `songs without album have no album`() {
        put("x.mp3", mp3(album = null))
        scan()
        assertNull(songs().single().albumId)
        assertTrue(runBlocking { db.browseDao().observeAlbums(0, "").first() }.isEmpty())
    }

    @Test
    fun `file without tags is indexed with filename fallback data`() {
        put("Unknown/track01.mp3", TestAudio.audioStream(20))
        scan()
        val song = songs().single()
        assertNull(song.title)
        assertNull(song.artistDisplay)
        val row = runBlocking { db.browseDao().songsByIds(listOf(song.songId)) }.single()
        assertEquals("Unknown/track01.mp3", row.relativePath)
        assertTrue(row.available)
    }

    @Test
    fun `cover is stored once and assigned to song and album`() {
        val cover = byteArrayOf(9, 9, 9, 9)
        put("1.mp3", mp3(title = "A", cover = cover, track = "1", audioSeed = 1))
        put("2.mp3", mp3(title = "B", cover = cover, track = "2", audioSeed = 2))
        scan()
        assertEquals(1, covers.saved.size)
        val key = covers.saved.keys.single()
        assertTrue(songs().all { it.coverKey == key })
        assertEquals(key, runBlocking { db.browseDao().observeAlbums(0, "").first() }.single().coverKey)
    }

    // ---------- Inkrementeller Scan ----------

    @Test
    fun `unchanged files are not read again`() {
        put("a.mp3", mp3(audioSeed = 1))
        put("b.mp3", mp3(title = "B", audioSeed = 2))
        scan()
        assertEquals(2, openCount)
        val r = scan()
        assertEquals(2, openCount)
        assertEquals(2, r.unchanged)
        assertEquals(0, r.added)
    }

    @Test
    fun `tag edit keeps song identity`() {
        put("a.mp3", mp3(title = "Old Title"))
        scan()
        val id = songs().single().songId
        put("a.mp3", mp3(title = "New Title", genre = "Rock"), mtime = now + 5)
        val r = scan()
        assertEquals(1, r.updated)
        val song = songs().single()
        assertEquals(id, song.songId)
        assertEquals("New Title", song.title)
    }

    @Test
    fun `deleted file is marked missing and song with favorite is kept`() {
        put("a.mp3", mp3())
        scan()
        val id = songs().single().songId
        markFavorite(id)
        files.clear()
        val r = scan()
        assertEquals(1, r.missing)
        assertEquals(1, songs().size)
        assertEquals(FileStatus.MISSING, filesOf(id).single().status)
        // Nicht verfügbare Songs erscheinen nicht in den Tabs
        assertTrue(runBlocking { db.browseDao().observeAlbums(0, "").first() }.isEmpty())
        assertEquals(0, runBlocking { db.browseDao().observeAvailableSongCount().first() })
    }

    @Test
    fun `file restored at the same path becomes available again with same song`() {
        val bytes = mp3()
        put("a.mp3", bytes, mtime = 500)
        scan()
        val id = songs().single().songId
        files.clear()
        scan()
        put("a.mp3", bytes, mtime = 500)
        scan()
        assertEquals(id, songs().single().songId)
        assertEquals(FileStatus.OK, filesOf(id).single().status)
    }

    @Test
    fun `file copied back at a different path keeps song identity and user state`() {
        val bytes = mp3(title = "Fav Song")
        put("old/path/song.mp3", bytes)
        scan()
        val id = songs().single().songId
        markFavorite(id)
        files.clear()
        scan() // gelöscht
        // Datei kommt mit anderen Tags und anderem Pfad zurück (z. B. aus der Dropbox kopiert)
        put("new/place/renamed.mp3", mp3(title = "Fav Song (edited)"))
        scan()
        assertEquals(1, songs().size)
        assertEquals(id, songs().single().songId)
        val fileRows = filesOf(id)
        assertEquals(listOf("new/place/renamed.mp3"), fileRows.map { it.relativePath })
        val fav = runBlocking { db.query("SELECT favorite FROM user_song_state WHERE songId = ?", arrayOf(id)).use { it.moveToFirst(); it.getInt(0) } }
        assertEquals(1, fav)
    }

    @Test
    fun `file moved within one scan keeps song and old row is removed`() {
        val bytes = mp3()
        put("a/song.mp3", bytes)
        scan()
        val id = songs().single().songId
        files.clear()
        put("b/song.mp3", bytes)
        val r = scan()
        assertEquals(1, r.moved)
        assertEquals(0, r.missing)
        assertEquals(listOf("b/song.mp3"), filesOf(id).map { it.relativePath })
    }

    @Test
    fun `dropcrate id in tag links file to song`() {
        put("a.mp3", mp3(title = "X", dropcrateId = "fixed-id", audioSeed = 1))
        scan()
        val id = songs().single().songId
        files.clear()
        scan()
        // Völlig andere Audiodaten und Tags, aber gleiche Dropcrate-ID
        put("z.mp3", mp3(title = "Y", artist = "Other", dropcrateId = "fixed-id", audioSeed = 9))
        scan()
        assertEquals(id, songs().single().songId)
    }

    @Test
    fun `foreign dropcrate id with clearly different length does not hijack another song`() {
        put("Paramore/whoa.mp3", mp3(title = "Whoa", artist = "Paramore", dropcrateId = "whoa-id", audioSeed = 1, frames = 40))
        scan()
        val whoa = songs().single().songId
        // Andere Datei, die versehentlich die Dropcrate-ID von „Whoa“ trägt, aber deutlich länger ist
        put("Rise Against/07.mp3", mp3(title = "A Beautiful Indifference", artist = "Rise Against", dropcrateId = "whoa-id", audioSeed = 7, frames = 400))
        scan()
        val all = songs()
        assertEquals(2, all.size)
        val other = all.single { it.songId != whoa }
        assertEquals("A Beautiful Indifference", other.title)
    }

    @Test
    fun `metadata key with similar duration matches re-encoded file`() {
        put("a.mp3", mp3(title = "Same", track = "3", audioSeed = 1, frames = 40))
        scan()
        val id = songs().single().songId
        files.clear()
        scan()
        put("b.mp3", mp3(title = "same ", track = "3", audioSeed = 7, frames = 41)) // ~26 ms länger
        scan()
        assertEquals(1, songs().size)
        assertEquals(id, songs().single().songId)
    }

    @Test
    fun `metadata key with very different duration creates new song`() {
        put("a.mp3", mp3(title = "Same", track = "3", audioSeed = 1, frames = 40))
        scan()
        files.clear()
        scan()
        put("b.mp3", mp3(title = "Same", track = "3", audioSeed = 7, frames = 400))
        scan()
        assertEquals(2, songs().size)
    }

    @Test
    fun `same title on different album is a different song`() {
        put("a.mp3", mp3(title = "Intro", album = "Album 1", audioSeed = 1))
        put("b.mp3", mp3(title = "Intro", album = "Album 2", audioSeed = 2))
        scan()
        assertEquals(2, songs().size)
    }

    @Test
    fun `replacing file at same path with different song creates new song`() {
        put("a.mp3", mp3(title = "First", audioSeed = 1))
        scan()
        val first = songs().single().songId
        put("a.mp3", mp3(title = "Completely Different", artist = "Else", audioSeed = 5), mtime = now + 10)
        scan()
        val current = filesOf(first)
        assertTrue(current.isEmpty())
        assertEquals(2, songs().size)
    }

    @Test
    fun `unreadable file is counted as failed and not marked missing`() {
        put("a.mp3", mp3())
        scan()
        val id = songs().single().songId
        put("a.mp3", mp3(title = "changed"), mtime = now + 1)
        val r = runBlocking {
            now += 1000
            indexer.indexSource(
                FileSource.LOCAL,
                files.map { (p, v) -> DiscoveredFile(p, v.first.size.toLong(), v.second) },
                MultiValueSplitter(),
                open = { throw java.io.IOException("busy") },
            )
        }
        assertEquals(1, r.failed)
        assertEquals(FileStatus.OK, filesOf(id).single().status)
    }

    // ---------- Aufteilen & Aufräumen ----------

    @Test
    fun `exceptions are respected and resplit updates persons`() {
        put("a.mp3", mp3(artist = "AC/DC"))
        scan()
        assertEquals(listOf("AC", "DC"), persons(PersonRole.ARTIST).map { it.name })
        runBlocking { indexer.resplitAll(MultiValueSplitter(exceptions = listOf("AC/DC"))) }
        assertEquals(listOf("AC/DC"), persons(PersonRole.ARTIST).map { it.name })
        assertEquals("AC/DC", songs().single().artistDisplay)
    }

    @Test
    fun `resplit with changed separators reassigns album artist key`() {
        put("a.mp3", mp3(albumArtist = "Simon & Garfunkel", album = "Bookends"))
        scan()
        assertEquals("Simon; Garfunkel", runBlocking { db.browseDao().observeAlbums(0, "").first() }.single().albumArtistDisplay)
        runBlocking { indexer.resplitAll(MultiValueSplitter(separators = listOf(";"))) }
        val albums = runBlocking { db.browseDao().observeAlbums(0, "").first() }
        assertEquals(listOf("Simon & Garfunkel"), albums.map { it.albumArtistDisplay })
    }

    @Test
    fun `genres no longer used are removed after retag`() {
        put("a.mp3", mp3(genre = "Rock"))
        scan()
        put("a.mp3", mp3(genre = "Pop"), mtime = now + 3)
        scan()
        assertEquals(listOf("Pop"), runBlocking { db.browseDao().observeGenres(0, "").first() }.map { it.name })
    }

    @Test
    fun `library area separates soundtrack folders`() {
        put("Scores/Avengers/01.mp3", mp3(title = "Portals", artist = "Alan Silvestri", album = "Avengers Endgame", genre = "Score", audioSeed = 21))
        put("Rock/Paramore/01.mp3", mp3(title = "Misery Business", artist = "Paramore", album = "Riot!", genre = "Rock", audioSeed = 22))
        scan()
        val dao = db.browseDao()
        val f = "|scores|"
        runBlocking {
            assertEquals(listOf("Avengers Endgame"), dao.observeAlbums(1, f).first().map { it.title })
            assertEquals(listOf("Riot!"), dao.observeAlbums(2, f).first().map { it.title })
            assertEquals(2, dao.observeAlbums(0, f).first().size)
            assertEquals(listOf("Paramore"), dao.observePersons(PersonRole.ARTIST, 2, f).first().map { it.name })
            assertEquals(listOf("Score"), dao.observeGenres(1, f).first().map { it.name })
            // Groß-/Kleinschreibung des Ordners egal, andere Ordner zählen nicht
            assertEquals(2, dao.observeAlbums(2, "|filmmusik|").first().size)
        }
    }

    @Test
    fun `also on album adds the song to further albums`() {
        val westworld = { n: Int -> "Westworld Season $n" }
        put("Scores/S1/01.mp3", mp3(title = "Main Title", artist = "Ramin Djawadi", album = westworld(1), track = "1", audioSeed = 31,
            extra = listOf(TestAudio.Frame("TXXX", TestAudio.txxxData("DROPCRATE_ALSO_ON", "${westworld(2)} | | 1 | 1")))))
        put("Scores/S2/02.mp3", mp3(title = "Other", artist = "Ramin Djawadi", album = westworld(2), track = "2", audioSeed = 32))
        scan()
        val dao = db.browseDao()
        runBlocking {
            val albums = dao.observeAlbums(0, "").first().associateBy { it.title }
            assertEquals(1, albums.getValue(westworld(1)).songCount)
            assertEquals(2, albums.getValue(westworld(2)).songCount)
            val s2 = albums.getValue(westworld(2)).albumId
            val extra = dao.observeExtraSongsOfAlbum(s2).first().single()
            assertEquals("Main Title", extra.title)
            assertEquals(1, extra.trackNo)
            assertEquals(westworld(2), extra.albumTitle)
        }
        // Eintrag entfernt → Song verschwindet wieder aus Staffel 2
        put("Scores/S1/01.mp3", mp3(title = "Main Title", artist = "Ramin Djawadi", album = westworld(1), track = "1", audioSeed = 31), mtime = now + 5)
        scan()
        runBlocking {
            assertEquals(1, dao.observeAlbums(0, "").first().single { it.title == westworld(2) }.songCount)
        }
    }

    @Test
    fun `soundtrack album with an original song stays in the soundtrack area`() {
        put("Scores/Falcon/01.mp3", mp3(title = "Main Theme", artist = "Henry Jackman", album = "Falcon Score", albumArtist = "Henry Jackman", audioSeed = 41))
        put("Curtis Harding/Face Your Fear/05.mp3", mp3(title = "On and On", artist = "Curtis Harding", album = "Face Your Fear", audioSeed = 42,
            extra = listOf(TestAudio.Frame("TXXX", TestAudio.txxxData("DROPCRATE_ALSO_ON", "Falcon Score | Henry Jackman | 1 | 26")))))
        scan()
        val dao = db.browseDao()
        val f = "|scores|"
        runBlocking {
            assertEquals(listOf("Face Your Fear"), dao.observeAlbums(2, f).first().map { it.title })
            val st = dao.observeAlbums(1, f).first().single()
            assertEquals("Falcon Score", st.title)
            assertEquals(2, st.songCount)
        }
    }

    @Test
    fun `also on album of another album artist is not listed for the score composer`() {
        put("Scores/Falcon/26.mp3", mp3(title = "On and On", artist = "Curtis Harding", album = "Falcon Score", albumArtist = "Henry Jackman", audioSeed = 51,
            extra = listOf(TestAudio.Frame("TXXX", TestAudio.txxxData("DROPCRATE_ALSO_ON", "Face Your Fear | Curtis Harding | 1 | 3")))))
        put("Scores/Falcon/01.mp3", mp3(title = "Main", artist = "Henry Jackman", album = "Falcon Score", albumArtist = "Henry Jackman", audioSeed = 52))
        scan()
        val dao = db.browseDao()
        runBlocking {
            val henry = dao.observePersons(PersonRole.ALBUM_ARTIST, 0, "").first().single { it.name == "Henry Jackman" }
            assertEquals(listOf("Falcon Score"), dao.observeAlbumsOfPerson(henry.id, PersonRole.ALBUM_ARTIST).first().map { it.title })
            // Curtis Harding ist Album-Künstler von „Face Your Fear“ (nur über „Auch auf Album“)
            val curtisAa = dao.observePersons(PersonRole.ALBUM_ARTIST, 0, "").first().single { it.name == "Curtis Harding" }
            assertEquals(listOf("Face Your Fear"), dao.observeAlbumsOfPerson(curtisAa.id, PersonRole.ALBUM_ARTIST).first().map { it.title })
            assertEquals(listOf("On and On"), dao.observeSongsOfPerson(curtisAa.id, PersonRole.ALBUM_ARTIST).first().map { it.title })
            assertTrue(dao.observePersons(PersonRole.ALBUM_ARTIST, 2, "|scores|").first().any { it.name == "Curtis Harding" })
            val curtis = dao.observePersons(PersonRole.ARTIST, 0, "").first().single { it.name == "Curtis Harding" }
            assertEquals(setOf("Falcon Score", "Face Your Fear"), dao.observeAlbumsOfPerson(curtis.id, PersonRole.ARTIST).first().map { it.title }.toSet())
            // Reines „Auch auf Album“-Album: in beiden Bereichen
            val f = "|scores|"
            assertTrue(dao.observeAlbums(2, f).first().any { it.title == "Face Your Fear" })
            assertTrue(dao.observeAlbums(1, f).first().any { it.title == "Face Your Fear" })
            assertTrue(dao.observeAlbums(2, f).first().none { it.title == "Falcon Score" })
            // Album-Info „nur Musik“: nicht mehr unter Soundtracks, Album-Künstler ebenso
            db.indexDao().upsertAlbumInfo(io.github.mario2712.dropcrate.data.db.AlbumInfoEntity("Face Your Fear", "Curtis Harding", 2017, null, 2))
            assertTrue(dao.observeAlbums(1, f).first().none { it.title == "Face Your Fear" })
            assertEquals(2017, dao.observeAlbums(2, f).first().single { it.title == "Face Your Fear" }.year)
            assertTrue(dao.observePersons(PersonRole.ALBUM_ARTIST, 1, f).first().none { it.name == "Curtis Harding" })
            assertTrue(dao.observePersons(PersonRole.ALBUM_ARTIST, 2, f).first().any { it.name == "Curtis Harding" })
            db.indexDao().upsertAlbumInfo(io.github.mario2712.dropcrate.data.db.AlbumInfoEntity("Face Your Fear", "Curtis Harding", 2017, null, 1))
            assertTrue(dao.observePersons(PersonRole.ALBUM_ARTIST, 2, f).first().none { it.name == "Curtis Harding" })
        }
        // Später kommt eine eigene Datei dazu: dann zählen deren Jahr und Ordner, nicht die Album-Infos
        put("Curtis Harding/Face Your Fear/01.mp3", mp3(title = "Wednesday Morning Atonement", artist = "Curtis Harding", album = "Face Your Fear",
            albumArtist = "Curtis Harding", year = "2017", audioSeed = 53))
        runBlocking { db.indexDao().upsertAlbumInfo(io.github.mario2712.dropcrate.data.db.AlbumInfoEntity("Face Your Fear", "Curtis Harding", 1999, null, 1)) }
        scan()
        runBlocking {
            val ffAlbum = dao.observeAlbums(2, "|scores|").first().single { it.title == "Face Your Fear" }
            assertEquals(2017, ffAlbum.year)
            assertEquals(2, ffAlbum.songCount)
            assertTrue(dao.observeAlbums(1, "|scores|").first().none { it.title == "Face Your Fear" })
        }
    }

    @Test
    fun `browse queries only count available songs`() {
        put("a.mp3", mp3(title = "A", artist = "Shared", audioSeed = 1))
        put("b.mp3", mp3(title = "B", artist = "Shared", audioSeed = 2))
        scan()
        assertEquals(2, persons(PersonRole.ARTIST).single().songCount)
        files.remove("b.mp3")
        scan()
        assertEquals(1, persons(PersonRole.ARTIST).single().songCount)
    }

    @Test
    fun `songs of person are ordered by year`() {
        put("1.mp3", mp3(title = "New", artist = "Band", album = "B", year = "2010", audioSeed = 1))
        put("2.mp3", mp3(title = "Old", artist = "Band", album = "A", year = "2001", audioSeed = 2))
        scan()
        val personId = persons(PersonRole.ARTIST).single().id
        val list = runBlocking { db.browseDao().observeSongsOfPerson(personId, PersonRole.ARTIST).first() }
        assertEquals(listOf("Old", "New"), list.map { it.title })
    }

    @Test
    fun `dropbox source does not overwrite metadata of song with local file`() {
        val local = mp3(title = "Local Title")
        put("a.mp3", local)
        scan(source = FileSource.LOCAL)
        val id = songs().single().songId
        // Gleiche Audiodaten in der Dropbox, andere Tags
        files.clear()
        put("a.mp3", mp3(title = "Dropbox Title"))
        scan(source = FileSource.DROPBOX)
        val song = songs().single()
        assertEquals(id, song.songId)
        assertEquals("Local Title", song.title)
        assertEquals(2, filesOf(id).size)
        assertFalse(localFiles().isEmpty())
    }

    @Test
    fun `dropbox files use revision for change detection and keep metadata`() {
        val bytes = mp3(title = "Remote")
        files["a.mp3"] = bytes to 100L
        fun dbxScan(rev: String, mtime: Long = 100L) = runBlocking {
            now += 1000
            indexer.indexSource(
                FileSource.DROPBOX,
                listOf(DiscoveredFile("a.mp3", bytes.size.toLong(), mtime, dropboxId = "id:1", rev = rev, contentHash = "h-$rev")),
                MultiValueSplitter(),
                open = { openCount++; ByteArraySource(bytes) },
            )
        }
        assertEquals(1, dbxScan("r1").added)
        val row = runBlocking { db.indexDao().filesBySource(FileSource.DROPBOX) }.single()
        assertEquals("id:1", row.dropboxId)
        assertEquals("r1", row.rev)
        // Gleiche Revision, andere mtime → unverändert
        assertEquals(1, dbxScan("r1", mtime = 999L).unchanged)
        assertEquals(1, openCount)
        // Neue Revision → neu analysiert
        assertEquals(1, dbxScan("r2").updated)
        assertEquals(2, openCount)
        assertEquals("r2", runBlocking { db.indexDao().filesBySource(FileSource.DROPBOX) }.single().rev)
    }

    @Test
    fun `files indexed without audio data are analyzed again`() {
        put("a.mp3", TestAudio.tag(3, listOf(Frame("TIT2", textFrameData(0, "x")))), mtime = 5) // nur Tag, kein Audio
        scan()
        assertEquals(1, openCount)
        assertNull(localFiles().single().audioFingerprint)
        scan()
        assertEquals(2, openCount) // erneut gelesen
        put("a.mp3", mp3(), mtime = 5)
        scan()
        assertNotNull(localFiles().single().audioFingerprint)
        scan()
        assertEquals(3, openCount) // jetzt vollständig → nicht mehr gelesen
    }

    @Test
    fun `parallel analysis gives same result as sequential`() {
        repeat(30) { i -> put("dir/$i.mp3", mp3(title = "Song $i", track = "${i + 1}", audioSeed = i + 1)) }
        val r = runBlocking {
            now += 1000
            indexer.indexSource(
                FileSource.LOCAL,
                files.map { (p, v) -> DiscoveredFile(p, v.first.size.toLong(), v.second) },
                MultiValueSplitter(),
                open = { ByteArraySource(files.getValue(it.relativePath).first) },
                parallelism = 6,
            )
        }
        assertEquals(30, r.added)
        assertEquals((0 until 30).map { "Song $it" }.toSet(), songs().map { it.title }.toSet())
        assertEquals(30, localFiles().map { it.songId }.toSet().size)
    }

    @Test
    fun `metadata key normalization`() {
        assertEquals(MetadataKey.of("Café  Müller", "A", "B", 1), MetadataKey.of("cafe muller", "a", "b", 1))
        assertNotEquals(MetadataKey.of("Song", "A", "B", 1), MetadataKey.of("Song", "A", "B", 2))
        assertNull(MetadataKey.of(null, "A", "B", 1))
        assertNull(MetadataKey.of("   ", "A", "B", 1))
    }

    private class FakeCoverStore : CoverStore {
        val saved = mutableMapOf<String, ByteArray>()
        override fun save(data: ByteArray): String {
            val key = FileCoverStore.sha1(data)
            saved[key] = data
            return key
        }
        override fun fileFor(key: String): File? = null
    }
}
