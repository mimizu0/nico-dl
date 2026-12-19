package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.db.DownloadTaskEntity
import com.example.data.model.OutputMode
import com.example.ui.player.PlayerRequest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HistoryFilter(val label: String) {
  ALL("すべて"),
  WITH_COMMENTS("コメ付き"),
  WITHOUT_COMMENTS("非コメ付き"),
}

@Composable
fun HistoryScreen(
  completedTasks: List<DownloadTaskEntity>,
  onOpenPlayer: (PlayerRequest) -> Unit,
  onOpenExternal: (Intent) -> Unit,
  onDelete: (DownloadTaskEntity, deleteFiles: Boolean) -> Unit,
) {
  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf(HistoryFilter.ALL) }
  var deleteTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
  var pendingVideoPick by remember { mutableStateOf<Pair<Uri, String>?>(null) }

  val jsonPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { jsonUri ->
      val videoPair = pendingVideoPick ?: return@rememberLauncherForActivityResult
      pendingVideoPick = null
      if (jsonUri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            jsonUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
      }
      onOpenPlayer(
        PlayerRequest(
          videoUri = videoPair.first.toString(),
          commentsJsonUri = jsonUri?.toString(),
          title = videoPair.second,
          isBurnedInVideo = false,
        )
      )
    }

  val videoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { videoUri ->
      if (videoUri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            videoUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        val name = queryDisplayName(context, videoUri) ?: "ローカル動画"
        pendingVideoPick = videoUri to name
      }
    }

  val filtered by
    remember(completedTasks, searchQuery, selectedFilter) {
      derivedStateOf {
        val q = searchQuery.trim().lowercase()
        completedTasks.filter { task ->
          val modeMatch =
            when (selectedFilter) {
              HistoryFilter.ALL -> true
              HistoryFilter.WITH_COMMENTS -> task.outputMode == OutputMode.WITH_COMMENTS
              HistoryFilter.WITHOUT_COMMENTS -> task.outputMode == OutputMode.WITHOUT_COMMENTS
            }
          val queryMatch =
            q.isEmpty() ||
              task.title.lowercase().contains(q) ||
              task.videoId.lowercase().contains(q) ||
              task.outputFileName.lowercase().contains(q)
          modeMatch && queryMatch
        }
      }
    }

  Column(
    modifier = Modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp).fillMaxSize()) {
      Spacer(Modifier.height(28.dp))
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "保存済み",
          style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Normal),
        )
        IconButton(
          onClick = { videoPickerLauncher.launch(arrayOf("video/*")) },
          modifier = Modifier.testTag("history_open_local_button"),
        ) {
          Icon(
            Icons.Outlined.FileOpen,
            contentDescription = "端末の動画とコメントJSONを開いて再生",
          )
        }
      }

      Column(modifier = Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("検索") },
          leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = { searchQuery = "" }) {
                Icon(Icons.Outlined.Clear, contentDescription = "検索をクリア")
              }
            }
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth().testTag("history_search_field"),
        )

        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          HistoryFilter.entries.forEach { f ->
            FilterChip(
              selected = selectedFilter == f,
              onClick = { selectedFilter = f },
              label = { Text(f.label) },
              modifier = Modifier.testTag("history_filter_${f.name.lowercase()}"),
            )
          }
        }
      }

      if (filtered.isEmpty()) {
        Column(
          modifier = Modifier.fillMaxSize().padding(32.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            Icons.Outlined.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(48.dp),
          )
          Spacer(Modifier.height(12.dp))
          Text(
            "保存済みの動画はありません",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(Modifier.height(8.dp))
          TextButton(onClick = { videoPickerLauncher.launch(arrayOf("video/*")) }) {
            Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text("端末の動画とコメントJSONを開く")
          }
        }
      } else {
        LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
          items(filtered, key = { it.id }) { task ->
            HistoryFlatRow(
              task = task,
              onPlayInApp = {
                val uriStr = task.outputContentUri ?: return@HistoryFlatRow
                onOpenPlayer(
                  PlayerRequest(
                    videoUri = uriStr,
                    commentsJsonUri = task.commentsJsonUri,
                    title = task.title.ifBlank { task.videoId },
                    uploader = task.uploader,
                    durationMs = task.durationSec * 1000L,
                    isBurnedInVideo = task.outputMode == OutputMode.WITH_COMMENTS,
                    commentCountHint = task.commentCount,
                    outputTaskId = task.id,
                  )
                )
              },
              onOpenExternal = {
                val uriStr = task.outputContentUri ?: return@HistoryFlatRow
                val intent =
                  Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(uriStr), "video/mp4")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                  }
                onOpenExternal(intent)
              },
              onShare = {
                val uriStr = task.outputContentUri ?: return@HistoryFlatRow
                val intent =
                  Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, Uri.parse(uriStr))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                  }
                onOpenExternal(Intent.createChooser(intent, "動画を共有"))
              },
              onDeleteClick = { deleteTarget = task },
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

  pendingVideoPick?.let { (videoUri, videoTitle) ->
    AlertDialog(
      onDismissRequest = { pendingVideoPick = null },
      title = { Text("コメント JSON の合成") },
      text = {
        Text("「$videoTitle」に別保存の .comments.json を重ねて60fps再生しますか？")
      },
      dismissButton = {
        TextButton(
          onClick = {
            pendingVideoPick = null
            onOpenPlayer(
              PlayerRequest(
                videoUri = videoUri.toString(),
                title = videoTitle,
                isBurnedInVideo = false,
              )
            )
          }
        ) {
          Text("そのまま再生")
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            jsonPickerLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
          }
        ) {
          Text("JSONを選択")
        }
      },
    )
  }

  deleteTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { deleteTarget = null },
      title = { Text("削除の確認") },
      text = {
        Text("「${target.title}」を削除します。Download/nico-dl/ 内の実ファイルも削除しますか？")
      },
      dismissButton = {
        TextButton(
          onClick = {
            onDelete(target, false)
            deleteTarget = null
          }
        ) {
          Text("履歴のみ")
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onDelete(target, true)
            deleteTarget = null
          }
        ) {
          Text("ファイルごと削除", color = MaterialTheme.colorScheme.error)
        }
      },
    )
  }
}

