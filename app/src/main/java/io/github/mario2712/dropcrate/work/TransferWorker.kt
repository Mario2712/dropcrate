package io.github.mario2712.dropcrate.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.R
import io.github.mario2712.dropcrate.data.dropbox.TransferRepository

/** Verarbeitet Transfer-Aufträge und den Tag-Ausgang im Hintergrund (mit Benachrichtigung), nicht im Roaming. */
class TransferWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun transfers(): TransferRepository
        fun outbox(): io.github.mario2712.dropcrate.data.tagedit.TagOutbox
    }

    private val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
    private val transfers = deps.transfers()
    private val outbox = deps.outbox()

    override suspend fun doWork(): Result {
        setForeground(info("Übertragung läuft …"))
        transfers.processAll { text -> runCatching { setForegroundAsync(info(text)) } }
        outbox.processAll { text -> runCatching { setForegroundAsync(info(text)) } }
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Übertragung läuft …")

    private fun info(text: String): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Synchronisierung", NotificationManager.IMPORTANCE_LOW))
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Dropcrate")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build()
        return ForegroundInfo(4712, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        private const val CHANNEL = "sync"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<TransferWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_ROAMING).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("transfers", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
