package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.UpdateChannel
import com.example.ui.viewmodel.SetupUiState

@Composable
fun SetupScreen(
  setupState: SetupUiState,
  setupLog: String,
  initialChannel: UpdateChannel,
  onStartSetup: (installLatestYtDlp: Boolean, channel: UpdateChannel) -> Unit,
) {
  var selectedChannel by remember { mutableStateOf(initialChannel) }
  var notificationGranted by remember { mutableStateOf(Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) }
  val notificationLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      notificationGranted = granted
    }

  Scaffold { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        Spacer(Modifier.height(48.dp))

        Text(
          text = "nico-dl",
          style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Normal),
        )
        Text(
          text = "軽量化のため本体には Python・yt-dlp のみを同梱しています。FFmpeg / aria2c は導入後に「設定 → 全般」からプラグイン APK として追加できます。",
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("更新チャネル", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UpdateChannel.entries.forEach { ch ->
              FilterChip(
                selected = selectedChannel == ch,
                onClick = { selectedChannel = ch },
                label = { Text(ch.label) },
                enabled = !setupState.isRunning,
                modifier = Modifier.testTag("setup_channel_${ch.name.lowercase()}"),
              )
            }
          }
          Text(
            text = selectedChannel.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) {
          OutlinedButton(
            onClick = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("setup_notification_button"),
          ) {
            Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("更新・進捗通知を許可する")
          }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text("通知権限が有効です", style = MaterialTheme.typography.bodySmall)
          }
        }

        AnimatedVisibility(visible = setupState.isRunning || setupState.progress > 0f) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearProgressIndicator(
              progress = { setupState.progress.coerceIn(0f, 1f) },
              modifier = Modifier.fillMaxWidth(),
            )
            Text(setupState.stepMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
          }
        }

        setupState.errorMessage?.let { err ->
          Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
          }
        }

        if (setupLog.isNotBlank()) {
          Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
              setupLog.lines().takeLast(5).joinToString("\n"),
              fontFamily = FontFamily.Monospace,
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(10.dp),
            )
          }
        }

        Spacer(Modifier.height(12.dp))

        Button(
          onClick = { onStartSetup(true, selectedChannel) },
          enabled = !setupState.isRunning,
          modifier = Modifier.fillMaxWidth().height(50.dp).testTag("setup_start_online_button"),
        ) {
          Text(if (setupState.isRunning) "セットアップ中…" else "最新版を導入して開始")
        }
        OutlinedButton(
          onClick = { onStartSetup(false, selectedChannel) },
          enabled = !setupState.isRunning,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("setup_start_offline_button"),
        ) {
          Text("同梱版で今すぐ開始")
        }
      }
    }
  }
}
