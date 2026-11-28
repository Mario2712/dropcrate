package io.github.mario2712.dropcrate.data.playlist

import androidx.room.withTransaction
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.PlaylistEntity
import io.github.mario2712.dropcrate.data.db.PlaylistEntryEntity
import io.github.mario2712.dropcrate.data.db.PlaylistEntryRow
import io.github.mario2712.dropcrate.data.db.PlaylistRow
import kotlinx.coroutines.flow.Flow

/** Ergebnis beim Hinzufügen: wie viele Songs neu, wie viele bereits enthalten waren (PLS-03). */
data class AddResult(val added: Int, val alreadyContained: Int)

/**
 * Eigene Playlists (Spezifikation 2.8). Einträge verweisen auf die Song-Identität, nicht auf Dateien;
 * nicht verfügbare Songs bleiben enthalten und werden wieder aktiv, sobald die Datei auftaucht.
 */
class PlaylistRepository(
    private val db: DropcrateDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.playlistDao()

    fun observePlaylists(): Flow<List<PlaylistRow>> = dao.observePlaylists()
    fun observeEntries(playlistId: Long): Flow<List<PlaylistEntryRow>> = dao.observeEntries(playlistId)

    /** Legt eine Playlist an. Existiert der Name bereits, wird " (2)", " (3)" … angehängt. */
    suspend fun create(name: String, songIds: List<String> = emptyList()): Long = db.withTransaction {
        val base = name.trim().ifEmpty { "Neue Wiedergabeliste" }
        var candidate = base
        var n = 2
        while (dao.playlistByName(candidate) != null) candidate = "$base (${n++})"
        val now = clock()
        val id = dao.insert(PlaylistEntity(name = candidate, created = now, updated = now))
        if (songIds.isNotEmpty()) {
            dao.insertEntries(songIds.distinct().mapIndexed { i, s -> PlaylistEntryEntity(id, i, s) })
        }
        id
    }

    suspend fun rename(playlistId: Long, name: String) {
        val p = dao.playlist(playlistId) ?: return
        if (name.isBlank()) return
        dao.update(p.copy(name = name.trim(), updated = clock()))
    }

    suspend fun delete(playlistId: Long) = dao.delete(playlistId)

    /** Hängt Songs an; bereits enthaltene werden übersprungen (PLS-03). */
    suspend fun add(playlistId: Long, songIds: List<String>): AddResult = db.withTransaction {
        val existing = dao.entries(playlistId)
        val contained = existing.map { it.songId }.toHashSet()
        val toAdd = songIds.distinct().filter { it !in contained }
        val start = (existing.maxOfOrNull { it.position } ?: -1) + 1
        if (toAdd.isNotEmpty()) dao.insertEntries(toAdd.mapIndexed { i, s -> PlaylistEntryEntity(playlistId, start + i, s) })
        touch(playlistId)
        AddResult(toAdd.size, songIds.distinct().size - toAdd.size)
    }

    /** Entfernt den Eintrag an [index] (Reihenfolge-Index, nicht Datenbank-Position). */
    suspend fun removeAt(playlistId: Long, index: Int) = rewrite(playlistId) { list ->
        if (index in list.indices) list.removeAt(index)
    }

    /** Verschiebt einen Eintrag (manuelle Sortierung, PLS-01). */
    suspend fun move(playlistId: Long, from: Int, to: Int) = rewrite(playlistId) { list ->
        if (from in list.indices && to in list.indices) list.add(to, list.removeAt(from))
    }

    suspend fun songIds(playlistId: Long): List<String> = dao.entries(playlistId).map { it.songId }

    private suspend fun rewrite(playlistId: Long, change: (MutableList<String>) -> Unit) = db.withTransaction {
        val list = dao.entries(playlistId).map { it.songId }.toMutableList()
        change(list)
        dao.clearEntries(playlistId)
        dao.insertEntries(list.mapIndexed { i, s -> PlaylistEntryEntity(playlistId, i, s) })
        touch(playlistId)
    }

    private suspend fun touch(playlistId: Long) {
        dao.playlist(playlistId)?.let { dao.update(it.copy(updated = clock())) }
    }
}
