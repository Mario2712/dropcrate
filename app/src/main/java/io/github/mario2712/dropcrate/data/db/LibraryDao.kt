package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Erste, minimale DAO. Wird in Phase M1 (lokaler Scan, Bibliotheks-Tabs) ausgebaut. */
@Dao
interface LibraryDao {
    @Query("SELECT COUNT(*) FROM song")
    fun observeSongCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM song_file WHERE status = 'OK'")
    fun observeAvailableFileCount(): Flow<Int>
}
