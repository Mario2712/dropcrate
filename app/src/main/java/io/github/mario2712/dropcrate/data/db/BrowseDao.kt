package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Song-Zeile für Listen. [available] = mindestens eine Datei ist vorhanden. */
data class SongRow(
    val songId: String,
    val title: String?,
    val artistDisplay: String?,
    val albumTitle: String?,
    val year: Int?,
    val trackNo: Int?,
    val discNo: Int?,
    val durationMs: Long,
    val coverKey: String?,
    /** Dateiname ohne Pfad, als grauer Platzhalter für fehlende Titel (TAG-05). */
    val relativePath: String?,
    val available: Boolean,
)

data class AlbumRow(
    val albumId: Long,
    val title: String,
    val albumArtistDisplay: String,
    val year: Int?,
    val songCount: Int,
    val coverKey: String?,
)

data class NamedCountRow(
    val id: Long,
    val name: String,
    val songCount: Int,
)

/** Datei mit Song-Infos für die Ordneransicht. */
data class FolderSongRow(
    val songId: String,
    val relativePath: String,
    val title: String?,
    val artistDisplay: String?,
    val trackNo: Int?,
    val discNo: Int?,
    val durationMs: Long,
    val coverKey: String?,
)

/** Alles, was für die Wiedergabe eines Songs nötig ist (beste lokale Datei). */
data class PlayableRow(
    val songId: String,
    val title: String?,
    val artistDisplay: String?,
    val albumTitle: String?,
    val coverKey: String?,
    val durationMs: Long,
    val relativePath: String,
)

/** Lesende Abfragen für die Bibliotheks-Tabs. Es werden nur Songs mit vorhandener Datei gezeigt. */
@Dao
interface BrowseDao {

    @Query("SELECT COUNT(*) FROM song WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = song.songId AND f.status = 'OK')")
    fun observeAvailableSongCount(): Flow<Int>

    @Query(
        """
        SELECT s.songId, f.relativePath, s.title, s.artistDisplay, s.trackNo, s.discNo, s.durationMs, s.coverKey
        FROM song_file f JOIN song s ON s.songId = f.songId
        WHERE f.status = 'OK' AND f.source = :source
        """,
    )
    fun observeFolderSongs(source: FileSource): Flow<List<FolderSongRow>>

    @Query(
        """
        SELECT a.albumId, a.title, a.albumArtistDisplay, MIN(s.year) AS year, COUNT(*) AS songCount,
               COALESCE(a.coverKey, MAX(s.coverKey)) AS coverKey
        FROM album a JOIN song s ON s.albumId = a.albumId
        WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK')
        GROUP BY a.albumId
        """,
    )
    fun observeAlbums(): Flow<List<AlbumRow>>

    @Query(
        """
        SELECT p.personId AS id, p.name AS name, COUNT(DISTINCT sp.songId) AS songCount
        FROM person p JOIN song_person sp ON sp.personId = p.personId
        WHERE sp.role = :role
          AND EXISTS (SELECT 1 FROM song_file f WHERE f.songId = sp.songId AND f.status = 'OK')
        GROUP BY p.personId
        ORDER BY p.name COLLATE NOCASE
        """,
    )
    fun observePersons(role: PersonRole): Flow<List<NamedCountRow>>

    @Query(
        """
        SELECT g.genreId AS id, g.name AS name, COUNT(DISTINCT sg.songId) AS songCount
        FROM genre g JOIN song_genre sg ON sg.genreId = g.genreId
        WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = sg.songId AND f.status = 'OK')
        GROUP BY g.genreId
        ORDER BY g.name COLLATE NOCASE
        """,
    )
    fun observeGenres(): Flow<List<NamedCountRow>>

    @Query(
        """
        SELECT c.collectionId AS id, c.name AS name, COUNT(DISTINCT sc.songId) AS songCount
        FROM collection c JOIN song_collection sc ON sc.collectionId = c.collectionId
        WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = sc.songId AND f.status = 'OK')
        GROUP BY c.collectionId
        ORDER BY c.name COLLATE NOCASE
        """,
    )
    fun observeCollections(): Flow<List<NamedCountRow>>

