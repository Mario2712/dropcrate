package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class OutboxCounts(val pending: Int, val conflicts: Int, val failed: Int)

/** Outbox-Eintrag mit Anzeigename für die Konfliktliste. */
data class OutboxRow(
    val songId: String,
    val relativePath: String,
    val title: String?,
    val artistDisplay: String?,
    val state: OutboxState,
    val error: String?,
)

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: TagOutboxEntity)

    @Query("SELECT * FROM tag_outbox WHERE songId = :songId")
    suspend fun get(songId: String): TagOutboxEntity?

    @Query("SELECT * FROM tag_outbox WHERE state = 'PENDING' ORDER BY updatedAt LIMIT 1")
    suspend fun nextPending(): TagOutboxEntity?

    @Query("UPDATE tag_outbox SET state = :state, error = :error WHERE songId = :songId")
    suspend fun setState(songId: String, state: OutboxState, error: String?)

    @Query("UPDATE tag_outbox SET state = 'PENDING', error = NULL, overwrite = :overwrite WHERE songId = :songId")
    suspend fun retry(songId: String, overwrite: Boolean)

    @Query("DELETE FROM tag_outbox WHERE songId = :songId")
    suspend fun delete(songId: String)

    @Query(
        """SELECT (SELECT COUNT(*) FROM tag_outbox WHERE state = 'PENDING') AS pending,
                  (SELECT COUNT(*) FROM tag_outbox WHERE state = 'CONFLICT') AS conflicts,
                  (SELECT COUNT(*) FROM tag_outbox WHERE state = 'FAILED') AS failed""",
    )
    fun observeCounts(): Flow<OutboxCounts>

    @Query(
        """SELECT o.songId, o.relativePath, s.title, s.artistDisplay, o.state, o.error
           FROM tag_outbox o LEFT JOIN song s ON s.songId = o.songId
           ORDER BY o.state = 'PENDING', o.updatedAt""",
    )
    fun observeRows(): Flow<List<OutboxRow>>
}
