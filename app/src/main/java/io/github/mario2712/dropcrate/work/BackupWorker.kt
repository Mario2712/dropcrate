package io.github.mario2712.dropcrate.work

import android.content.Context
import android.os.Environment
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.mario2712.dropcrate.data.backup.BackupRepository
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Wöchentliche lokale Sicherung (BAK-06), nur bei Änderungen. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun backups(): BackupRepository
        fun dropboxBackups(): io.github.mario2712.dropcrate.data.backup.DropboxBackups
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        val backups = deps.backups()
        if (!backups.autoBackupEnabled.first()) return Result.success()
        if (!Environment.isExternalStorageManager()) return Result.success()
        return runCatching {
            backups.autoBackup()
            // Kopie in die Dropbox; scheitert sie (kein erlaubtes Netz), folgt sie beim nächsten App-Start bzw. Netzwechsel
            runCatching { deps.dropboxBackups().uploadPending() }
        }.fold({ Result.success() }, { Result.retry() })
    }

    companion object {
        private const val NAME = "weekly-backup"

        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<BackupWorker>(7, TimeUnit.DAYS, 1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
