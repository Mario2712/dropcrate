package io.github.mario2712.dropcrate.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.BrowseDao
import io.github.mario2712.dropcrate.data.db.IndexDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DropcrateDatabase =
        Room.databaseBuilder(context, DropcrateDatabase::class.java, DropcrateDatabase.NAME)
            // Keine destruktive Migration: Benutzerdaten (Favoriten, Playlists) dürfen nie verloren gehen.
            .addMigrations(DropcrateDatabase.MIGRATION_1_2, DropcrateDatabase.MIGRATION_2_3, DropcrateDatabase.MIGRATION_3_4, DropcrateDatabase.MIGRATION_4_5, DropcrateDatabase.MIGRATION_5_6, DropcrateDatabase.MIGRATION_6_7, DropcrateDatabase.MIGRATION_7_8, DropcrateDatabase.MIGRATION_8_9)
            .build()

    @Provides
    fun provideIndexDao(db: DropcrateDatabase): IndexDao = db.indexDao()

    @Provides
    fun provideQueueDao(db: DropcrateDatabase): io.github.mario2712.dropcrate.data.db.QueueDao = db.queueDao()

    @Provides
    fun provideUserStateDao(db: DropcrateDatabase): io.github.mario2712.dropcrate.data.db.UserStateDao = db.userStateDao()

    @Provides
    fun provideTransferDao(db: DropcrateDatabase): io.github.mario2712.dropcrate.data.db.TransferDao = db.transferDao()

    @Provides
    fun provideOutboxDao(db: DropcrateDatabase): io.github.mario2712.dropcrate.data.db.OutboxDao = db.outboxDao()

    @Provides
    fun providePlayEventDao(db: DropcrateDatabase): io.github.mario2712.dropcrate.data.db.PlayEventDao = db.playEventDao()

    @Provides
    fun providePlaylistDao(db: DropcrateDatabase): io.github.mario2712.dropcrate.data.db.PlaylistDao = db.playlistDao()

    @Provides
    fun provideBrowseDao(db: DropcrateDatabase): BrowseDao = db.browseDao()
}
