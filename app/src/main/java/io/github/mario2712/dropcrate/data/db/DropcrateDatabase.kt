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
        TagOutboxEntity::class,
        SongAlbumExtraEntity::class,
        AlbumInfoEntity::class,
    ],
    version = 9,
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
    abstract fun outboxDao(): OutboxDao
    abstract fun backupDao(): BackupDao
    abstract fun statsDao(): StatsDao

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

        /** v3 → v4: Ausgang für Tag-Änderungen an Dropbox-Dateien. */
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_3_4_SQL.forEach(db::execSQL)
            }
        }

        /** v4 → v5: zusätzlicher Index für schnellere Song-Listen. */
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_4_5_SQL.forEach(db::execSQL)
            }
        }

        /** v5 → v6: Gastmusiker-Kennzeichen (feat./ft.). Wird beim nächsten Start durch Neu-Aufteilen befüllt. */
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_5_6_SQL.forEach(db::execSQL)
            }
        }

        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_8_9_SQL.forEach(db::execSQL)
            }
        }

        /** Album-Infos: Bereich (Musik/Soundtracks) für Alben ohne eigene Datei; bestehende Einträge gelten für beide. */
        val MIGRATION_8_9_SQL = listOf(
            "ALTER TABLE `album_info` ADD COLUMN `area` INTEGER",
        )

        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_7_8_SQL.forEach(db::execSQL)
            }
        }

        /** Album-Infos (Jahr/Cover) für Alben ohne eigene Datei: neue Tabelle, bestehende Daten bleiben unverändert. */
        val MIGRATION_7_8_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `album_info` (`title` TEXT NOT NULL, `albumArtist` TEXT NOT NULL, `year` INTEGER, " +
                "`coverKey` TEXT, PRIMARY KEY(`title`, `albumArtist`))",
        )

        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_6_7_SQL.forEach(db::execSQL)
            }
        }

        /** „Auch auf Album“: neue Tabelle, bestehende Daten bleiben unverändert. */
        val MIGRATION_6_7_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `song_album_extra` (`songId` TEXT NOT NULL, `albumId` INTEGER NOT NULL, `discNo` INTEGER, " +
                "`trackNo` INTEGER, PRIMARY KEY(`songId`, `albumId`))",
            "CREATE INDEX IF NOT EXISTS `index_song_album_extra_albumId` ON `song_album_extra` (`albumId`)",
        )

        val MIGRATION_5_6_SQL = listOf(
            "ALTER TABLE `song_person` ADD COLUMN `guest` INTEGER NOT NULL DEFAULT 0",
        )

        val MIGRATION_4_5_SQL = listOf(
            "CREATE INDEX IF NOT EXISTS `index_song_file_songId_status_source` ON `song_file` (`songId`, `status`, `source`)",
        )

        val MIGRATION_3_4_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `tag_outbox` (`songId` TEXT NOT NULL, `dropboxId` TEXT NOT NULL, `relativePath` TEXT NOT NULL, " +
                "`baseRev` TEXT, `fromLocal` INTEGER NOT NULL, `fieldsJson` TEXT NOT NULL, `cover` TEXT, `overwrite` INTEGER NOT NULL, " +
                "`state` TEXT NOT NULL, `error` TEXT, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`songId`))",
        )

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
