package io.github.mario2712.dropcrate.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.library.CoverStore
import io.github.mario2712.dropcrate.data.library.FileCoverStore
import io.github.mario2712.dropcrate.data.library.LibraryIndexer
import io.github.mario2712.dropcrate.data.library.LibraryScanner
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LibraryModule {

    @Provides
    @Singleton
    fun provideCoverStore(@ApplicationContext context: Context): CoverStore =
        FileCoverStore(File(context.filesDir, "covers"))

    @Provides
    @Singleton
    fun provideLibrarySettings(@ApplicationContext context: Context) = LibrarySettings(context)

    @Provides
    @Singleton
    fun provideLibraryIndexer(db: DropcrateDatabase, coverStore: CoverStore) = LibraryIndexer(db, coverStore)

    @Provides
    @Singleton
    fun providePlaylistRepository(db: DropcrateDatabase) = io.github.mario2712.dropcrate.data.playlist.PlaylistRepository(db)

    @Provides
    @Singleton
    fun provideTagEditRepository(
        browse: io.github.mario2712.dropcrate.data.db.BrowseDao,
        settings: LibrarySettings,
        scanner: LibraryScanner,
        dropbox: io.github.mario2712.dropcrate.data.dropbox.DropboxSync,
        outbox: io.github.mario2712.dropcrate.data.tagedit.TagOutbox,
    ) = io.github.mario2712.dropcrate.data.tagedit.TagEditRepository(browse, settings, scanner, dropbox, outbox)

    @Provides
    @Singleton
    fun provideMetadataLookup() = io.github.mario2712.dropcrate.data.lookup.MetadataLookupService(
        io.github.mario2712.dropcrate.data.lookup.OkHttpFetcher(),
    )

    @Provides
    @Singleton
    fun provideCoverProcessor(@ApplicationContext context: Context) = io.github.mario2712.dropcrate.data.tagedit.CoverProcessor(context)

    @Provides
    @Singleton
    fun provideLibraryScanner(db: DropcrateDatabase, indexer: LibraryIndexer, settings: LibrarySettings) =
        LibraryScanner(db, indexer, settings)
}
