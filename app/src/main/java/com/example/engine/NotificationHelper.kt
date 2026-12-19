package com.example.engine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object NotificationHelper {
  const val CHANNEL_DOWNLOADS = "nico_dlp_downloads"
  const val CHANNEL_UPDATES = "nico_dlp_updates"
  const val NOTIFICATION_ID_DOWNLOAD = 1001
  const val NOTIFICATION_ID_UPDATE = 2001
  const val NOTIFICATION_ID_APP_UPDATE = 2002

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val downloadChannel =
      NotificationChannel(
        CHANNEL_DOWNLOADS,
        context.getString(R.string.notification_channel_download),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = context.getString(R.string.notification_channel_download_desc)
        setShowBadge(false)
      }

    val updateChannel =
      NotificationChannel(
        CHANNEL_UPDATES,
        context.getString(R.string.notification_channel_updates),
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = context.getString(R.string.notification_channel_updates_desc)
      }

    manager.createNotificationChannel(downloadChannel)
    manager.createNotificationChannel(updateChannel)
  }

  fun canPostNotifications(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
      PackageManager.PERMISSION_GRANTED
  }

  fun buildDownloadNotification(
    context: Context,
    title: String,
    phase: String,
    progressPercent: Int,
    indeterminate: Boolean,
    cancelIntent: PendingIntent?,
  ): Notification {
    val openIntent =
      PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
          putExtra("open_tab", "queue")
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val builder =
      NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(title)
        .setContentText(phase)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(openIntent)
        .setProgress(100, progressPercent.coerceIn(0, 100), indeterminate)

    if (cancelIntent != null) {
      builder.addAction(
        android.R.drawable.ic_menu_close_clear_cancel,
        context.getString(R.string.action_cancel),
        cancelIntent,
      )
    }
    return builder.build()
  }

  fun showUpdateNotification(
    context: Context,
    title: String,
    message: String,
    canDirectUpdateYtDlp: Boolean,
  ) {
    ensureChannels(context)
    if (!canPostNotifications(context)) return

    val openSettingsIntent =
      PendingIntent.getActivity(
        context,
        10,
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
          putExtra("open_tab", "settings")
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val builder =
      NotificationCompat.Builder(context, CHANNEL_UPDATES)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(title)
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setAutoCancel(true)
        .setContentIntent(openSettingsIntent)

    if (canDirectUpdateYtDlp) {
      val updateActionIntent =
        PendingIntent.getBroadcast(
          context,
          11,
          Intent(context, UpdateActionReceiver::class.java).apply {
            action = UpdateActionReceiver.ACTION_UPDATE_YTDLP
          },
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      builder.addAction(
        android.R.drawable.stat_sys_download,
        context.getString(R.string.update_action_now),
        updateActionIntent,
      )
    }

    runCatching {
      NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_UPDATE, builder.build())
    }
  }

  fun showAppUpdateNotification(
    context: Context,
    version: String,
    downloadUrl: String?,
  ) {
    ensureChannels(context)
    if (!canPostNotifications(context)) return

    val openSettingsIntent =
      PendingIntent.getActivity(
        context,
        20,
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
          putExtra("open_tab", "settings")
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val builder =
      NotificationCompat.Builder(context, CHANNEL_UPDATES)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle("nico-dlp v$version が公開されました")
        .setContentText("新しいバージョンの APK をダウンロードできます")
        .setAutoCancel(true)
        .setContentIntent(openSettingsIntent)

    if (!downloadUrl.isNullOrBlank() && downloadUrl.startsWith("https://")) {
      val downloadIntent =
        PendingIntent.getActivity(
          context,
          21,
          Intent(Intent.ACTION_VIEW, android.net.Uri.parse(downloadUrl)),
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      builder.addAction(
        android.R.drawable.stat_sys_download,
        "APK をダウンロード",
        downloadIntent,
      )
    }

    runCatching {
      NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_APP_UPDATE, builder.build())
    }
  }

  fun cancelUpdateNotification(context: Context) {
    runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_UPDATE) }
  }

  fun cancelAppUpdateNotification(context: Context) {
    runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_APP_UPDATE) }
  }
}
