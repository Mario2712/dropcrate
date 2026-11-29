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
        PlayEventEntity::class,
        TransferJobEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class DropcrateDatabase : RoomDatabase() {
    abstract fun indexDao(): IndexDao
    abstract fun browseDao(): BrowseDao
    abstract fun queueDao(): QueueDao
    abstract fun userStateDao(): UserStateDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playEventDao(): PlayEventDao
    abstract fun transferDao(): TransferDao

    companion object {
        const val NAME = "dropcrate.db"

        /** v1 → v2: Wiedergabe-Protokoll. Bestehende Daten bleiben unverändert. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_1_2_SQL.forEach(db::execSQL)
            }
        }

        /** v2 → v3: Transfer-Aufträge. */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_2_3_SQL.forEach(db::execSQL)
            }
        }

        val MIGRATION_2_3_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `transfer_job` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, " +
                "`songId` TEXT NOT NULL, `state` TEXT NOT NULL, `error` TEXT, `createdAt` INTEGER NOT NULL)",
        )

        val MIGRATION_1_2_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `play_event` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `songId` TEXT NOT NULL, " +
                "`startedAt` INTEGER NOT NULL, `listenedMs` INTEGER NOT NULL, `counted` INTEGER NOT NULL, `skipped` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_play_event_songId` ON `play_event` (`songId`)",
            "CREATE INDEX IF NOT EXISTS `index_play_event_startedAt` ON `play_event` (`startedAt`)",
        )
    }
}
