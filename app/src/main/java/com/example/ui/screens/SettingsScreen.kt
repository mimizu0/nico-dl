package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MovieFilter
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.comments.NiconiCommentRenderer
import com.example.data.db.CommandTemplateEntity
import com.example.data.model.AppSettings
import com.example.data.model.AppUpdateInfo
import com.example.data.model.AvailablePluginOption
import com.example.data.model.CommentRenderConfig
import com.example.data.model.ComponentId
import com.example.data.model.ComponentInfo
import com.example.data.model.CookieType
import com.example.data.model.FilenameTemplate
import com.example.data.model.OutputMode
import com.example.data.model.QualityPreset
import com.example.data.model.ThemeMode
import com.example.data.model.UpdateBehavior
import com.example.data.model.UpdateChannel
import com.example.data.model.UpdateFrequency
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SettingsPage(val title: String) {
  GENERAL("全般"),
  FORMAT("保存と形式"),
  COMMENTS("コメント描画"),
  NETWORK("ネットワークと認証"),
  COMMANDS("カスタムコマンド"),
  DISPLAY("表示"),
}

@Composable
fun SettingsScreen(
  settings: AppSettings,
  components: Map<ComponentId, ComponentInfo>,
  appUpdateInfo: AppUpdateInfo,
  availablePlugins: Map<ComponentId, List<AvailablePluginOption>>,
  isCheckingUpdates: Boolean,
  certifiVersion: String,
  templates: List<CommandTemplateEntity>,
  onCheckUpdates: () -> Unit,
  onUpdateYtDlp: () -> Unit,
  onUpdateCertifi: () -> Unit,
  onSkipAppUpdate: () -> Unit,
  onSetAppUpdateRepo: (String) -> Unit,
  onRefreshPlugins: () -> Unit,
  onSelectPlugin: (ComponentId, String) -> Unit,
  onSetThemeMode: (ThemeMode) -> Unit,
  onSetDynamicColor: (Boolean) -> Unit,
  onSetDefaultOutputMode: (OutputMode) -> Unit,
  onSetDefaultQuality: (QualityPreset) -> Unit,
  onSetSaveCommentsJson: (Boolean) -> Unit,
  onSetFilenameTemplate: (FilenameTemplate) -> Unit,
  onSetAria2c: (Boolean, Int, Int) -> Unit,
  onSetUpdateChannel: (UpdateChannel) -> Unit,
  onSetUpdateFrequency: (UpdateFrequency) -> Unit,
  onSetCheckOnLaunch: (Boolean) -> Unit,
  onSetWifiOnlyCheck: (Boolean) -> Unit,
  onSetUpdateBehavior: (UpdateBehavior) -> Unit,
  onSetAllowCustomUrls: (Boolean) -> Unit,
  onSetCommentRenderConfig: (CommentRenderConfig) -> Unit,
  onSaveUserSession: (String) -> Unit,
  onSaveNetscape: (String, CookieType) -> Unit,
  onSetCookieEnabled: (Boolean) -> Unit,
  onClearCookies: () -> Unit,
  onSaveTemplate: (String, String, Long) -> Unit,
  onDeleteTemplate: (Long) -> Unit,
  onOpenExternal: (Intent) -> Unit,
) {
  var activePage by remember { mutableStateOf<SettingsPage?>(null) }
  var showUpdateConfigDialog by remember { mutableStateOf(false) }
  var showAppUpdateDialog by remember { mutableStateOf(false) }
  var showAppRepoDialog by remember { mutableStateOf(false) }
  var showCookieDialog by remember { mutableStateOf(false) }
  var showWebViewLogin by remember { mutableStateOf(false) }
  var editingTemplate by remember { mutableStateOf<CommandTemplateEntity?>(null) }
  var showNewTemplateDialog by remember { mutableStateOf(false) }
  var pluginPickerFor by remember { mutableStateOf<ComponentId?>(null) }
  var showQualityDialog by remember { mutableStateOf(false) }
  var showOutputModeDialog by remember { mutableStateOf(false) }
  var showFilenameDialog by remember { mutableStateOf(false) }
  var showThemeDialog by remember { mutableStateOf(false) }

  BackHandler(enabled = activePage != null) { activePage = null }

  val ytDlp = components[ComponentId.YTDLP]
  val hasAnyUpdate = appUpdateInfo.updateAvailable || components.values.any { it.updateAvailable }

  Column(
    modifier = Modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp).fillMaxSize()) {
      if (activePage == null) {
        // Top-level Seal-style flat settings list
        Column(
          modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        ) {
          Spacer(Modifier.height(28.dp))
          Text(
            text = "設定",
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Normal),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
          )

          if (hasAnyUpdate) {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
              shape = RoundedCornerShape(24.dp),
              modifier =
                Modifier.fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 8.dp)
                  .clip(RoundedCornerShape(24.dp))
                  .clickable { activePage = SettingsPage.GENERAL }
                  .testTag("settings_update_banner"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
              ) {
                Icon(
                  Icons.Outlined.SystemUpdateAlt,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Column {
                  Text(
                    when {
                      appUpdateInfo.updateAvailable -> "nico-dl の更新"
                      else -> "コンポーネントの更新"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                  )
                  Text(
                    when {
                      appUpdateInfo.updateAvailable ->
                        "v${appUpdateInfo.installedVersion} → v${appUpdateInfo.latestVersion} が利用可能です"
                      ytDlp?.updateAvailable == true ->
                        "yt-dlp ${ytDlp.latestVersion} が利用可能です"
                      else -> "新しいランタイム版が公開されています"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                  )
                }
              }
            }
          }

          Spacer(Modifier.height(4.dp))

          SettingsCategoryRow(
            icon = Icons.Rounded.Settings,
            title = "全般",
            subtitle = "yt-dlp のバージョン、更新確認、コンポーネント",
            onClick = { activePage = SettingsPage.GENERAL },
            testTag = "settings_cat_general",
          )
          SettingsCategoryRow(
            icon = Icons.Rounded.VideoFile,
            title = "保存と形式",
            subtitle = "Download/nico-dl、画質、コメント JSON",
            onClick = { activePage = SettingsPage.FORMAT },
            testTag = "settings_cat_format",
          )
          SettingsCategoryRow(
            icon = Icons.Rounded.Comment,
            title = "コメント描画",
            subtitle = "公式互換 683×384、透過度、サイズ倍率",
            onClick = { activePage = SettingsPage.COMMENTS },
            testTag = "settings_cat_comments",
          )
          SettingsCategoryRow(
            icon = Icons.Rounded.Wifi,
            title = "ネットワークと認証",
            subtitle = "aria2c、Cookie、外部サイト許可",
            onClick = { activePage = SettingsPage.NETWORK },
            testTag = "settings_cat_network",
          )
          SettingsCategoryRow(
            icon = Icons.Rounded.Terminal,
            title = "カスタムコマンド",
            subtitle = "テンプレートを使用して yt-dlp の引数指定",
            onClick = { activePage = SettingsPage.COMMANDS },
            testTag = "settings_cat_commands",
          )
          SettingsCategoryRow(
            icon = Icons.Rounded.Palette,
            title = "表示",
            subtitle = "テーマ、ダークモード、ダイナミックカラー",
            onClick = { activePage = SettingsPage.DISPLAY },
            testTag = "settings_cat_display",
          )
        }
      } else {
        // Sub-page with back arrow and large Seal-style title
        val page = activePage!!
        Column(modifier = Modifier.fillMaxSize()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = { activePage = null },
              modifier = Modifier.testTag("settings_sub_back"),
            ) {
              Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "戻る")
            }
          }

          Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp),
          ) {
            Text(
              text = page.title,
              style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Normal),
              modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp),
            )

            when (page) {
              SettingsPage.GENERAL -> {
                val lastCheckText =
                  remember(settings.lastUpdateCheckEpochMs) {
                    if (settings.lastUpdateCheckEpochMs <= 0L) "未確認"
                    else
                      SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN)
                        .format(Date(settings.lastUpdateCheckEpochMs))
                  }

                // Signature Seal row: "yt-dlp を更新 | ⚙"
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clickable(enabled = ytDlp?.isBusy != true) { onUpdateYtDlp() }
                      .padding(start = 24.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)
                      .testTag("component_update_ytdlp"),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                  )
                  Spacer(Modifier.width(20.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = if (ytDlp?.isBusy == true) "yt-dlp を更新中…" else "yt-dlp を更新",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal, fontSize = 18.sp),
                    )
                    Text(
                      text =
                        buildString {
                          append(ytDlp?.installedVersion ?: "未確認")
                          if (ytDlp?.updateAvailable == true && ytDlp.latestVersion != null) {
                            append(" → ${ytDlp.latestVersion}")
                          }
                        },
                      style = MaterialTheme.typography.bodySmall,
                      color =
                        if (ytDlp?.updateAvailable == true) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  if (ytDlp?.isBusy == true) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                  } else {
                    Box(
                      modifier =
                        Modifier.width(1.dp)
                          .height(28.dp)
                          .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    IconButton(
                      onClick = { showUpdateConfigDialog = true },
                      modifier = Modifier.testTag("settings_update_gear_button"),
                    ) {
                      Icon(
                        Icons.Outlined.Settings,
                        contentDescription = "更新チャネルと頻度",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }

                FlatActionRow(
                  icon = Icons.Outlined.SystemUpdateAlt,
                  title = "nico-dl アプリ",
                  subtitle =
                    buildString {
                      append("v${appUpdateInfo.installedVersion}")
                      when {
                        appUpdateInfo.updateAvailable && appUpdateInfo.latestVersion != null ->
                          append(" → v${appUpdateInfo.latestVersion}（更新あり）")
                        appUpdateInfo.repo.isNotBlank() ->
                          append(" • ${appUpdateInfo.repo}")
                        else -> append(" • 更新元リポジトリ未設定")
                      }
                      if (appUpdateInfo.lastError != null && !appUpdateInfo.updateAvailable) {
                        append("\n${appUpdateInfo.lastError}")
                      }
                    },
                  onClick = {
                    if (appUpdateInfo.updateAvailable) showAppUpdateDialog = true
                    else if (appUpdateInfo.repo.isBlank()) showAppRepoDialog = true
                    else onCheckUpdates()
                  },
                  trailing = {
                    IconButton(
                      onClick = { showAppRepoDialog = true },
                      modifier = Modifier.testTag("settings_app_repo_gear_button"),
                    ) {
                      Icon(
                        Icons.Outlined.Settings,
                        contentDescription = "アプリ更新元リポジトリ設定",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  },
                  testTag = "settings_app_update_row",
                )

                FlatActionRow(
                  icon = Icons.Outlined.Refresh,
                  title = "すべて更新確認",
                  subtitle = "最終確認: $lastCheckText",
                  onClick = onCheckUpdates,
                  trailing =
                    if (isCheckingUpdates) {
                      { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
                    } else null,
                  testTag = "settings_check_updates_button",
                )

                FlatSwitchRow(
                  icon = Icons.Outlined.SystemUpdateAlt,
                  title = "アプリ起動時に更新確認",
                  subtitle = "前回確認から1時間以上経過時",
                  checked = settings.checkUpdateOnLaunch,
                  onCheckedChange = onSetCheckOnLaunch,
                )

                FlatSwitchRow(
                  icon = Icons.Outlined.Wifi,
                  title = "Wi-Fi 接続時のみ確認",
                  subtitle = "定期チェックの通信量を節約",
                  checked = settings.wifiOnlyUpdateCheck,
                  onCheckedChange = onSetWifiOnlyCheck,
                )

                SettingsSubHeader("コンポーネント（Android 10+ 差替対応）")

                listOf(
                  ComponentId.PYTHON to Icons.Outlined.Code,
                  ComponentId.FFMPEG to Icons.Outlined.MovieFilter,
                  ComponentId.ARIA2C to Icons.Outlined.Bolt,
                ).forEach { (id, ic) ->
                  val info = components[id] ?: ComponentInfo(id)
                  FlatActionRow(
                    icon = ic,
                    title = info.id.displayName,
                    subtitle = "${info.source.label} • ${info.installedVersion}",
                    onClick = { pluginPickerFor = id },
                    trailing =
                      info.updateUrl?.let { url ->
                        {
                          IconButton(
                            onClick = {
                              onOpenExternal(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                          ) {
                            Icon(Icons.Outlined.OpenInBrowser, contentDescription = "リリースを開く")
                          }
                        }
                      },
                  )
                }

                FlatActionRow(
                  icon = Icons.Outlined.Security,
                  title = "CA 証明書（certifi）",
                  subtitle = certifiVersion,
                  onClick = onUpdateCertifi,
                )
                FlatActionRow(
                  icon = Icons.Outlined.Refresh,
                  title = "プラグインを再スキャン",
                  subtitle = "導入済みのネイティブプラグイン APK を再検出",
                  onClick = onRefreshPlugins,
                )
              }

              SettingsPage.FORMAT -> {
                FlatActionRow(
                  icon = Icons.Outlined.Folder,
                  title = "保存先フォルダ",
                  subtitle = "Download/nico-dl/",
                  onClick = null,
                )
                FlatActionRow(
                  icon = Icons.Outlined.Comment,
                  title = "既定の出力モード",
                  subtitle = settings.defaultOutputMode.label,
                  onClick = { showOutputModeDialog = true },
                )
                FlatActionRow(
                  icon = Icons.Outlined.VideoFile,
                  title = "既定の画質",
                  subtitle = settings.defaultQuality.label,
                  onClick = { showQualityDialog = true },
                )
                FlatActionRow(
                  icon = Icons.Outlined.Edit,
                  title = "ファイル名テンプレート",
                  subtitle = settings.filenameTemplate.label,
                  onClick = { showFilenameDialog = true },
                )
                FlatSwitchRow(
                  icon = Icons.Outlined.Code,
                  title = "コメント JSON を保存",
                  subtitle = ".comments.json を同じフォルダに保存",
                  checked = settings.saveCommentsJson,
                  onCheckedChange = onSetSaveCommentsJson,
                )
              }

              SettingsPage.COMMENTS -> {
                InlineCommentRenderEditor(
                  initial = settings.commentRenderConfig,
                  onChange = onSetCommentRenderConfig,
                )
              }

              SettingsPage.NETWORK -> {
                FlatSwitchRow(
                  icon = Icons.Outlined.Bolt,
                  title = "aria2c 並列ダウンロード",
                  subtitle = "HLS 非対応時は標準ダウンローダへ自動切替",
                  checked = settings.useAria2c,
                  onCheckedChange = { onSetAria2c(it, settings.aria2cConnections, settings.aria2cSplit) },
                )
                if (settings.useAria2c) {
                  Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                    Aria2cSlider(
                      label = "同時接続数 (-x)",
                      value = settings.aria2cConnections,
                      valueRange = 1f..16f,
                      onCommit = { onSetAria2c(true, it, settings.aria2cSplit) },
                    )
                    Aria2cSlider(
                      label = "分割数 (-s)",
                      value = settings.aria2cSplit,
                      valueRange = 1f..16f,
                      onCommit = { onSetAria2c(true, settings.aria2cConnections, it) },
                    )
                  }
                }

                SettingsSubHeader("Cookie / 認証")
                FlatActionRow(
                  icon = Icons.Outlined.Cookie,
                  title = if (settings.cookieType == CookieType.NONE) "Cookie を設定" else "Cookie を更新",
                  subtitle =
                    if (settings.cookieType == CookieType.NONE) "ゲスト取得（約2,500件まで）"
                    else "${settings.cookieType.label}（暗号化保存）",
                  onClick = { showCookieDialog = true },
                  testTag = "settings_cookie_edit_button",
                )
                if (settings.cookieType != CookieType.NONE) {
                  FlatSwitchRow(
                    icon = Icons.Outlined.Security,
                    title = "ダウンロード時に Cookie を使用",
                    subtitle = "全件コメント・会員限定動画で利用",
                    checked = settings.cookieEnabled,
                    onCheckedChange = onSetCookieEnabled,
                  )
                  FlatActionRow(
                    icon = Icons.Outlined.DeleteOutline,
                    title = "Cookie を削除",
                    subtitle = "ゲストモードに戻す",
                    onClick = onClearCookies,
                    testTag = "settings_cookie_clear_button",
                  )
                }

                SettingsSubHeader("詳細")
                FlatSwitchRow(
                  icon = Icons.Outlined.Language,
                  title = "他サイトの HTTPS URL を許可",
                  subtitle = "ニコニコ動画以外の yt-dlp 対応サイトでも利用",
                  checked = settings.allowCustomUrls,
                  onCheckedChange = onSetAllowCustomUrls,
                )
              }

              SettingsPage.COMMANDS -> {
                if (templates.isEmpty()) {
                  Text(
                    "保存されたテンプレートはありません",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                  )
                } else {
                  templates.forEach { tmpl ->
                    FlatActionRow(
                      icon = Icons.Outlined.Terminal,
                      title = tmpl.name,
                      subtitle = tmpl.args.ifBlank { "（引数なし）" },
                      onClick = { editingTemplate = tmpl },
                      trailing = {
                        IconButton(onClick = { onDeleteTemplate(tmpl.id) }) {
                          Icon(Icons.Outlined.DeleteOutline, contentDescription = "テンプレート削除")
                        }
                      },
                    )
                  }
                }
                FlatActionRow(
                  icon = Icons.Outlined.Add,
                  title = "テンプレートを追加",
                  subtitle = "追加の yt-dlp 引数を登録",
                  onClick = { showNewTemplateDialog = true },
                  testTag = "settings_add_template_button",
                )
              }

              SettingsPage.DISPLAY -> {
                FlatActionRow(
                  icon = Icons.Outlined.Palette,
                  title = "テーマ",
                  subtitle = settings.themeMode.label,
                  onClick = { showThemeDialog = true },
                  testTag = "settings_theme_row",
                )
                FlatSwitchRow(
                  icon = Icons.Outlined.Palette,
                  title = "ダイナミックカラー",
                  subtitle =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "壁紙の色に連動"
                    else "Android 12 以上で利用可能",
                  checked = settings.dynamicColor,
                  onCheckedChange = onSetDynamicColor,
                )
              }
            }
          }
        }
      }
    }
  }

  // Update channel & frequency dialog (opened from gear beside "yt-dlp を更新")
  if (showUpdateConfigDialog) {
    AlertDialog(
      onDismissRequest = { showUpdateConfigDialog = false },
      title = { Text("更新の設定") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text("チャネル", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
          UpdateChannel.entries.forEach { ch ->
            RadioRow(ch.label, ch.description, settings.updateChannel == ch) { onSetUpdateChannel(ch) }
          }
          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
          Text("定期確認の頻度", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
          UpdateFrequency.entries.forEach { f ->
            RadioRow(f.label, null, settings.updateFrequency == f) { onSetUpdateFrequency(f) }
          }
          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
          Text("検出時の動作", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
          UpdateBehavior.entries.forEach { b ->
            RadioRow(b.label, null, settings.updateBehavior == b) { onSetUpdateBehavior(b) }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showUpdateConfigDialog = false }) { Text("閉じる") } },
    )
  }

  if (showOutputModeDialog) {
    SimpleRadioDialog(
      title = "既定の出力モード",
      options = OutputMode.entries.map { it to it.label },
      selected = settings.defaultOutputMode,
      onSelect = {
        onSetDefaultOutputMode(it)
        showOutputModeDialog = false
      },
      onDismiss = { showOutputModeDialog = false },
    )
  }

  if (showQualityDialog) {
    SimpleRadioDialog(
      title = "既定の画質",
      options = QualityPreset.entries.map { it to it.label },
      selected = settings.defaultQuality,
      onSelect = {
        onSetDefaultQuality(it)
        showQualityDialog = false
      },
      onDismiss = { showQualityDialog = false },
    )
  }

  if (showFilenameDialog) {
    SimpleRadioDialog(
      title = "ファイル名テンプレート",
      options = FilenameTemplate.entries.map { it to it.label },
      selected = settings.filenameTemplate,
      onSelect = {
        onSetFilenameTemplate(it)
        showFilenameDialog = false
      },
      onDismiss = { showFilenameDialog = false },
    )
  }

  if (showThemeDialog) {
    SimpleRadioDialog(
      title = "テーマ",
      options = ThemeMode.entries.map { it to it.label },
      selected = settings.themeMode,
      onSelect = {
        onSetThemeMode(it)
        showThemeDialog = false
      },
      onDismiss = { showThemeDialog = false },
    )
  }

  if (showCookieDialog) {
    CookieInputDialog(
      onDismiss = { showCookieDialog = false },
      onSaveUserSession = onSaveUserSession,
      onSaveNetscape = { raw -> onSaveNetscape(raw, CookieType.NETSCAPE_FILE) },
      onOpenWebViewLogin = { showWebViewLogin = true },
    )
  }

  if (showWebViewLogin) {
    WebViewLoginDialog(
      onDismiss = { showWebViewLogin = false },
      onCookieCaptured = onSaveUserSession,
    )
  }

  if (showNewTemplateDialog || editingTemplate != null) {
    TemplateEditDialog(
      existing = editingTemplate,
      onDismiss = {
        showNewTemplateDialog = false
        editingTemplate = null
      },
      onSave = onSaveTemplate,
    )
  }

  pluginPickerFor?.let { cid ->
    val info = components[cid]
    PluginPickerDialog(
      componentId = cid,
      currentPluginPkg = info?.pluginPackageName,
      plugins = availablePlugins[cid].orEmpty(),
      downloadUrl = info?.updateUrl,
      onOpenDownloadUrl = { url -> onOpenExternal(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
      onDismiss = { pluginPickerFor = null },
      onSelect = { pkg -> onSelectPlugin(cid, pkg) },
    )
  }

  if (showAppUpdateDialog) {
    AppUpdateDialog(
      info = appUpdateInfo,
      onDismiss = { showAppUpdateDialog = false },
      onOpenUrl = { url -> onOpenExternal(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
      onSkipVersion = onSkipAppUpdate,
    )
  }

  if (showAppRepoDialog) {
    AppRepoEditDialog(
      initialRepo = settings.appUpdateRepo,
      defaultRepo = BuildConfig.GITHUB_REPO,
      onDismiss = { showAppRepoDialog = false },
      onSave = onSetAppUpdateRepo,
    )
  }
}

@Composable
private fun SettingsCategoryRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  testTag: String,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 24.dp, vertical = 18.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(24.dp),
    )
    Spacer(Modifier.width(20.dp))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal, fontSize = 19.sp),
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun SettingsSubHeader(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 6.dp),
  )
}

@Composable
private fun FlatActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  onClick: (() -> Unit)?,
  trailing: (@Composable () -> Unit)? = null,
  testTag: String? = null,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .padding(start = 24.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)
        .let { if (testTag != null) it.testTag(testTag) else it },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(24.dp),
    )
    Spacer(Modifier.width(20.dp))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal, fontSize = 18.sp),
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (trailing != null) {
      Spacer(Modifier.width(8.dp))
      trailing()
    }
  }
}

