package io.github.mario2712.dropcrate.data.queue

import android.app.Application
import androidx.room.Room
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.db.RepeatMode
import io.github.mario2712.dropcrate.data.db.SongEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class QueueRepositoryTest {

    private lateinit var db: DropcrateDatabase
    private lateinit var repo: QueueRepository
    private var now = 1_000_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DropcrateDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = QueueRepository(db, clock = { now })
        runBlocking { (1..20).forEach { db.indexDao().insertSong(song("s$it")) } }
    }

    @After
    fun tearDown() = db.close()

    private fun song(id: String) = SongEntity(
        songId = id, dropcrateId = null, audioFingerprint = null, metadataKey = null, title = id, albumId = null,
        year = null, trackNo = null, trackTotal = null, discNo = null, discTotal = null, durationMs = 1000,
        hasLyrics = false, dateAdded = 0, coverKey = null, artistDisplay = null, rawArtists = "", rawAlbumArtists = "",
        rawComposers = "", rawLyricists = "", rawGenres = "", rawGroupings = "",
    )

    private fun album(id: Int) = QueueSource(QueueSourceType.ALBUM, id.toString(), "Album $id")
    private val songs = listOf("s1", "s2", "s3", "s4")

    @Test
    fun `opening creates queue with entries and start index`() = runBlocking {
        val q = repo.open(album(1), songs, 2)
        assertFalse(q.reused)
        assertEquals(2, q.startIndex)
        assertEquals(songs, q.entries.map { it.songId })
        assertEquals(listOf(0, 1, 2, 3), q.entries.map { it.originalPosition })
        assertEquals("Album 1", q.queue.name)
        assertEquals(q.queue.queueId, repo.active()!!.queue.queueId)
    }

    @Test
    fun `same source is reused and jumps to tapped song keeping order`() = runBlocking {
        val first = repo.open(album(1), songs, 0)
        // Reihenfolge wurde gemischt
        repo.saveOrder(first.queue.queueId, listOf("s3" to 2, "s1" to 0, "s4" to 3, "s2" to 1))
        now += 10
        val again = repo.open(album(1), songs, 3) // tippt auf s4
        assertTrue(again.reused)
        assertEquals(first.queue.queueId, again.queue.queueId)
        assertEquals(listOf("s3", "s1", "s4", "s2"), again.entries.map { it.songId })
        assertEquals(2, again.startIndex)
        assertEquals(1, db.queueDao().queues().size)
    }

    @Test
    fun `changed source content replaces entries of existing queue`() = runBlocking {
        val first = repo.open(album(1), songs, 0)
        val again = repo.open(album(1), songs + "s5", 4)
        assertFalse(again.reused)
        assertEquals(first.queue.queueId, again.queue.queueId)
        assertEquals(5, again.entries.size)
        assertEquals(4, again.startIndex)
    }

    @Test
    fun `at most five queues and least recently played is evicted`() = runBlocking {
        val ids = (1..5).map { i -> now += 100; repo.open(album(i), songs, 0).queue.queueId }
        // Queue 1 wieder spielen → Queue 2 ist nun die älteste
        now += 100
        repo.activate(ids[0])
        now += 100
        repo.open(album(6), songs, 0)
        val remaining = db.queueDao().queues().map { it.queueId }
        assertEquals(5, remaining.size)
        assertTrue(ids[0] in remaining)
        assertFalse(ids[1] in remaining)
    }

    @Test
    fun `sources without ref always create new queues`() = runBlocking {
        val src = QueueSource(QueueSourceType.CUSTOM, null, "Auswahl")
        val a = repo.open(src, songs, 0)
        val b = repo.open(src, songs, 0)
        assertNotEquals(a.queue.queueId, b.queue.queueId)
    }

    @Test
    fun `active queue is the most recently played`() = runBlocking {
        val a = repo.open(album(1), songs, 0).queue.queueId
        now += 10
        val b = repo.open(album(2), songs, 0).queue.queueId
        assertEquals(b, repo.active()!!.queue.queueId)
        now += 10
        repo.activate(a)
        assertEquals(a, repo.active()!!.queue.queueId)
    }

    @Test
    fun `position and modes are saved`() = runBlocking {
        val id = repo.open(album(1), songs, 0).queue.queueId
        repo.savePosition(id, 3, 12_345)
        repo.saveModes(id, shuffle = true, repeat = RepeatMode.SONG)
        val q = repo.active()!!
        assertEquals(3, q.startIndex)
        assertEquals(12_345, q.queue.positionMs)
        assertTrue(q.queue.shuffle)
        assertEquals(RepeatMode.SONG, q.queue.repeatMode)
    }

    @Test
    fun `cleanup removes old queues but keeps the active one`() = runBlocking {
        val old = repo.open(album(1), songs, 0).queue.queueId
        now += 8L * 24 * 60 * 60 * 1000
        val active = repo.open(album(2), songs, 0).queue.queueId
        val removed = repo.cleanup()
        assertEquals(1, removed)
        assertNull(repo.queue(old))
        assertEquals(active, repo.active()!!.queue.queueId)
        // Auch eine sehr alte aktive Queue bleibt
        now += 30L * 24 * 60 * 60 * 1000
        assertEquals(0, repo.cleanup())
    }

    @Test
    fun `rename and delete`() = runBlocking {
        val id = repo.open(album(1), songs, 0).queue.queueId
        repo.rename(id, "  Roadtrip ")
        assertEquals("Roadtrip", repo.queue(id)!!.name)
        repo.rename(id, "   ")
        assertEquals("Roadtrip", repo.queue(id)!!.name)
        repo.delete(id)
        assertNull(repo.active())
    }

    @Test
    fun `delete all except keeps only the given queue`() = runBlocking {
        val a = repo.open(album(1), songs, 0).queue.queueId
        repo.open(album(2), songs, 0)
        repo.open(album(3), songs, 0)
        repo.deleteAllExcept(a)
        assertEquals(listOf(a), db.queueDao().queues().map { it.queueId })
    }

    @Test
    fun `reorder changes dialog order`() = runBlocking {
        val a = repo.open(album(1), songs, 0).queue.queueId
        val b = repo.open(album(2), songs, 0).queue.queueId
        val c = repo.open(album(3), songs, 0).queue.queueId
        repo.reorder(listOf(c, a, b))
        assertEquals(listOf(c, a, b), db.queueDao().queues().map { it.queueId })
    }

    @Test
    fun `most recent except returns next candidate`() = runBlocking {
        val a = repo.open(album(1), songs, 0).queue.queueId
        now += 10
        val b = repo.open(album(2), songs, 0).queue.queueId
        assertEquals(a, repo.mostRecentExcept(b)!!.queueId)
        repo.delete(a)
        assertNull(repo.mostRecentExcept(b))
    }

    @Test
    fun `explicit max queues parameter is respected`() = runBlocking {
        (1..4).forEach { now += 10; repo.open(album(it), songs, 0, maxQueues = 2) }
        assertEquals(2, db.queueDao().queues().size)
    }

    @Test
    fun `start index is clamped`() = runBlocking {
        assertEquals(3, repo.open(album(1), songs, 99).startIndex)
    }
}
