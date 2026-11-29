package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class TransferCounts(val pending: Int, val failed: Int)

@Dao
interface TransferDao {
    @Insert
    suspend fun insert(jobs: List<TransferJobEntity>)

    @Query("SELECT * FROM transfer_job WHERE state = 'PENDING' ORDER BY id LIMIT 1")
    suspend fun nextPending(): TransferJobEntity?

    @Query("SELECT COUNT(*) FROM transfer_job WHERE state = 'PENDING' AND type = :type AND songId = :songId")
    suspend fun pendingCount(type: TransferType, songId: String): Int

    @Query("UPDATE transfer_job SET state = :state, error = :error WHERE id = :id")
    suspend fun finish(id: Long, state: TransferState, error: String?)

    @Query(
        """SELECT (SELECT COUNT(*) FROM transfer_job WHERE state = 'PENDING') AS pending,
                  (SELECT COUNT(*) FROM transfer_job WHERE state = 'FAILED') AS failed""",
    )
    fun observeCounts(): Flow<TransferCounts>

    @Query("SELECT error FROM transfer_job WHERE state = 'FAILED' ORDER BY id DESC LIMIT 1")
    fun observeLastError(): Flow<String?>

    @Query("DELETE FROM transfer_job WHERE state != 'PENDING'")
    suspend fun clearFinished()
}
