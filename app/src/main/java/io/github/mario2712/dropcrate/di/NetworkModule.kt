package io.github.mario2712.dropcrate.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.dropbox.CacheStateUpdater
import io.github.mario2712.dropcrate.data.dropbox.DropboxAuth
import io.github.mario2712.dropcrate.data.dropbox.DropboxFiles
import io.github.mario2712.dropcrate.data.dropbox.TransferRepository
import io.github.mario2712.dropcrate.data.library.LibraryScanner
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.network.NetworkMonitor
import io.github.mario2712.dropcrate.data.network.NetworkSettings
import io.github.mario2712.dropcrate.playback.StreamingCache
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideNetworkSettings(@ApplicationContext context: Context) = NetworkSettings(context)

    @Provides
    @Singleton
    fun provideNetworkMonitor(@ApplicationContext context: Context, settings: NetworkSettings) = NetworkMonitor(context, settings)

    @Provides
    @Singleton
    fun provideDropboxFiles(auth: DropboxAuth) = DropboxFiles(auth)

    @Provides
    @Singleton
    fun provideTransferRepository(
        db: DropcrateDatabase,
        files: DropboxFiles,
        settings: LibrarySettings,
        scanner: LibraryScanner,
        network: NetworkMonitor,
    ) = TransferRepository(db, files, settings, scanner, network)

    @Provides
    @Singleton
    fun provideTagOutbox(
        @ApplicationContext context: Context,
        db: DropcrateDatabase,
        files: DropboxFiles,
        settings: LibrarySettings,
        network: NetworkMonitor,
    ) = io.github.mario2712.dropcrate.data.tagedit.TagOutbox(db, files, settings, network, java.io.File(context.filesDir, "outbox"))

    @Provides
    @Singleton
    fun provideBackupRepository(
        @ApplicationContext context: Context,
        db: DropcrateDatabase,
        library: LibrarySettings,
        network: NetworkSettings,
        covers: io.github.mario2712.dropcrate.data.library.CoverStore,
    ) = io.github.mario2712.dropcrate.data.backup.BackupRepository(context, db, library, network, covers)

    @Provides
    @Singleton
    fun provideDropboxBackups(
        @ApplicationContext context: Context,
        auth: DropboxAuth,
        files: DropboxFiles,
        settings: LibrarySettings,
        network: NetworkMonitor,
        backups: io.github.mario2712.dropcrate.data.backup.BackupRepository,
    ) = io.github.mario2712.dropcrate.data.backup.DropboxBackups(context, auth, files, settings, network, backups)

    @Provides
    @Singleton
    fun provideCacheStateUpdater(db: DropcrateDatabase, streaming: StreamingCache) = CacheStateUpdater(db, streaming)
}