@Composable
private fun HistoryFlatRow(
  task: DownloadTaskEntity,
  onPlayInApp: () -> Unit,
  onOpenExternal: () -> Unit,
  onShare: () -> Unit,
  onDeleteClick: () -> Unit,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val dateStr =
    remember(task.updatedAtMs) {
      SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date(task.updatedAtMs))
    }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onPlayInApp)
        .padding(start = 24.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)
        .testTag("history_card_${task.id}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      modifier = Modifier.size(width = 88.dp, height = 50.dp).clip(RoundedCornerShape(8.dp)),
      contentAlignment = Alignment.Center,
    ) {
      if (task.thumbnailUrl.isNotBlank()) {
        AsyncImage(
          model = task.thumbnailUrl,
          contentDescription = "${task.title} のサムネイル",
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(24.dp),
          )
        }
      } else {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
          modifier = Modifier.fillMaxSize(),
        ) {
          Icon(
            if (task.outputMode == OutputMode.WITH_COMMENTS) Icons.Rounded.Comment
            else Icons.Rounded.Videocam,
            contentDescription = null,
            modifier = Modifier.padding(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = task.title.ifBlank { task.videoId },
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Normal),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text =
          buildString {
            append(task.outputMode.shortLabel)
            if (task.commentsJsonUri != null) append(" • 60fps可")
            if (task.outputSizeBytes > 0) append(" • ${formatBytes(task.outputSizeBytes)}")
            append(" • $dateStr")
          },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Box {
      IconButton(
        onClick = { menuExpanded = true },
        modifier = Modifier.testTag("history_menu_${task.id}"),
      ) {
        Icon(Icons.Outlined.MoreVert, contentDescription = "操作メニュー")
      }
      DropdownMenu(
        expanded = menuExpanded,
        onDismissRequest = { menuExpanded = false },
      ) {
        DropdownMenuItem(
          text = { Text("外部アプリで開く") },
          leadingIcon = { Icon(Icons.Outlined.OpenInNew, contentDescription = null) },
          onClick = {
            menuExpanded = false
            onOpenExternal()
          },
        )
        DropdownMenuItem(
          text = { Text("共有") },
          leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
          onClick = {
            menuExpanded = false
            onShare()
          },
        )
        DropdownMenuItem(
          text = { Text("削除", color = MaterialTheme.colorScheme.error) },
          leadingIcon = {
            Icon(
              Icons.Outlined.DeleteOutline,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
            )
          },
          onClick = {
            menuExpanded = false
            onDeleteClick()
          },
        )
      }
    }
  }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? {
  return runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
      if (c.moveToFirst()) c.getString(0) else null
    }
  }.getOrNull()
}

private fun formatBytes(bytes: Long): String {
  if (bytes < 1024L) return "${bytes}B"
  val kb = bytes / 1024.0
  if (kb < 1024.0) return "%.1fKB".format(kb)
  val mb = kb / 1024.0
  if (mb < 1024.0) return "%.1fMB".format(mb)
  return "%.2fGB".format(mb / 1024.0)
}
