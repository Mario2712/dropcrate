package io.github.mario2712.dropcrate.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.MainActivity
import io.github.mario2712.dropcrate.R
import io.github.mario2712.dropcrate.data.dropbox.DropboxSync
import io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Führt den Dropbox-Sync als Hintergrundauftrag mit Fortschritts-Benachrichtigung aus, damit er auch weiterläuft,
 * wenn die App nicht im Vordergrund ist (Android friert sonst Hintergrund-Apps ein).
 */
class DropboxSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun dropboxSync(): DropboxSync
    }

    private val sync = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).dropboxSync()

    override suspend fun doWork(): Result = coroutineScope {
        setForeground(foregroundInfo("Dropbox wird synchronisiert …", 0, 0))
        val progress = launch {
            sync.state.collectLatest { s ->
                if (s is DropboxSyncState.Indexing) {
                    runCatching { setForeground(foregroundInfo("Indexiere ${s.done} / ${s.total}", s.done, s.total)) }
                }
            }
        }
        sync.runSync()
        progress.cancel()
        Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Dropbox wird synchronisiert …", 0, 0)

    private fun foregroundInfo(text: String, done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Synchronisierung", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            applicationContext, 1, Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Dropcrate")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setProgress(total, done, total == 0)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val CHANNEL = "sync"
        private const val NOTIFICATION_ID = 4711
        private const val WORK_NAME = "dropbox-sync"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<DropboxSyncWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
