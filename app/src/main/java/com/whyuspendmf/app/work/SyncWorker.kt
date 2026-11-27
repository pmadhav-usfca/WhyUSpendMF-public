package com.whyuspendmf.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.whyuspendmf.app.WhyUSpendApp
import com.whyuspendmf.app.data.MissingKeys
import com.whyuspendmf.app.data.Notifier
import java.util.concurrent.TimeUnit

/** Background sync on the phone itself: every 12 hours, on any network, not when the battery is low. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as WhyUSpendApp
        return try {
            val outcome = app.engine.syncAll(force = false)
            Notifier.post(applicationContext, outcome.newAlerts)
            runCatching { com.whyuspendmf.app.widget.SpendWidget.refresh(applicationContext) }
            Result.success()
        } catch (e: MissingKeys) {
            Result.success()                 // nothing to do until keys are added
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val NAME = "whyuspendmf-sync"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<SyncWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
