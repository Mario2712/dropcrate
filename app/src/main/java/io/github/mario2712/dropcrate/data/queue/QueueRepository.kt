package io.github.mario2712.dropcrate.data.queue

import androidx.room.withTransaction
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.QueueEntity
import io.github.mario2712.dropcrate.data.db.QueueEntryEntity
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.db.RepeatMode
import kotlinx.coroutines.flow.Flow

/** Woher eine Wiedergabe stammt (Album, Ordner, Genre …). [ref] identifiziert die Quelle für die Wiederverwendung (QUE-04). */
data class QueueSource(val type: QueueSourceType, val ref: String?, val label: String)

/** Ergebnis beim Öffnen einer Queue: welche Queue, in welcher Reihenfolge, ab welchem Eintrag. */
data class OpenedQueue(
    val queue: QueueEntity,
    val entries: List<QueueEntryEntity>,
    val startIndex: Int,
    /** true = bestehende Queue derselben Quelle wurde wiederverwendet. */
    val reused: Boolean,
)

/** Automatische Benennung (QUE-09). */
object QueueNaming {
    fun name(source: QueueSource): String = when (source.type) {
        QueueSourceType.GENRE -> "Genre: ${source.label}"
        QueueSourceType.COLLECTION -> "Sammlung: ${source.label}"
        QueueSourceType.PLAYLIST -> "Playlist: ${source.label}"
        QueueSourceType.SEARCH -> "Suche: ${source.label}"
        else -> source.label
    }
}

/**
 * Verwaltung der Warteschlangen in der Datenbank (Spezifikation 2.5).
 * Die aktive Queue ist die zuletzt gespielte; höchstens [maxQueues] Queues existieren gleichzeitig.
 */
