package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

data class SongIdentityRow(
    val songId: String,
    val dropcrateId: String?,
    val audioFingerprint: String?,
    val metadataKey: String?,
    val title: String?,
    val artistDisplay: String?,
)

data class SongPathRow(val songId: String, val relativePath: String)

/** Massenlesen und -schreiben für Sicherung und Wiederherstellung (Kap. 2.15). */
@Dao
interface BackupDao {
    @Query("SELECT songId, dropcrateId, audioFingerprint, metadataKey, title, artistDisplay FROM song")
    suspend fun songIdentities(): List<SongIdentityRow>

    @Query("SELECT songId, relativePath FROM song_file WHERE songId IS NOT NULL")
    suspend fun songPaths(): List<SongPathRow>

    @Query("SELECT * FROM user_song_state")
    suspend fun states(): List<UserSongStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStates(states: List<UserSongStateEntity>)

    @Query("SELECT * FROM playlist ORDER BY playlistId")
    suspend fun playlists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_entry ORDER BY playlistId, position")
    suspend fun playlistEntries(): List<PlaylistEntryEntity>

    @Query("SELECT * FROM queue ORDER BY orderIdx")
    suspend fun queues(): List<QueueEntity>

    @Query("SELECT * FROM queue_entry ORDER BY queueId, position")
    suspend fun queueEntries(): List<QueueEntryEntity>

    @Query("DELETE FROM queue")
    suspend fun deleteAllQueues()

    @Query("SELECT * FROM play_event ORDER BY startedAt")
    suspend fun events(): List<PlayEventEntity>

    @Insert
    suspend fun insertEvents(events: List<PlayEventEntity>)

    @Query("SELECT * FROM folder_sort_pref")
    suspend fun folderSorts(): List<FolderSortPrefEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolderSorts(prefs: List<FolderSortPrefEntity>)

    @Query("SELECT value FROM split_exception")
    suspend fun splitExceptions(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSplitExceptions(values: List<SplitExceptionEntity>)

    @Query("DELETE FROM split_exception")
    suspend fun clearSplitExceptions()
}
