package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.db.CommandTemplateEntity
import com.example.data.db.DownloadTaskEntity
import com.example.data.model.AppSettings
import com.example.data.model.ComponentId
import com.example.data.model.ComponentInfo
import com.example.data.model.OutputMode
import com.example.data.model.QualityPreset
import com.example.data.model.VideoMetadata
import com.example.ui.viewmodel.FetchUiState

import android.content.Intent
import android.net.Uri
import com.example.data.model.AppUpdateInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadScreen(
  fetchState: FetchUiState,
  settings: AppSettings,
  components: Map<ComponentId, ComponentInfo>,
  appUpdateInfo: AppUpdateInfo,
  templates: List<CommandTemplateEntity>,
  activeTask: DownloadTaskEntity?,
  onUrlChange: (String) -> Unit,
  onFetchClick: () -> Unit,
  onDismissSheet: () -> Unit,
  onEnqueue: (OutputMode, QualityPreset, Boolean, Boolean, CommandTemplateEntity?) -> Unit,
  onUpdateYtDlpNow: () -> Unit,
  onSkipYtDlpUpdate: () -> Unit,
  onSkipAppUpdate: () -> Unit,
  onOpenExternal: (Intent) -> Unit,
  onOpenSettings: () -> Unit,
  onOpenQueue: () -> Unit,
) {
  val clipboard = LocalClipboardManager.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val ytDlp = components[ComponentId.YTDLP]
  val runtimeHasUpdate = components[ComponentId.PYTHON]?.updateAvailable == true
  var showAppUpdateDialog by remember { mutableStateOf(false) }

  val triggerFetch = {
    if (!fetchState.isFetching) {
      keyboardController?.hide()
      onFetchClick()
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    Column(
      modifier =
        Modifier.fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        Spacer(Modifier.height(36.dp))

        // Clean Seal-style display title
        Text(
          text = "nico-dl",
          style =
            MaterialTheme.typography.displaySmall.copy(
              fontWeight = FontWeight.Normal,
              letterSpacing = (-0.5).sp,
            ),
          color = MaterialTheme.colorScheme.onSurface,
        )

        // Minimal OutlinedTextField matching Seal screenshot
        OutlinedTextField(
          value = fetchState.urlInput,
          onValueChange = onUrlChange,
          label = { Text("動画リンク") },
          singleLine = true,
          isError = fetchState.urlError != null,
          supportingText = fetchState.urlError?.let { err -> { Text(err) } },
          keyboardOptions =
            KeyboardOptions(
              keyboardType = KeyboardType.Uri,
              imeAction = ImeAction.Go,
              autoCorrectEnabled = false,
            ),
          keyboardActions =
            KeyboardActions(
              onGo = { triggerFetch() },
              onDone = { triggerFetch() },
            ),
          trailingIcon =
            if (fetchState.urlInput.isNotEmpty()) {
              {
                IconButton(
                  onClick = { onUrlChange("") },
                  modifier = Modifier.testTag("url_clear_button"),
                ) {
                  Icon(Icons.Outlined.Clear, contentDescription = "リンクをクリア")
                }
              }
            } else null,
          shape = RoundedCornerShape(10.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
            ),
          modifier =
            Modifier.fillMaxWidth()
              .onPreviewKeyEvent { event ->
                if (
                  event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Enter || event.key == Key.NumPadEnter)
                ) {
                  triggerFetch()
                  true
                } else {
                  false
                }
              }
              .testTag("url_input_field"),
        )

        // Quiet update pill shown ONLY when an update is actually available
        AnimatedVisibility(
          visible = appUpdateInfo.updateAvailable || ytDlp?.updateAvailable == true || runtimeHasUpdate
        ) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
            shape = RoundedCornerShape(20.dp),
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable {
                  when {
                    appUpdateInfo.updateAvailable -> showAppUpdateDialog = true
                    ytDlp?.updateAvailable == true && !ytDlp.isBusy -> onUpdateYtDlpNow()
                    else -> onOpenSettings()
                  }
                }
                .testTag("update_banner"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                Icons.Outlined.SystemUpdateAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text =
                    when {
                      appUpdateInfo.updateAvailable ->
                        "nico-dl v${appUpdateInfo.latestVersion} に更新"
                      ytDlp?.updateAvailable == true -> "yt-dlp ${ytDlp.latestVersion} に更新"
                      else -> "コンポーネントの更新があります"
                    },
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                  text =
                    when {
                      appUpdateInfo.updateAvailable ->
                        "v${appUpdateInfo.installedVersion} → v${appUpdateInfo.latestVersion}"
                      ytDlp?.updateAvailable == true ->
                        "${ytDlp.installedVersion} → ${ytDlp.latestVersion}"
                      else -> "設定で確認"
                    },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                )
              }
              if (appUpdateInfo.updateAvailable || ytDlp?.updateAvailable == true) {
                TextButton(
                  onClick = {
                    if (appUpdateInfo.updateAvailable) onSkipAppUpdate()
                    else onSkipYtDlpUpdate()
                  },
                  modifier = Modifier.testTag("update_banner_skip_button"),
                ) {
                  Text("後で")
                }
              }
            }
          }
        }

        // Subtle inline progress row shown ONLY while a task is actively running
        AnimatedVisibility(visible = activeTask != null) {
          activeTask?.let { task ->
            Column(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable(onClick = onOpenQueue)
                  .padding(vertical = 8.dp)
                  .testTag("active_task_summary_card"),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = task.title.ifBlank { task.videoId },
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  text = "${task.progressPercent}%",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              LinearProgressIndicator(
                progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
              )
              Text(
                text =
                  buildString {
                    append(task.phaseMessage)
                    if (task.speedText.isNotBlank()) append(" • ${task.speedText}")
                    if (task.etaText.isNotBlank()) append(" • 残 ${task.etaText}")
                  },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        Spacer(Modifier.height(140.dp))
      }
    }

    // Seal-style stacked Paste + Download FABs (bottom-right above bottom NavigationBar)
    Column(
      modifier =
        Modifier.align(Alignment.BottomEnd)
          .padding(end = 20.dp, bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      horizontalAlignment = Alignment.End,
    ) {
      FloatingActionButton(
        onClick = {
          val clip = clipboard.getText()?.text.orEmpty()
          if (clip.isNotBlank()) onUrlChange(clip)
        },
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
        modifier = Modifier.testTag("url_paste_button"),
      ) {
        Icon(Icons.Outlined.ContentPaste, contentDescription = "クリップボードから貼り付け")
      }

      FloatingActionButton(
        onClick = { triggerFetch() },
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
        modifier = Modifier.testTag("fetch_info_button"),
      ) {
        if (fetchState.isFetching) {
          CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.2.dp,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        } else {
          Icon(Icons.Outlined.Download, contentDescription = "情報を取得してダウンロード")
        }
      }
    }
  }

  // Seal-style Download Options Bottom Sheet
  if (fetchState.showOptionsSheet) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = onDismissSheet,
      sheetState = sheetState,
    ) {
      DownloadOptionsSheetContent(
        metadata = fetchState.metadata,
        settings = settings,
        templates = templates,
        onConfirm = onEnqueue,
        onDismiss = onDismissSheet,
      )
    }
  }

  if (showAppUpdateDialog) {
    AppUpdateDialog(
      info = appUpdateInfo,
      onDismiss = { showAppUpdateDialog = false },
      onOpenUrl = { url -> onOpenExternal(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
      onSkipVersion = onSkipAppUpdate,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadOptionsSheetContent(
  metadata: VideoMetadata?,
  settings: AppSettings,
  templates: List<CommandTemplateEntity>,
  onConfirm: (OutputMode, QualityPreset, Boolean, Boolean, CommandTemplateEntity?) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedMode by remember { mutableStateOf(settings.defaultOutputMode) }
  var selectedQuality by remember { mutableStateOf(settings.defaultQuality) }
  var useAria2c by remember { mutableStateOf(settings.useAria2c) }
  var saveJson by remember { mutableStateOf(settings.saveCommentsJson) }
  var selectedTemplate by remember { mutableStateOf<CommandTemplateEntity?>(null) }

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp)
        .padding(bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Text("ダウンロード設定", style = MaterialTheme.typography.titleLarge)

    if (metadata != null) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (metadata.thumbnailUrl.isNotBlank()) {
          AsyncImage(
            model = metadata.thumbnailUrl,
            contentDescription = "${metadata.title} のサムネイル",
            contentScale = ContentScale.Crop,
            modifier =
              Modifier.size(width = 104.dp, height = 58.dp).clip(RoundedCornerShape(10.dp)),
          )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text(
            metadata.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            buildString {
              append(metadata.videoId)
              if (metadata.durationSec > 0) append(" • ${formatDuration(metadata.durationSec)}")
              if (metadata.commentCount != null) append(" • ${metadata.commentCount}件")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutputMode.entries.forEach { mode ->
        FilterChip(
          selected = selectedMode == mode,
          onClick = { selectedMode = mode },
          leadingIcon = {
            Icon(
              if (mode == OutputMode.WITH_COMMENTS) Icons.Rounded.Comment else Icons.Rounded.Videocam,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          },
          label = { Text(mode.label) },
          modifier = Modifier.testTag("sheet_mode_${mode.name.lowercase()}"),
        )
      }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      QualityPreset.entries.forEach { preset ->
        FilterChip(
          selected = selectedQuality == preset,
          onClick = { selectedQuality = preset },
          label = { Text(preset.label) },
          modifier = Modifier.testTag("sheet_quality_${preset.name.lowercase()}"),
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("aria2c を使用", style = MaterialTheme.typography.bodyLarge)
        Text(
          "非対応時は標準ダウンローダへ自動切替",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Switch(checked = useAria2c, onCheckedChange = { useAria2c = it })
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("コメント JSON も保存", style = MaterialTheme.typography.bodyLarge)
        Text(
          "別保存するとアプリ内で60fps再生できます",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Switch(checked = saveJson, onCheckedChange = { saveJson = it })
    }

    if (templates.isNotEmpty()) {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = selectedTemplate == null,
          onClick = { selectedTemplate = null },
          label = { Text("標準") },
        )
        templates.forEach { tmpl ->
          FilterChip(
            selected = selectedTemplate?.id == tmpl.id,
            onClick = { selectedTemplate = tmpl },
            label = { Text(tmpl.name) },
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(48.dp)) {
        Text("閉じる")
      }
      Button(
        onClick = { onConfirm(selectedMode, selectedQuality, useAria2c, saveJson, selectedTemplate) },
        modifier = Modifier.weight(1.4f).height(48.dp).testTag("sheet_enqueue_button"),
      ) {
        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text("ダウンロード")
      }
    }
  }
}

fun formatDuration(seconds: Long): String {
  val h = seconds / 3600
  val m = (seconds % 3600) / 60
  val s = seconds % 60
  return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
