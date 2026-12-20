package com.example

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.db.NicoDlpDatabase
import com.example.data.db.NicoDlpRepository
import com.example.data.prefs.SettingsStore
import com.example.engine.EngineManager
import com.example.engine.NotificationHelper
import com.example.engine.UpdateCheckWorker
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NicoDlpApplication : Application() {
  lateinit var database: NicoDlpDatabase
    private set
  lateinit var repository: NicoDlpRepository
    private set
  lateinit var settingsStore: SettingsStore
    private set
  lateinit var engineManager: EngineManager
    private set

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    NotificationHelper.ensureChannels(this)
    database = NicoDlpDatabase.getInstance(this)
    repository = NicoDlpRepository(database.dao())
    settingsStore = SettingsStore(this)
    engineManager = EngineManager(this, settingsStore)

    appScope.launch {
      // Clean leftover temp cookies and interrupted tasks
      runCatching { File(cacheDir, "cookie_tmp").deleteRecursively() }
      repository.recoverStaleTasks()

      val settings = settingsStore.getCurrentSettings()
      // WorkManager may be unavailable in direct-boot / stripped environments; never crash startup.
      runCatching {
        UpdateCheckWorker.schedule(
          context = this@NicoDlpApplication,
          frequency = settings.updateFrequency,
          wifiOnly = settings.wifiOnlyUpdateCheck,
        )
      }
      if (settings.setupCompleted) {
        engineManager.initializeRuntime(installLatestYtDlp = false, channel = settings.updateChannel)
        val hoursSinceLast = (System.currentTimeMillis() - settings.lastUpdateCheckEpochMs) / 3_600_000L
        if (settings.checkUpdateOnLaunch && hoursSinceLast >= 1L) {
          // Honor the Wi-Fi-only preference for the launch check as well (periodic work uses a constraint).
          if (!settings.wifiOnlyUpdateCheck || isOnUnmeteredNetwork()) {
            engineManager.checkForUpdates(channel = settings.updateChannel, notifyUser = false)
          }
        }
      }
    }
  }

  private fun isOnUnmeteredNetwork(): Boolean =
    runCatching {
      val cm = getSystemService(ConnectivityManager::class.java) ?: return false
      val network = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(network) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)
}
