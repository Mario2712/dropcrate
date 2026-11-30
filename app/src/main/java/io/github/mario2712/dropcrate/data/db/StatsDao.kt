package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Query

data class StatSongRow(
    val songId: String,
    val title: String?,
    val artistDisplay: String?,
    val albumId: Long?,
    val albumTitle: String?,
    val durationMs: Long,
    val year: Int?,
    val coverKey: String?,
    val hasLyrics: Boolean,
    val available: Boolean,
    val playCount: Int,
    val relativePath: String? = null,
)

data class StatRefRow(val songId: String, val id: Long, val name: String)

data class StorageRow(val source: FileSource, val files: Int, val bytes: Long)

/** Rohdaten für die Statistiken (Kap. 2.16); ausgewertet wird in [io.github.mario2712.dropcrate.data.stats.StatsEngine]. */
@Dao
interface StatsDao {
    @Query("SELECT * FROM play_event ORDER BY startedAt")
    suspend fun events(): List<PlayEventEntity>

    @Query(
        """SELECT s.songId, s.title, s.artistDisplay, s.albumId, al.title AS albumTitle, s.durationMs, s.year, s.coverKey, s.hasLyrics,
                  EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK') AS available,
                  COALESCE((SELECT u.playCount FROM user_song_state u WHERE u.songId = s.songId), 0) AS playCount,
                  (SELECT f.relativePath FROM song_file f WHERE f.songId = s.songId ORDER BY f.status = 'OK' DESC, f.source LIMIT 1) AS relativePath
           FROM song s LEFT JOIN album al ON al.albumId = s.albumId""",
    )
    suspend fun songs(): List<StatSongRow>

    @Query("SELECT sp.songId, p.personId AS id, p.name FROM song_person sp JOIN person p ON p.personId = sp.personId WHERE sp.role = :role")
    suspend fun persons(role: PersonRole): List<StatRefRow>

    @Query("SELECT sg.songId, g.genreId AS id, g.name FROM song_genre sg JOIN genre g ON g.genreId = sg.genreId")
    suspend fun genres(): List<StatRefRow>

    @Query("SELECT sc.songId, c.collectionId AS id, c.name FROM song_collection sc JOIN collection c ON c.collectionId = sc.collectionId")
    suspend fun collections(): List<StatRefRow>

    @Query("SELECT source, COUNT(*) AS files, COALESCE(SUM(size), 0) AS bytes FROM song_file WHERE status = 'OK' GROUP BY source")
    suspend fun storage(): List<StorageRow>
}
