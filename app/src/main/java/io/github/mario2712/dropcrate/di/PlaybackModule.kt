package io.github.mario2712.dropcrate.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.data.db.BrowseDao
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.UserStateDao
import io.github.mario2712.dropcrate.data.library.CoverStore
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.queue.QueueRepository
import io.github.mario2712.dropcrate.playback.MediaItemFactory
import io.github.mario2712.dropcrate.playback.PlayerController
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PlaybackModule {

    @Provides
    @Singleton
    fun provideQueueRepository(db: DropcrateDatabase) = QueueRepository(db)

    @Provides
    @Singleton
    fun provideMediaItemFactory(browse: BrowseDao, settings: LibrarySettings, coverStore: CoverStore) =
        MediaItemFactory(browse, settings, coverStore)

    @Provides
    @Singleton
    fun providePlayerController(
        @ApplicationContext context: Context,
        queues: QueueRepository,
        items: MediaItemFactory,
        userState: UserStateDao,
        settings: LibrarySettings,
        dropbox: io.github.mario2712.dropcrate.data.dropbox.DropboxSync,
        network: io.github.mario2712.dropcrate.data.network.NetworkMonitor,
    ) = PlayerController(context, queues, items, userState, settings, dropbox, network)
}
