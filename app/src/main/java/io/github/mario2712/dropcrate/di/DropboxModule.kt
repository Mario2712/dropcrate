package io.github.mario2712.dropcrate.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.data.dropbox.DropboxAuth
import io.github.mario2712.dropcrate.data.dropbox.DropboxLinks
import io.github.mario2712.dropcrate.data.dropbox.DropboxSync
import io.github.mario2712.dropcrate.data.library.LibraryIndexer
import io.github.mario2712.dropcrate.data.library.LibraryScanner
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.playback.StreamingCache
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DropboxModule {

    @Provides
    @Singleton
    fun provideDropboxAuth(@ApplicationContext context: Context) = DropboxAuth(context)

    @Provides
    @Singleton
    fun provideDropboxLinks(auth: DropboxAuth) = DropboxLinks(auth)

    @Provides
    @Singleton
    fun provideDropboxSync(auth: DropboxAuth, links: DropboxLinks, indexer: LibraryIndexer, settings: LibrarySettings, scanner: LibraryScanner) =
        DropboxSync(auth, links, indexer, settings, scanner)

    /** Nur eine Instanz pro Cache-Ordner erlaubt (SimpleCache) → Singleton. Größe wird beim Start gelesen. */
    @Provides
    @Singleton
    fun provideStreamingCache(@ApplicationContext context: Context, settings: LibrarySettings, links: DropboxLinks): StreamingCache {
        val mb = runBlocking { settings.cacheSizeMb.first() }
        return StreamingCache(context, mb * 1024L * 1024L, links)
    }
}
