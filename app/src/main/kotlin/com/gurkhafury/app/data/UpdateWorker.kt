package com.gurkhafury.app.data

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Every ~6 hours, on any network and with battery not low: look for a new release and download it quietly. */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
  override suspend fun doWork(): Result = try { Updater.backgroundUpdate(applicationContext); Result.success() } catch (e: Exception) { Result.retry() }

  companion object {
    fun schedule(ctx: Context) {
      val req = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()).build()
      WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("gf-update", ExistingPeriodicWorkPolicy.KEEP, req)
    }
  }
}