    // ---------- Songlisten ----------

    @Query("$SONG_SELECT WHERE s.albumId = :albumId $AVAILABLE ORDER BY s.discNo, s.trackNo, s.title COLLATE NOCASE")
    fun observeSongsOfAlbum(albumId: Long): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT WHERE s.songId IN (SELECT songId FROM song_person WHERE personId = :personId AND role = :role) $AVAILABLE
        ORDER BY s.year, al.title COLLATE NOCASE, s.discNo, s.trackNo""",
    )
    fun observeSongsOfPerson(personId: Long, role: PersonRole): Flow<List<SongRow>>

    @Query(
        """
        SELECT a.albumId, a.title, a.albumArtistDisplay, MIN(s.year) AS year, COUNT(*) AS songCount,
               COALESCE(a.coverKey, MAX(s.coverKey)) AS coverKey
        FROM album a JOIN song s ON s.albumId = a.albumId
        WHERE s.songId IN (SELECT songId FROM song_person WHERE personId = :personId AND role = :role)
          AND EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK')
        GROUP BY a.albumId
        """,
    )
    fun observeAlbumsOfPerson(personId: Long, role: PersonRole): Flow<List<AlbumRow>>

    @Query(
        """$SONG_SELECT WHERE s.songId IN (SELECT songId FROM song_genre WHERE genreId = :genreId) $AVAILABLE
        ORDER BY s.artistDisplay COLLATE NOCASE, s.year, s.discNo, s.trackNo""",
    )
    fun observeSongsOfGenre(genreId: Long): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT WHERE s.songId IN (SELECT songId FROM song_collection WHERE collectionId = :collectionId) $AVAILABLE
        ORDER BY s.year, al.title COLLATE NOCASE, s.discNo, s.trackNo""",
    )
    fun observeSongsOfCollection(collectionId: Long): Flow<List<SongRow>>

    @Query(
        """
        SELECT a.albumId, a.title, a.albumArtistDisplay, MIN(s.year) AS year, COUNT(*) AS songCount,
               COALESCE(a.coverKey, MAX(s.coverKey)) AS coverKey
        FROM album a JOIN song s ON s.albumId = a.albumId
        WHERE s.songId IN (SELECT songId FROM song_collection WHERE collectionId = :collectionId)
          AND EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK')
        GROUP BY a.albumId
        """,
    )
    fun observeAlbumsOfCollection(collectionId: Long): Flow<List<AlbumRow>>

    @Query("$SONG_SELECT WHERE s.songId IN (:songIds)")
    suspend fun songsByIds(songIds: List<String>): List<SongRow>

    @Query(
        """
        SELECT s.songId, s.title, s.artistDisplay, al.title AS albumTitle, s.coverKey, s.durationMs, MIN(f.relativePath) AS relativePath
        FROM song s
        LEFT JOIN album al ON al.albumId = s.albumId
        JOIN song_file f ON f.songId = s.songId AND f.source = 'LOCAL' AND f.status = 'OK'
        WHERE s.songId IN (:songIds)
        GROUP BY s.songId
        """,
    )
    suspend fun playable(songIds: List<String>): List<PlayableRow>

    companion object {
        const val SONG_SELECT = """
            SELECT s.songId, s.title, s.artistDisplay, al.title AS albumTitle, s.year, s.trackNo, s.discNo,
                   s.durationMs, s.coverKey,
                   (SELECT f.relativePath FROM song_file f WHERE f.songId = s.songId ORDER BY f.status = 'OK' DESC, f.source LIMIT 1) AS relativePath,
                   EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK') AS available
            FROM song s LEFT JOIN album al ON al.albumId = s.albumId
        """
        const val AVAILABLE = "AND EXISTS (SELECT 1 FROM song_file f2 WHERE f2.songId = s.songId AND f2.status = 'OK')"
    }
}
