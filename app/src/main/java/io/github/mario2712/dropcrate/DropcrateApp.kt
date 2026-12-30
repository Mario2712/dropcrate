package io.github.mario2712.dropcrate

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.github.mario2712.dropcrate.data.dropbox.CacheStateUpdater
import io.github.mario2712.dropcrate.data.dropbox.DropboxSync
import io.github.mario2712.dropcrate.data.dropbox.TransferRepository
import io.github.mario2712.dropcrate.data.network.NetworkMonitor
import io.github.mario2712.dropcrate.playback.StreamingCache
import io.github.mario2712.dropcrate.work.DropboxSyncWorker
import io.github.mario2712.dropcrate.work.TransferWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class DropcrateApp : Application() {

    @Inject lateinit var dropboxSync: DropboxSync
    @Inject lateinit var transfers: TransferRepository
    @Inject lateinit var network: NetworkMonitor
    @Inject lateinit var streaming: StreamingCache
    @Inject lateinit var cacheState: CacheStateUpdater
    @Inject lateinit var outbox: io.github.mario2712.dropcrate.data.tagedit.TagOutbox
    @Inject lateinit var backups: io.github.mario2712.dropcrate.data.backup.BackupRepository
    @Inject lateinit var scanner: io.github.mario2712.dropcrate.data.library.LibraryScanner
    @Inject lateinit var librarySettings: io.github.mario2712.dropcrate.data.library.LibrarySettings
    @Inject lateinit var dropboxBackups: io.github.mario2712.dropcrate.data.backup.DropboxBackups

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Dropbox-Sync und Transfers immer als Hintergrundauftrag (laufen weiter, wenn die App nicht sichtbar ist).
        dropboxSync.backgroundStarter = { DropboxSyncWorker.enqueue(this) }
        dropboxSync.networkGate = { network.permissions.value.canSync }
        transfers.starter = { TransferWorker.enqueue(this) }
        transfers.dropboxSyncTrigger = { dropboxSync.sync() }
        streaming.networkAllowed = { network.permissions.value.canStream }
        outbox.starter = { TransferWorker.enqueue(this) }
        outbox.dropboxSyncTrigger = { dropboxSync.sync() }

        appScope.launch { runCatching { cacheState.refresh() } }
        // Einmalig nach dem Update: Interpreten neu aufteilen, damit Gastmusiker (feat./ft.) erkannt werden
        appScope.launch {
            if (!librarySettings.guestSplitDone.first()) {
                runCatching { scanner.resplit().join() }.onSuccess { librarySettings.setGuestSplitDone() }
            }
        }
        appScope.launch { io.github.mario2712.dropcrate.work.BackupWorker.schedule(this@DropcrateApp, backups.autoBackupEnabled.first()) }
        // Beim Start offene Aufträge und Tag-Änderungen fortsetzen
        appScope.launch {
            val open = outbox.observeCounts().first().pending + transfers.observeCounts().first().pending
            if (open > 0) TransferWorker.enqueue(this@DropcrateApp)
        }
        // Offene Transfers fortsetzen, sobald ein Netz sie erlaubt.
        appScope.launch {
            network.permissions.map { it.canDownload || it.canUpload }.distinctUntilChanged().drop(1).collect { ok ->
                if (ok) TransferWorker.enqueue(this@DropcrateApp)
            }
        }
        // Noch nicht hochgeladene Sicherung in die Dropbox kopieren, sobald Uploads erlaubt sind
        appScope.launch {
            network.permissions.map { it.canUpload }.distinctUntilChanged().collect { ok ->
                if (ok) runCatching { dropboxBackups.uploadPending() }
            }
        }
    }
}
