package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class PlaylistRow(
    val playlistId: Long,
    val name: String,
    val songCount: Int,
)

/** Playlist-Eintrag mit Song-Infos; [available] = false → ausgegraut (PLS-02). */
data class PlaylistEntryRow(
    val position: Int,
    val songId: String,
    val title: String?,
    val artistDisplay: String?,
    val albumTitle: String?,
    val durationMs: Long,
    val coverKey: String?,
    val relativePath: String?,
    val available: Boolean,
)

@Dao
interface PlaylistDao {

    @Query(
        """
        SELECT p.playlistId, p.name, (SELECT COUNT(*) FROM playlist_entry e WHERE e.playlistId = p.playlistId) AS songCount
        FROM playlist p ORDER BY p.name COLLATE NOCASE
        """,
    )
    fun observePlaylists(): Flow<List<PlaylistRow>>

    @Query("SELECT * FROM playlist WHERE playlistId = :id")
    suspend fun playlist(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlist WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun playlistByName(name: String): PlaylistEntity?

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Update
    suspend fun update(playlist: PlaylistEntity)

    @Query("DELETE FROM playlist WHERE playlistId = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM playlist_entry WHERE playlistId = :id ORDER BY position")
    suspend fun entries(id: Long): List<PlaylistEntryEntity>

    @Query("DELETE FROM playlist_entry WHERE playlistId = :id")
    suspend fun clearEntries(id: Long)

    @Insert
    suspend fun insertEntries(entries: List<PlaylistEntryEntity>)

    @Query(
        """
        SELECT e.position, s.songId, s.title, s.artistDisplay, al.title AS albumTitle, s.durationMs, s.coverKey,
               (SELECT f.relativePath FROM song_file f WHERE f.songId = s.songId ORDER BY f.status = 'OK' DESC LIMIT 1) AS relativePath,
               EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK') AS available
        FROM playlist_entry e JOIN song s ON s.songId = e.songId LEFT JOIN album al ON al.albumId = s.albumId
        WHERE e.playlistId = :id ORDER BY e.position
        """,
    )
    fun observeEntries(id: Long): Flow<List<PlaylistEntryRow>>
}
