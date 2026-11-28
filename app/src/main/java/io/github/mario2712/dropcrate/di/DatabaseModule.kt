package io.github.mario2712.dropcrate.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.LibraryDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DropcrateDatabase =
        Room.databaseBuilder(context, DropcrateDatabase::class.java, DropcrateDatabase.NAME)
            // Keine destruktive Migration: Benutzerdaten (Favoriten, Playlists) dürfen nie verloren gehen.
            .build()

    @Provides
    fun provideLibraryDao(db: DropcrateDatabase): LibraryDao = db.libraryDao()
}
