package io.github.mario2712.dropcrate.data.playlist

import android.app.Application
import androidx.room.Room
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.db.FileStatus
import io.github.mario2712.dropcrate.data.db.SongEntity
import io.github.mario2712.dropcrate.data.db.SongFileEntity
import io.github.mario2712.dropcrate.data.db.UserSongStateEntity
import io.github.mario2712.dropcrate.util.LikePattern
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PlaylistRepositoryTest {

    private lateinit var db: DropcrateDatabase
    private lateinit var repo: PlaylistRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = PlaylistRepository(db, clock = { 1000 })
        runBlocking {
            listOf("a" to "Alpha", "b" to "Beta", "c" to "Gamma 100%", "d" to "Delta").forEachIndexed { i, (id, title) ->
                db.indexDao().insertSong(song(id, title, dateAdded = i.toLong()))
                db.indexDao().insertFile(file(id))
            }
        }
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: String, title: String, dateAdded: Long) = SongEntity(
        songId = id, dropcrateId = null, audioFingerprint = null, metadataKey = null, title = title, albumId = null,
        year = null, trackNo = null, trackTotal = null, discNo = null, discTotal = null, durationMs = 1000,
        hasLyrics = false, dateAdded = dateAdded, coverKey = null, artistDisplay = "Artist $id", rawArtists = "", rawAlbumArtists = "",
        rawComposers = "Composer $id", rawLyricists = "", rawGenres = "Rock", rawGroupings = "",
    )

    private fun file(id: String, status: FileStatus = FileStatus.OK) = SongFileEntity(
        songId = id, source = FileSource.LOCAL, relativePath = "dir/$id.mp3", dropboxId = null, rev = null, contentHash = null,
        size = 1, mtime = 1, bitrate = null, sampleRate = null, audioFingerprint = null, status = status, lastSeen = 1,
    )

    private fun entries(id: Long) = runBlocking { repo.observeEntries(id).first() }

    @Test
    fun `create with songs and unique names`() = runBlocking {
        val p1 = repo.create("Metallica", listOf("a", "b", "a"))
        val p2 = repo.create("metallica")
        val p3 = repo.create("Metallica")
        val names = repo.observePlaylists().first().associate { it.playlistId to it.name }
        assertEquals("Metallica", names[p1])
        assertEquals("metallica (2)", names[p2])
        assertEquals("Metallica (3)", names[p3])
        assertEquals(listOf("a", "b"), entries(p1).map { it.songId })
    }

    @Test
    fun `adding skips songs already contained`() = runBlocking {
        val id = repo.create("P", listOf("a"))
        val r = repo.add(id, listOf("a", "b", "c", "b"))
        assertEquals(AddResult(added = 2, alreadyContained = 1), r)
        assertEquals(listOf("a", "b", "c"), entries(id).map { it.songId })
    }

    @Test
    fun `move and remove keep positions consistent`() = runBlocking {
        val id = repo.create("P", listOf("a", "b", "c", "d"))
        repo.move(id, 0, 2)
        assertEquals(listOf("b", "c", "a", "d"), entries(id).map { it.songId })
        repo.removeAt(id, 1)
        assertEquals(listOf("b", "a", "d"), entries(id).map { it.songId })
        assertEquals(listOf(0, 1, 2), entries(id).map { it.position })
        repo.move(id, 5, 0) // ungültig → keine Änderung
        assertEquals(listOf("b", "a", "d"), entries(id).map { it.songId })
    }

    @Test
    fun `unavailable songs stay in playlist and are flagged`() = runBlocking {
        val id = repo.create("P", listOf("a", "b"))
        db.indexDao().setStatus(db.indexDao().filesOfSong("b").map { it.fileId }, FileStatus.MISSING)
        val e = entries(id)
        assertEquals(2, e.size)
        assertTrue(e[0].available)
        assertFalse(e[1].available)
    }

    @Test
    fun `rename and delete`() = runBlocking {
        val id = repo.create("Old")
        repo.rename(id, "  New ")
        assertEquals("New", repo.observePlaylists().first().single().name)
        repo.delete(id)
        assertTrue(repo.observePlaylists().first().isEmpty())
    }

    @Test
    fun `smart lists`() = runBlocking {
        val users = db.userStateDao()
        users.upsert(UserSongStateEntity("a", favorite = true, favoritedAt = 10, playCount = 3, lastPlayed = 100))
        users.upsert(UserSongStateEntity("b", favorite = true, favoritedAt = 20, playCount = 7, lastPlayed = 50))
        users.upsert(UserSongStateEntity("c", playCount = 0))
        val browse = db.browseDao()
        assertEquals(listOf("b", "a"), browse.observeFavorites().first().map { it.songId })
        assertEquals(listOf("b", "a"), browse.observeMostPlayed(10).first().map { it.songId })
        assertEquals(listOf("a", "b"), browse.observeRecentlyPlayed(10).first().map { it.songId })
        assertEquals(listOf("d", "c"), browse.observeNeverPlayed().first().map { it.songId }.sortedDescending())
        assertEquals(listOf("d", "c", "b", "a"), browse.observeRecentlyAdded(10).first().map { it.songId })
        assertEquals(4, browse.observeAllSongs().first().size)
    }

    @Test
    fun `play and skip counters`() = runBlocking {
        val users = db.userStateDao()
        users.insertIfMissing(UserSongStateEntity("a"))
        users.incrementPlay("a", 500)
        users.incrementPlay("a", 600)
        users.incrementSkip("a")
        users.insertIfMissing(UserSongStateEntity("a", favorite = true)) // darf bestehende Werte nicht überschreiben
        val s = users.get("a")!!
        assertEquals(2, s.playCount)
        assertEquals(1, s.skipCount)
        assertEquals(600L, s.lastPlayed)
        assertFalse(s.favorite)
    }

    @Test
    fun `search finds by title artist composer genre and filename and escapes wildcards`() = runBlocking {
        val browse = db.browseDao()
        assertEquals(listOf("b"), browse.searchSongs(LikePattern.contains("beta"), 10).map { it.songId })
        assertEquals(listOf("c"), browse.searchSongs(LikePattern.contains("Artist c"), 10).map { it.songId })
        assertEquals(listOf("d"), browse.searchSongs(LikePattern.contains("Composer d"), 10).map { it.songId })
        assertEquals(4, browse.searchSongs(LikePattern.contains("rock"), 10).size)
        assertEquals(listOf("a"), browse.searchSongs(LikePattern.contains("dir/a.mp3"), 10).map { it.songId })
        assertEquals(listOf("c"), browse.searchSongs(LikePattern.contains("100%"), 10).map { it.songId })
        assertEquals(0, browse.searchSongs(LikePattern.contains("1_0"), 10).size)
    }

    @Test
    fun `like pattern escaping`() {
        assertEquals("%abc%", LikePattern.contains("abc"))
        assertEquals("%100\\%%", LikePattern.contains("100%"))
        assertEquals("%a\\_b%", LikePattern.contains("a_b"))
        assertEquals("%a\\\\b%", LikePattern.contains("a\\b"))
    }
}
