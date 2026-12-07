package io.github.hamsterprojekt.hamster

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.hamsterprojekt.hamster.storage.AuthenticationRequired
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Runs the sync of the cloud storage: soon after a change, and every 15 minutes. */
object SyncScheduler {
    private const val ONCE = "sync-once"
    private const val PERIODIC = "sync-periodic"

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** After a change: wait a few seconds, so that a burst of edits makes one sync. */
    fun syncSoon(context: Context, delaySeconds: Long = 5) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(online)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE, request)
    }

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as HamsterApp).container
        val session = container.session()
        val engine = session.sync ?: return Result.success()
        val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        return try {
            // a conflict is merged on the next round
            var rounds = 0
            do {
                val report = engine.sync()
                rounds++
            } while (report.retry && rounds < 3)
            container.settings.setSyncStatus("Synced with ${session.settings.provider.label} at $time")
            Result.success()
        } catch (e: AuthenticationRequired) {
            container.settings.setSyncStatus("${e.message} (sync stopped at $time)")
            Result.success()
        } catch (e: Exception) {
            container.settings.setSyncStatus("Sync failed at $time: ${e.message}")
            Result.retry()
        }
    }
}