class QueueRepository(
    private val db: DropcrateDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    var maxQueues: Int = DEFAULT_MAX_QUEUES,
) {
    private val dao = db.queueDao()

    fun observeQueues(): Flow<List<QueueEntity>> = dao.observeQueues()
    fun observeActiveQueue(): Flow<QueueEntity?> = dao.observeActiveQueue()

    /**
     * Öffnet eine Queue für [songIds] ab [startIndex]:
     * - Gibt es bereits eine Queue derselben Quelle, die den angetippten Song enthält, wird sie wiederverwendet
     *   und zum Song gesprungen (Reihenfolge, z. B. gemischt, bleibt erhalten).
     * - Gibt es sie, aber der Song fehlt (Inhalt hat sich geändert), wird ihr Inhalt ersetzt.
     * - Sonst wird eine neue Queue angelegt; ist das Maximum erreicht, wird die am längsten nicht gespielte entfernt.
     */
    suspend fun open(source: QueueSource, songIds: List<String>, startIndex: Int, maxQueues: Int = this.maxQueues): OpenedQueue = db.withTransaction {
        require(songIds.isNotEmpty()) { "Leere Queue" }
        val index = startIndex.coerceIn(0, songIds.lastIndex)
        val now = clock()
        val existing = source.ref?.let { dao.queueBySource(source.type, it) }
        if (existing != null) {
            val entries = dao.entries(existing.queueId)
            val target = songIds[index]
            val pos = entries.indexOfFirst { it.songId == target }
            if (pos >= 0 && entries.map { it.songId }.toSet() == songIds.toSet()) {
                val updated = existing.copy(lastPlayedAt = now, positionIndex = pos, positionMs = 0)
                dao.updateQueue(updated)
                return@withTransaction OpenedQueue(updated, entries, pos, reused = true)
            }
            val newEntries = buildEntries(existing.queueId, songIds)
            dao.clearEntries(existing.queueId)
            dao.insertEntries(newEntries)
            val updated = existing.copy(
                name = QueueNaming.name(source), lastPlayedAt = now, positionIndex = index, positionMs = 0, shuffle = false,
            )
            dao.updateQueue(updated)
            return@withTransaction OpenedQueue(updated, newEntries, index, reused = false)
        }

        val all = dao.queues()
        if (all.size >= maxQueues) {
            all.sortedBy { it.lastPlayedAt }.take(all.size - maxQueues + 1).forEach { dao.deleteQueue(it.queueId) }
        }
        val orderIdx = (dao.queues().maxOfOrNull { it.orderIdx } ?: -1) + 1
        val queue = QueueEntity(
            name = QueueNaming.name(source),
            sourceType = source.type,
            sourceRef = source.ref,
            positionIndex = index,
            lastPlayedAt = now,
            orderIdx = orderIdx,
        )
        val id = dao.insertQueue(queue)
        val entries = buildEntries(id, songIds)
        dao.insertEntries(entries)
        OpenedQueue(queue.copy(queueId = id), entries, index, reused = false)
    }

    /** Aktiviert eine bestehende Queue (z. B. im Warteschlangen-Dialog gewählt). */
    suspend fun activate(queueId: Long): OpenedQueue? = db.withTransaction {
        val q = dao.queue(queueId) ?: return@withTransaction null
        val updated = q.copy(lastPlayedAt = clock())
        dao.updateQueue(updated)
        val entries = dao.entries(queueId)
        OpenedQueue(updated, entries, q.positionIndex.coerceIn(0, maxOf(0, entries.lastIndex)), reused = true)
    }

    suspend fun active(): OpenedQueue? {
        val q = dao.activeQueue() ?: return null
        val entries = dao.entries(q.queueId)
        if (entries.isEmpty()) return null
        return OpenedQueue(q, entries, q.positionIndex.coerceIn(0, entries.lastIndex), reused = true)
    }

    suspend fun queue(queueId: Long): QueueEntity? = dao.queue(queueId)

    /** Speichert die aktuelle Reihenfolge (z. B. nach Umsortieren/Mischen) als Liste von (Song, Originalposition). */
    suspend fun saveOrder(queueId: Long, items: List<Pair<String, Int>>) = db.withTransaction {
        if (dao.queue(queueId) == null) return@withTransaction
        dao.clearEntries(queueId)
        dao.insertEntries(items.mapIndexed { i, (songId, original) -> QueueEntryEntity(queueId, i, songId, original) })
    }

    suspend fun savePosition(queueId: Long, index: Int, positionMs: Long) = dao.updatePosition(queueId, index, positionMs)

    suspend fun saveModes(queueId: Long, shuffle: Boolean? = null, repeat: RepeatMode? = null) {
        val q = dao.queue(queueId) ?: return
        dao.updateQueue(q.copy(shuffle = shuffle ?: q.shuffle, repeatMode = repeat ?: q.repeatMode))
    }

    suspend fun rename(queueId: Long, name: String) {
        val q = dao.queue(queueId) ?: return
        if (name.isNotBlank()) dao.updateQueue(q.copy(name = name.trim()))
    }

    suspend fun delete(queueId: Long) = dao.deleteQueue(queueId)

    /** „Alle anderen Warteschlangen löschen“ (QUE-08). */
    suspend fun deleteAllExcept(queueId: Long) = db.withTransaction {
        dao.queues().filter { it.queueId != queueId }.forEach { dao.deleteQueue(it.queueId) }
    }

    /** Neue Reihenfolge im Warteschlangen-Dialog. */
    suspend fun reorder(queueIds: List<Long>) = db.withTransaction {
        queueIds.forEachIndexed { i, id -> dao.queue(id)?.let { dao.updateQueue(it.copy(orderIdx = i)) } }
    }

    /** Zuletzt gespielte Queue außer [excludeId]. */
    suspend fun mostRecentExcept(excludeId: Long): QueueEntity? =
        dao.queues().filter { it.queueId != excludeId }.maxByOrNull { it.lastPlayedAt }

    /** Entfernt Queues, die seit [maxAgeMs] nicht gespielt wurden – außer der aktiven (QUE-11). */
    suspend fun cleanup(maxAgeMs: Long = DEFAULT_MAX_AGE_MS): Int = db.withTransaction {
        val active = dao.activeQueue()?.queueId
        val limit = clock() - maxAgeMs
        val old = dao.queues().filter { it.queueId != active && it.lastPlayedAt < limit }
        old.forEach { dao.deleteQueue(it.queueId) }
        old.size
    }

    private fun buildEntries(queueId: Long, songIds: List<String>) =
        songIds.mapIndexed { i, id -> QueueEntryEntity(queueId, i, id, i) }

    companion object {
        const val DEFAULT_MAX_QUEUES = 5
        const val DEFAULT_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    }
}
