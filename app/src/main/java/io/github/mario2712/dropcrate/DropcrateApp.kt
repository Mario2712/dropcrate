package io.github.mario2712.dropcrate

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.github.mario2712.dropcrate.data.dropbox.DropboxSync
import io.github.mario2712.dropcrate.work.DropboxSyncWorker
import javax.inject.Inject

@HiltAndroidApp
class DropcrateApp : Application() {

    @Inject lateinit var dropboxSync: DropboxSync

    override fun onCreate() {
        super.onCreate()
        // Dropbox-Sync immer als Hintergrundauftrag ausführen (läuft auch weiter, wenn die App nicht sichtbar ist).
        dropboxSync.backgroundStarter = { DropboxSyncWorker.enqueue(this) }
    }
}
