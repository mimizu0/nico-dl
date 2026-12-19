package com.example.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.NicoDlpApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class UpdateActionReceiver : BroadcastReceiver() {
  companion object {
    const val ACTION_UPDATE_YTDLP = "com.example.nicodlp.ACTION_UPDATE_YTDLP"
  }

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ACTION_UPDATE_YTDLP) return
    val app = context.applicationContext as? NicoDlpApplication ?: return
    val pendingResult = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val settings = app.settingsStore.getCurrentSettings()
        val res = app.engineManager.updateYtDlp(settings.updateChannel)
        val message =
          res.getOrElse { "更新に失敗しました: ${it.message ?: "不明なエラー"}" }
        NotificationHelper.showUpdateNotification(
          context = context,
          title = "yt-dlp 更新結果",
          message = message,
          canDirectUpdateYtDlp = false,
        )
      } finally {
        pendingResult.finish()
      }
    }
  }
}
