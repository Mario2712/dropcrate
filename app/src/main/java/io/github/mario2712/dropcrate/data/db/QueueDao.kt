package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueDao {

    @Query("SELECT * FROM queue ORDER BY orderIdx")
    fun observeQueues(): Flow<List<QueueEntity>>

    @Query("SELECT * FROM queue ORDER BY orderIdx")
    suspend fun queues(): List<QueueEntity>

    @Query("SELECT * FROM queue WHERE queueId = :queueId")
    suspend fun queue(queueId: Long): QueueEntity?

    /** Die aktive Queue ist die zuletzt gespielte. */
    @Query("SELECT * FROM queue ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun activeQueue(): QueueEntity?

    @Query("SELECT * FROM queue ORDER BY lastPlayedAt DESC LIMIT 1")
    fun observeActiveQueue(): Flow<QueueEntity?>

    @Query("SELECT * FROM queue WHERE sourceType = :type AND sourceRef = :ref LIMIT 1")
    suspend fun queueBySource(type: QueueSourceType, ref: String): QueueEntity?

    @Insert
    suspend fun insertQueue(queue: QueueEntity): Long

    @Update
    suspend fun updateQueue(queue: QueueEntity)

    @Query("DELETE FROM queue WHERE queueId = :queueId")
    suspend fun deleteQueue(queueId: Long)

    @Query("UPDATE queue SET positionIndex = :index, positionMs = :positionMs WHERE queueId = :queueId")
    suspend fun updatePosition(queueId: Long, index: Int, positionMs: Long)

    @Query("UPDATE queue SET lastPlayedAt = :time WHERE queueId = :queueId")
    suspend fun touch(queueId: Long, time: Long)

    @Query("SELECT * FROM queue_entry WHERE queueId = :queueId ORDER BY position")
    suspend fun entries(queueId: Long): List<QueueEntryEntity>

    @Query("DELETE FROM queue_entry WHERE queueId = :queueId")
    suspend fun clearEntries(queueId: Long)

    @Insert
    suspend fun insertEntries(entries: List<QueueEntryEntity>)
}

@Dao
interface UserStateDao {

    @Query("SELECT * FROM user_song_state WHERE songId = :songId")
    fun observe(songId: String): Flow<UserSongStateEntity?>

    @Query("SELECT * FROM user_song_state WHERE songId = :songId")
    suspend fun get(songId: String): UserSongStateEntity?

    @Query("SELECT songId FROM user_song_state WHERE favorite = 1")
    fun observeFavoriteIds(): Flow<List<String>>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsert(state: UserSongStateEntity)

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(state: UserSongStateEntity)

    @Query("UPDATE user_song_state SET playCount = playCount + 1, lastPlayed = :time WHERE songId = :songId")
    suspend fun incrementPlay(songId: String, time: Long)

    @Query("UPDATE user_song_state SET skipCount = skipCount + 1 WHERE songId = :songId")
    suspend fun incrementSkip(songId: String)
}
