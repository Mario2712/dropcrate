package io.github.mario2712.dropcrate.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        AlbumEntity::class,
        SongEntity::class,
        SongFileEntity::class,
        PersonEntity::class,
        SongPersonCrossRef::class,
        GenreEntity::class,
        SongGenreCrossRef::class,
        CollectionEntity::class,
        SongCollectionCrossRef::class,
        UserSongStateEntity::class,
        PlaylistEntity::class,
        PlaylistEntryEntity::class,
        QueueEntity::class,
        QueueEntryEntity::class,
        FolderSortPrefEntity::class,
        SplitExceptionEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class DropcrateDatabase : RoomDatabase() {
    abstract fun indexDao(): IndexDao
    abstract fun browseDao(): BrowseDao
    abstract fun queueDao(): QueueDao
    abstract fun userStateDao(): UserStateDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
        const val NAME = "dropcrate.db"
    }
}
