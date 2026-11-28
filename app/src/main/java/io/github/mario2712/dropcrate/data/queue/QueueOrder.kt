package io.github.mario2712.dropcrate.data.queue

import kotlin.random.Random

/** Kodierung der Media-IDs: "queueId|songId|originalPosition" – eindeutig auch bei doppelten Songs. */
data class QueueItemId(val queueId: Long, val songId: String, val originalPosition: Int) {
    fun encode() = "$queueId|$songId|$originalPosition"

    companion object {
        fun decode(mediaId: String): QueueItemId? {
            val first = mediaId.indexOf('|')
            val last = mediaId.lastIndexOf('|')
            if (first < 0 || last <= first) return null
            val queueId = mediaId.substring(0, first).toLongOrNull() ?: return null
            val original = mediaId.substring(last + 1).toIntOrNull() ?: return null
            return QueueItemId(queueId, mediaId.substring(first + 1, last), original)
        }
    }
}

/** Sichtbares Mischen und Entmischen (PLY-03b) als Folge von Verschiebe-Operationen, damit die Wiedergabe nicht unterbrochen wird. */
object QueueOrder {

    /** Neue Reihenfolge: aktueller Eintrag an Position 0, Rest zufällig. */
    fun <T> shuffled(items: List<T>, currentIndex: Int, random: Random = Random.Default): List<T> {
        if (items.isEmpty()) return items
        val current = items[currentIndex.coerceIn(0, items.lastIndex)]
        val rest = items.filterIndexed { i, _ -> i != currentIndex.coerceIn(0, items.lastIndex) }.shuffled(random)
        return listOf(current) + rest
    }

    /** Ursprüngliche Reihenfolge anhand der Originalposition. */
    fun unshuffled(items: List<QueueItemId>): List<QueueItemId> = items.sortedBy { it.originalPosition }

    /**
     * Verschiebe-Operationen (from → to), die [current] in [target] überführen. Elemente müssen eindeutig sein.
     * Höchstens n−1 Operationen.
     */
    fun <T> moves(current: List<T>, target: List<T>): List<Pair<Int, Int>> {
        require(current.size == target.size) { "Listen unterschiedlich lang" }
        val working = current.toMutableList()
        val result = mutableListOf<Pair<Int, Int>>()
        for (i in target.indices) {
            val j = working.indexOf(target[i])
            require(j >= i) { "Element fehlt oder ist doppelt: ${target[i]}" }
            if (j != i) {
                working.add(i, working.removeAt(j))
                result += j to i
            }
        }
        return result
    }

    /** Originalpositionen für [count] neu angehängte Einträge (fortlaufend nach dem bisherigen Maximum). */
    fun nextOriginalPositions(existing: List<QueueItemId>, count: Int): List<Int> {
        val start = (existing.maxOfOrNull { it.originalPosition } ?: -1) + 1
        return List(count) { start + it }
    }

    /** Wendet [moves] auf eine Liste an (für Tests und lokale Vorschau). */
    fun <T> apply(list: List<T>, moves: List<Pair<Int, Int>>): List<T> {
        val w = list.toMutableList()
        moves.forEach { (from, to) -> w.add(to, w.removeAt(from)) }
        return w
    }
}