@Composable
private fun FlatSwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable { onCheckedChange(!checked) }
        .padding(horizontal = 24.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(24.dp),
    )
    Spacer(Modifier.width(20.dp))
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal, fontSize = 18.sp),
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun RadioRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    RadioButton(selected = selected, onClick = onClick)
    Spacer(Modifier.width(8.dp))
    Column {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      subtitle?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun <T> SimpleRadioDialog(
  title: String,
  options: List<Pair<T, String>>,
  selected: T,
  onSelect: (T) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column {
        options.forEach { (value, label) ->
          RadioRow(label, null, value == selected) { onSelect(value) }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
  )
}

@Composable
private fun InlineCommentRenderEditor(
  initial: CommentRenderConfig,
  onChange: (CommentRenderConfig) -> Unit,
) {
  var opacity by remember(initial) { mutableFloatStateOf(initial.opacity) }
  var fontScale by remember(initial) { mutableFloatStateOf(initial.fontScale) }
  var strokeOpacity by remember(initial) { mutableFloatStateOf(initial.strokeOpacity) }
  var speedScale by remember(initial) { mutableFloatStateOf(initial.speedScale) }
  var maxLines by remember(initial) { mutableIntStateOf(initial.maxLines) }
  var showFixed by remember(initial) { mutableStateOf(initial.showFixedComments) }
  var showEasy by remember(initial) { mutableStateOf(initial.showEasyComments) }
  var ngWords by remember(initial) { mutableStateOf(initial.ngWordsCsv) }

  val sampleConfig =
    CommentRenderConfig(
      opacity = opacity,
      fontScale = fontScale,
      strokeOpacity = strokeOpacity,
      speedScale = speedScale,
      maxLines = maxLines,
      showFixedComments = showFixed,
      showEasyComments = showEasy,
      ngWordsCsv = ngWords,
    )
  // Build with fresh state reads when a gesture finishes (avoid persisting on every drag tick).
  val buildConfig = {
    CommentRenderConfig(
      opacity = opacity,
      fontScale = fontScale,
      strokeOpacity = strokeOpacity,
      speedScale = speedScale,
      maxLines = maxLines,
      showFixedComments = showFixed,
      showEasyComments = showEasy,
      ngWordsCsv = ngWords,
    )
  }
  val sampleRenderer =
    remember(sampleConfig) { NiconiCommentRenderer.createStaticSampleRenderer(sampleConfig) }

  Column(
    modifier = Modifier.padding(horizontal = 24.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
      modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    ) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF1F2937), Color(0xFF0F172A))))
      ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
          val w = size.width.toInt().coerceAtLeast(1)
          val h = size.height.toInt().coerceAtLeast(1)
          drawIntoCanvas { composeCanvas ->
            val native = composeCanvas.nativeCanvas
            native.save()
            native.clipRect(0, 0, w, h)
            sampleRenderer.drawFrame(
              canvas = native,
              videoWidth = w,
              videoHeight = h,
              currentMs = 2000L,
              clearBeforeDraw = false,
            )
            native.restore()
          }
        }
      }
    }
    Text(
      "公式互換 683×384 ステージ（サンセリフ・静的サンプル）",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Text("不透明度: ${(opacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
    Slider(
      value = opacity,
      onValueChange = { opacity = it },
      onValueChangeFinished = { onChange(buildConfig().copy(opacity = opacity)) },
      valueRange = 0.2f..1.0f,
    )

    Text("フォント倍率: ${"%.2f".format(fontScale)}x", style = MaterialTheme.typography.labelMedium)
    Slider(
      value = fontScale,
      onValueChange = { fontScale = it },
      onValueChangeFinished = { onChange(buildConfig().copy(fontScale = fontScale)) },
      valueRange = 0.6f..1.4f,
    )

    Text("縁取りの濃さ: ${(strokeOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
    Slider(
      value = strokeOpacity,
      onValueChange = { strokeOpacity = it },
      onValueChangeFinished = { onChange(buildConfig().copy(strokeOpacity = strokeOpacity)) },
      valueRange = 0.0f..1.0f,
    )

    Text("スクロール速度: ${"%.2f".format(speedScale)}x", style = MaterialTheme.typography.labelMedium)
    Slider(
      value = speedScale,
      onValueChange = { speedScale = it },
      onValueChangeFinished = { onChange(buildConfig().copy(speedScale = speedScale)) },
      valueRange = 0.5f..2.0f,
    )

    Text("最大表示行数: ${maxLines}行", style = MaterialTheme.typography.labelMedium)
    Slider(
      value = maxLines.toFloat(),
      onValueChange = { maxLines = it.toInt() },
      onValueChangeFinished = { onChange(buildConfig().copy(maxLines = maxLines)) },
      valueRange = 4f..18f,
    )

    Row(
      modifier = Modifier.fillMaxWidth().clickable {
        val next = !showFixed
        showFixed = next
        onChange(buildConfig().copy(showFixedComments = next))
      }.padding(vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("固定コメント（ue / shita）", style = MaterialTheme.typography.bodyLarge)
      Switch(checked = showFixed, onCheckedChange = {
        showFixed = it
        onChange(buildConfig().copy(showFixedComments = it))
      })
    }

    Row(
      modifier = Modifier.fillMaxWidth().clickable {
        val next = !showEasy
        showEasy = next
        onChange(buildConfig().copy(showEasyComments = next))
      }.padding(vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("かんたんコメントを表示", style = MaterialTheme.typography.bodyLarge)
      Switch(checked = showEasy, onCheckedChange = {
        showEasy = it
        onChange(buildConfig().copy(showEasyComments = it))
      })
    }

    androidx.compose.material3.OutlinedTextField(
      value = ngWords,
      onValueChange = {
        ngWords = it
        onChange(buildConfig().copy(ngWordsCsv = it))
      },
      label = { Text("NG ワード（カンマ区切り）") },
      minLines = 1,
      maxLines = 3,
      modifier = Modifier.fillMaxWidth(),
    )

    TextButton(
      onClick = { onChange(CommentRenderConfig()) },
      modifier = Modifier.align(Alignment.End).testTag("render_reset_button"),
    ) {
      Text("公式互換デフォルトに戻す")
    }
  }
}

@Composable
private fun Aria2cSlider(
  label: String,
  value: Int,
  valueRange: ClosedFloatingPointRange<Float>,
  onCommit: (Int) -> Unit,
) {
  // Local draft keeps dragging smooth; persist to DataStore only when the gesture ends.
  var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
  Text(
    "$label: ${draft.toInt()}",
    style = MaterialTheme.typography.labelMedium,
  )
  Slider(
    value = draft,
    onValueChange = { draft = it },
    onValueChangeFinished = {
      val committed = draft.toInt().coerceIn(valueRange.start.toInt(), valueRange.endInclusive.toInt())
      draft = committed.toFloat()
      onCommit(committed)
    },
    valueRange = valueRange,
  )
}
