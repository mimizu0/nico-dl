package com.example.engine

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.NicoDlpApplication
import com.example.data.model.UpdateBehavior
import com.example.data.model.UpdateFrequency
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? NicoDlpApplication ?: return Result.failure()
    val settings = app.settingsStore.getCurrentSettings()
    if (!settings.setupCompleted) return Result.success()

    val res =
      app.engineManager.checkForUpdates(
        channel = settings.updateChannel,
        notifyUser = settings.updateBehavior == UpdateBehavior.NOTIFY_ONLY,
      )
    val summary = res.getOrNull() ?: return Result.retry()

    if (summary.ytDlpHasUpdate && settings.updateBehavior == UpdateBehavior.AUTO_UPDATE_YTDLP) {
      app.engineManager.updateYtDlp(settings.updateChannel)
    }
    return Result.success()
  }

  companion object {
    private const val UNIQUE_WORK_NAME = "nico_dlp_periodic_update_check"

    fun schedule(
      context: Context,
      frequency: UpdateFrequency,
      wifiOnly: Boolean,
      updateExisting: Boolean = false,
    ) {
      val wm = WorkManager.getInstance(context)
      val intervalHours = frequency.intervalHours
      if (intervalHours == null) {
        wm.cancelUniqueWork(UNIQUE_WORK_NAME)
        return
      }
      val constraints =
        Constraints.Builder()
          .setRequiredNetworkType(
            if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
          )
          .build()

      val request =
        PeriodicWorkRequestBuilder<UpdateCheckWorker>(intervalHours, TimeUnit.HOURS)
          .setConstraints(constraints)
          .build()

      wm.enqueueUniquePeriodicWork(
        UNIQUE_WORK_NAME,
        // KEEP avoids resetting the existing schedule on every app launch; settings changes pass UPDATE.
        if (updateExisting) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
        request,
      )
    }
  }
}
