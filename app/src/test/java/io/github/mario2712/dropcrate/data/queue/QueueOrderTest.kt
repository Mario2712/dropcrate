package io.github.mario2712.dropcrate.data.queue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueOrderTest {

    @Test
    fun `item id roundtrip including pipes in song id`() {
        val id = QueueItemId(42, "abc|def", 7)
        assertEquals(id, QueueItemId.decode(id.encode()))
        assertEquals(QueueItemId(1, "uuid-1", 0), QueueItemId.decode("1|uuid-1|0"))
    }

    @Test
    fun `invalid item ids are rejected`() {
        assertNull(QueueItemId.decode("nonsense"))
        assertNull(QueueItemId.decode("x|song|1"))
        assertNull(QueueItemId.decode("1|song|y"))
        assertNull(QueueItemId.decode("1|song"))
    }

    @Test
    fun `shuffle keeps current item first and all items`() {
        val items = (0 until 50).toList()
        repeat(20) { seed ->
            val result = QueueOrder.shuffled(items, currentIndex = 17, random = Random(seed))
            assertEquals(17, result.first())
            assertEquals(items.toSet(), result.toSet())
            assertEquals(items.size, result.size)
        }
    }

    @Test
    fun `shuffle actually changes order`() {
        val items = (0 until 30).toList()
        assertTrue(QueueOrder.shuffled(items, 0, Random(1)) != items)
    }

    @Test
    fun `shuffle of empty and single lists`() {
        assertEquals(emptyList<Int>(), QueueOrder.shuffled(emptyList<Int>(), 0))
        assertEquals(listOf(5), QueueOrder.shuffled(listOf(5), 0))
    }

    @Test
    fun `unshuffle restores original order`() {
        val original = (0 until 10).map { QueueItemId(1, "s$it", it) }
        val shuffled = QueueOrder.shuffled(original, 4, Random(3))
        assertEquals(original, QueueOrder.unshuffled(shuffled))
    }

    @Test
    fun `moves transform current into target`() {
        repeat(30) { seed ->
            val current = (0 until 25).toList().shuffled(Random(seed))
            val target = current.shuffled(Random(seed + 100))
            val moves = QueueOrder.moves(current, target)
            assertEquals(target, QueueOrder.apply(current, moves))
            assertTrue(moves.size <= current.size - 1)
        }
    }

    @Test
    fun `no moves for identical lists`() {
        assertEquals(emptyList<Pair<Int, Int>>(), QueueOrder.moves(listOf(1, 2, 3), listOf(1, 2, 3)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `moves reject different lengths`() {
        QueueOrder.moves(listOf(1, 2), listOf(1))
    }

    @Test
    fun `queue naming`() {
        val t = io.github.mario2712.dropcrate.data.db.QueueSourceType.entries
        assertEquals("City of Evil", QueueNaming.name(QueueSource(t.first { it.name == "ALBUM" }, "1", "City of Evil")))
        assertEquals("Genre: Film Score", QueueNaming.name(QueueSource(t.first { it.name == "GENRE" }, "2", "Film Score")))
        assertEquals("Sammlung: Game of Thrones", QueueNaming.name(QueueSource(t.first { it.name == "COLLECTION" }, "3", "Game of Thrones")))
        assertEquals("Playlist: Metallica", QueueNaming.name(QueueSource(t.first { it.name == "PLAYLIST" }, "4", "Metallica")))
        assertEquals("2012_The Avengers", QueueNaming.name(QueueSource(t.first { it.name == "FOLDER" }, "x", "2012_The Avengers")))
    }
}

class QueueOrderAppendTest {
    @Test
    fun `appended items get positions after the maximum`() {
        val existing = listOf(QueueItemId(1, "a", 0), QueueItemId(1, "b", 5), QueueItemId(1, "c", 2))
        assertEquals(listOf(6, 7, 8), QueueOrder.nextOriginalPositions(existing, 3))
        assertEquals(listOf(0, 1), QueueOrder.nextOriginalPositions(emptyList(), 2))
    }

    @Test
    fun `unshuffle after appending keeps appended items at the end`() {
        val existing = (0 until 4).map { QueueItemId(1, "s$it", it) }
        val shuffled = QueueOrder.shuffled(existing, 2, kotlin.random.Random(5))
        val appended = QueueOrder.nextOriginalPositions(shuffled, 2).mapIndexed { i, p -> QueueItemId(1, "n$i", p) }
        val restored = QueueOrder.unshuffled(shuffled + appended)
        assertEquals(listOf("s0", "s1", "s2", "s3", "n0", "n1"), restored.map { it.songId })
    }
}
