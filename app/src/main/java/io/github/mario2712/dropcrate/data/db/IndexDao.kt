package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

/** Schreib- und Suchoperationen für die Indexierung (Scan). */
@Dao
interface IndexDao {

    // ---------- Dateien ----------

    @Query("SELECT * FROM song_file WHERE source = :source")
    suspend fun filesBySource(source: FileSource): List<SongFileEntity>

    @Query("SELECT * FROM song_file WHERE songId = :songId")
    suspend fun filesOfSong(songId: String): List<SongFileEntity>

    @Insert
    suspend fun insertFile(file: SongFileEntity): Long

    @Update
    suspend fun updateFile(file: SongFileEntity)

    @Query("UPDATE song_file SET status = :status WHERE fileId IN (:ids)")
    suspend fun setStatus(ids: List<Long>, status: FileStatus)

    @Query("UPDATE song_file SET cacheState = :state WHERE fileId IN (:ids)")
    suspend fun setCacheState(ids: List<Long>, state: CacheState)

    @Query("SELECT * FROM song_file WHERE songId = :songId AND source = :source AND status = 'OK' LIMIT 1")
    suspend fun okFile(songId: String, source: FileSource): SongFileEntity?

    @Query("SELECT * FROM song_file WHERE songId = :songId AND source = :source AND status = 'OK' ORDER BY fileId")
    suspend fun okFiles(songId: String, source: FileSource): List<SongFileEntity>

    @Query("SELECT * FROM song_file WHERE dropboxId = :dropboxId AND source = 'DROPBOX' LIMIT 1")
    suspend fun fileByDropboxId(dropboxId: String): SongFileEntity?

    /** Erzwingt beim nächsten Scan/Sync das erneute Einlesen aller Dateien (Reparatur der Zuordnung). */
    @Query("UPDATE song_file SET audioFingerprint = NULL")
    suspend fun clearAllFingerprints()

    @Query("UPDATE song_file SET audioFingerprint = NULL WHERE songId = :songId")
    suspend fun clearFingerprints(songId: String)

    @Query("SELECT * FROM song_file WHERE songId = :songId ORDER BY source, relativePath")
    fun observeFilesOfSong(songId: String): kotlinx.coroutines.flow.Flow<List<SongFileEntity>>

    @Query("UPDATE song_file SET lastSeen = :time WHERE fileId IN (:ids)")
    suspend fun touch(ids: List<Long>, time: Long)

    @Query("DELETE FROM song_file WHERE fileId IN (:ids)")
    suspend fun deleteFiles(ids: List<Long>)

    // ---------- Songs ----------

    @Query("SELECT * FROM song WHERE songId = :songId")
    suspend fun song(songId: String): SongEntity?

    @Query("SELECT * FROM song")
    suspend fun allSongs(): List<SongEntity>

    @Query("SELECT * FROM song WHERE dropcrateId = :id")
    suspend fun songsByDropcrateId(id: String): List<SongEntity>

    /** Songs, deren Datei(en) oder zuletzt bekannter Fingerabdruck übereinstimmen. */
    @Query(
        """SELECT * FROM song WHERE audioFingerprint = :fingerprint
           OR songId IN (SELECT songId FROM song_file WHERE audioFingerprint = :fingerprint AND songId IS NOT NULL)""",
    )
    suspend fun songsByFingerprint(fingerprint: String): List<SongEntity>

    @Query("SELECT * FROM song WHERE metadataKey = :key")
    suspend fun songsByMetadataKey(key: String): List<SongEntity>

    @Insert
    suspend fun insertSong(song: SongEntity)

    @Update
    suspend fun updateSong(song: SongEntity)

    // ---------- Alben, Personen, Genres, Sammlungen ----------

    @Query("SELECT albumId FROM album WHERE title = :title AND albumArtistDisplay = :albumArtist")
    suspend fun albumId(title: String, albumArtist: String): Long?

    @Query("SELECT albumArtistDisplay FROM album WHERE albumId = :albumId")
    suspend fun albumArtistKey(albumId: Long): String?

    @Query("SELECT * FROM album_info WHERE title = :title AND albumArtist = :albumArtist")
    suspend fun albumInfo(title: String, albumArtist: String): AlbumInfoEntity?

    @Query("SELECT * FROM album_info")
    suspend fun albumInfos(): List<AlbumInfoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlbumInfo(info: AlbumInfoEntity)

    @Query("DELETE FROM album_info WHERE title = :title AND albumArtist = :albumArtist")
    suspend fun deleteAlbumInfo(title: String, albumArtist: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlbum(album: AlbumEntity): Long

    @Query("SELECT title FROM album WHERE albumId = :albumId")
    suspend fun albumTitle(albumId: Long): String?

    @Query("UPDATE album SET coverKey = :coverKey WHERE albumId = :albumId AND coverKey IS NULL")
    suspend fun setAlbumCoverIfMissing(albumId: Long, coverKey: String)

    @Query("SELECT personId FROM person WHERE name = :name")
    suspend fun personId(name: String): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPerson(person: PersonEntity): Long

    @Query("SELECT genreId FROM genre WHERE name = :name")
    suspend fun genreId(name: String): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGenre(genre: GenreEntity): Long

    @Query("SELECT collectionId FROM collection WHERE name = :name")
    suspend fun collectionId(name: String): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("DELETE FROM song_person WHERE songId = :songId")
    suspend fun clearPersons(songId: String)

    @Query("DELETE FROM song_genre WHERE songId = :songId")
    suspend fun clearGenres(songId: String)

    @Query("DELETE FROM song_collection WHERE songId = :songId")
    suspend fun clearCollections(songId: String)

    @Query("DELETE FROM song_album_extra WHERE songId = :songId")
    suspend fun clearAlbumExtras(songId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlbumExtras(extras: List<SongAlbumExtraEntity>)

    @Query("SELECT * FROM song_album_extra WHERE songId = :songId")
    suspend fun albumExtras(songId: String): List<SongAlbumExtraEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongPersons(refs: List<SongPersonCrossRef>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongGenres(refs: List<SongGenreCrossRef>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongCollections(refs: List<SongCollectionCrossRef>)

    /** Entfernt Alben, Personen, Genres und Sammlungen ohne Songs (nach einem Scan). */
    @Query(
        "DELETE FROM album WHERE albumId NOT IN (SELECT DISTINCT albumId FROM song WHERE albumId IS NOT NULL) " +
            "AND albumId NOT IN (SELECT albumId FROM song_album_extra)",
    )
    suspend fun deleteOrphanAlbums()

    @Query(
        "DELETE FROM person WHERE personId NOT IN (SELECT DISTINCT personId FROM song_person) " +
            "AND NOT EXISTS (SELECT 1 FROM song_album_extra x JOIN album a ON a.albumId = x.albumId " +
            "WHERE instr('; ' || a.albumArtistDisplay || '; ', '; ' || person.name || '; ') > 0)",
    )
    suspend fun deleteOrphanPersons()

    @Query("DELETE FROM genre WHERE genreId NOT IN (SELECT DISTINCT genreId FROM song_genre)")
    suspend fun deleteOrphanGenres()

    @Query("DELETE FROM collection WHERE collectionId NOT IN (SELECT DISTINCT collectionId FROM song_collection)")
    suspend fun deleteOrphanCollections()

    // ---------- Ausnahmeliste ----------

    @Query("SELECT value FROM split_exception ORDER BY value COLLATE NOCASE")
    suspend fun splitExceptions(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSplitException(e: SplitExceptionEntity)

    @Query("DELETE FROM split_exception WHERE value = :value")
    suspend fun deleteSplitException(value: String)
}
