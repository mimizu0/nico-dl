package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.DownloadTaskEntity
import com.example.data.model.TaskStatus

@Composable
fun QueueScreen(
  tasks: List<DownloadTaskEntity>,
  onCancel: (Long) -> Unit,
  onRetry: (DownloadTaskEntity) -> Unit,
  onRemove: (DownloadTaskEntity) -> Unit,
  onClearFinished: () -> Unit,
  onCopiedMessage: (String) -> Unit,
) {
  val hasFinished = tasks.any { it.status.isTerminal }

  Column(
    modifier = Modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp).fillMaxSize()) {
      Spacer(Modifier.height(28.dp))
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          "キュー",
          style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Normal),
        )
        if (hasFinished) {
          IconButton(
            onClick = onClearFinished,
            modifier = Modifier.testTag("queue_clear_finished_button"),
          ) {
            Icon(Icons.Outlined.DeleteSweep, contentDescription = "終了済みを整理")
          }
        }
      }

      if (tasks.isEmpty()) {
        Column(
          modifier = Modifier.fillMaxSize().padding(32.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            Icons.Outlined.HourglassEmpty,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(48.dp),
          )
          Spacer(Modifier.height(12.dp))
          Text(
            "キューは空です",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
          items(tasks, key = { it.id }) { task ->
            QueueTaskRow(
              task = task,
              onCancel = { onCancel(task.id) },
              onRetry = { onRetry(task) },
              onRemove = { onRemove(task) },
              onCopiedMessage = onCopiedMessage,
            )
            HorizontalDivider(
              modifier = Modifier.padding(horizontal = 24.dp),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun QueueTaskRow(
  task: DownloadTaskEntity,
  onCancel: () -> Unit,
  onRetry: () -> Unit,
  onRemove: () -> Unit,
  onCopiedMessage: (String) -> Unit,
) {
  var logExpanded by remember { mutableStateOf(false) }
  val clipboard = LocalClipboardManager.current

  val statusColor =
    when (task.status) {
      TaskStatus.COMPLETED -> MaterialTheme.colorScheme.primary
      TaskStatus.FAILED -> MaterialTheme.colorScheme.error
      TaskStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
      else -> MaterialTheme.colorScheme.tertiary
    }

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .padding(start = 24.dp, end = 12.dp, top = 14.dp, bottom = 10.dp)
        .testTag("queue_task_card_${task.id}"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector =
          when (task.status) {
            TaskStatus.COMPLETED -> Icons.Rounded.CheckCircle
            TaskStatus.FAILED -> Icons.Rounded.ErrorOutline
            TaskStatus.CANCELLED -> Icons.Rounded.Cancel
            else -> Icons.Outlined.HourglassEmpty
          },
        contentDescription = task.status.label,
        tint = statusColor,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = task.title.ifBlank { task.videoId },
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = "${task.progressPercent}%",
        style = MaterialTheme.typography.labelMedium,
        color = statusColor,
        modifier = Modifier.padding(end = 12.dp),
      )
    }

    if (!task.status.isTerminal) {
      LinearProgressIndicator(
        progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
      )
    }

    Text(
      text =
        buildString {
          append("${task.outputMode.shortLabel} • ${task.phaseMessage}")
          if (task.speedText.isNotBlank()) append(" • ${task.speedText}")
          if (task.etaText.isNotBlank()) append(" • 残 ${task.etaText}")
        },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(end = 12.dp),
    )

    task.errorMessage?.let { err ->
      Text(
        text = err,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(end = 12.dp),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      TextButton(
        onClick = { logExpanded = !logExpanded },
        modifier = Modifier.testTag("queue_log_toggle_${task.id}"),
      ) {
        Icon(
          if (logExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(4.dp))
        Text(if (logExpanded) "ログを閉じる" else "ログ")
      }

      Row {
        if (!task.status.isTerminal) {
          IconButton(onClick = onCancel, modifier = Modifier.testTag("queue_cancel_${task.id}")) {
            Icon(Icons.Rounded.Cancel, contentDescription = "キャンセル")
          }
        } else {
          if (task.status == TaskStatus.FAILED || task.status == TaskStatus.CANCELLED) {
            IconButton(onClick = onRetry, modifier = Modifier.testTag("queue_retry_${task.id}")) {
              Icon(Icons.Rounded.Refresh, contentDescription = "再試行")
            }
          }
          IconButton(onClick = onRemove, modifier = Modifier.testTag("queue_remove_${task.id}")) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "削除")
          }
        }
      }
    }

    AnimatedVisibility(visible = logExpanded) {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
      ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("ログ", style = MaterialTheme.typography.labelSmall)
            IconButton(
              onClick = {
                val full =
                  if (task.logTail.isNotBlank()) task.logTail
                  else task.errorMessage ?: task.phaseMessage
                clipboard.setText(AnnotatedString(full))
                onCopiedMessage("ログをコピーしました")
              }
            ) {
              Icon(Icons.Outlined.ContentCopy, contentDescription = "コピー", modifier = Modifier.size(18.dp))
            }
          }
          Text(
            text = task.logTail.ifBlank { "ログはまだありません" },
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.labelSmall,
          )
        }
      }
    }
  }
}
