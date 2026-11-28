package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface PlayEventDao {
    @Insert
    suspend fun insert(event: PlayEventEntity): Long

    @Query("SELECT * FROM play_event ORDER BY startedAt")
    suspend fun all(): List<PlayEventEntity>

    @Query("SELECT COUNT(*) FROM play_event")
    suspend fun count(): Int
}
