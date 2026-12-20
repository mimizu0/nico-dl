package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.db.CommandTemplateEntity
import com.example.data.model.AvailablePluginOption
import com.example.data.model.ComponentId

private val APP_REPO_PATTERN = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

@Composable
fun CookieInputDialog(
  onDismiss: () -> Unit,
  onSaveUserSession: (String) -> Unit,
  onSaveNetscape: (String) -> Unit,
  onOpenWebViewLogin: () -> Unit,
) {
  var isNetscape by remember { mutableStateOf(false) }
  var inputText by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Cookie / 認証の設定") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          "入力内容は Android Keystore で暗号化して端末内にのみ保存されます。",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !isNetscape,
            onClick = {
              isNetscape = false
              inputText = ""
            },
            label = { Text("user_session") },
          )
          FilterChip(
            selected = isNetscape,
            onClick = {
              isNetscape = true
              inputText = ""
            },
            label = { Text("cookies.txt") },
          )
        }
        OutlinedTextField(
          value = inputText,
          onValueChange = { inputText = it },
          label = {
            Text(if (isNetscape) "Netscape 形式の内容を貼り付け" else "user_session の値")
          },
          visualTransformation =
            if (!isNetscape) PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None,
          minLines = if (isNetscape) 4 else 1,
          maxLines = if (isNetscape) 8 else 1,
          modifier = Modifier.fillMaxWidth().testTag("cookie_input_field"),
        )
        TextButton(
          onClick = {
            onDismiss()
            onOpenWebViewLogin()
          },
          modifier = Modifier.testTag("open_webview_login_button"),
        ) {
          Text("アプリ内ブラウザでニコニコにログインして取得")
        }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    confirmButton = {
      Button(
        onClick = {
          if (isNetscape) onSaveNetscape(inputText) else onSaveUserSession(inputText)
          onDismiss()
        },
        enabled = inputText.isNotBlank(),
        modifier = Modifier.testTag("save_cookie_button"),
      ) {
        Text("暗号化して保存")
      }
    },
  )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewLoginDialog(
  onDismiss: () -> Unit,
  onCookieCaptured: (String) -> Unit,
) {
  var statusText by remember { mutableStateOf("ニコニコにログイン後「Cookieを取得」を押してください") }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }

  DisposableEffect(Unit) {
    onDispose {
      runCatching {
        webViewRef?.stopLoading()
        webViewRef?.destroy()
      }
      webViewRef = null
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("ニコニコ ログイン") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(statusText, style = MaterialTheme.typography.bodySmall)
        Box(
          modifier = Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(12.dp))
        ) {
          AndroidView(
            factory = { ctx ->
              WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                CookieManager.getInstance().setAcceptCookie(true)
                webViewClient = WebViewClient()
                loadUrl("https://account.nicovideo.jp/login")
                webViewRef = this
              }
            },
            modifier = Modifier.fillMaxWidth().height(340.dp),
          )
        }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    confirmButton = {
      Button(
        onClick = {
          val cookieHeader =
            CookieManager.getInstance().getCookie("https://www.nicovideo.jp").orEmpty()
          val session =
            cookieHeader
              .split(";")
              .map { it.trim() }
              .firstOrNull { it.startsWith("user_session=") }
              ?.removePrefix("user_session=")
              ?.trim()
          if (!session.isNullOrBlank()) {
            onCookieCaptured(session)
            onDismiss()
          } else {
            statusText = "user_session が見つかりません。ログイン完了後に再度押してください。"
          }
        }
      ) {
        Text("Cookie を取得")
      }
    },
  )
}

@Composable
fun TemplateEditDialog(
  existing: CommandTemplateEntity?,
  onDismiss: () -> Unit,
  onSave: (name: String, args: String, id: Long) -> Unit,
) {
  var name by remember { mutableStateOf(existing?.name.orEmpty()) }
  var args by remember { mutableStateOf(existing?.args.orEmpty()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (existing == null) "テンプレート追加" else "テンプレート編集") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("テンプレート名") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("template_name_input"),
        )
        OutlinedTextField(
          value = args,
          onValueChange = { args = it },
          label = { Text("追加 yt-dlp 引数（例: --sleep-interval 2）") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth().testTag("template_args_input"),
        )
        Text(
          "安全のため --exec 系の外部コマンド実行引数は無視されます。",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    confirmButton = {
      Button(
        onClick = {
          onSave(name, args, existing?.id ?: 0L)
          onDismiss()
        },
        enabled = name.isNotBlank(),
        modifier = Modifier.testTag("template_save_button"),
      ) {
        Text("保存")
      }
    },
  )
}

@Composable
fun PluginPickerDialog(
  componentId: ComponentId,
  currentPluginPkg: String?,
  plugins: List<AvailablePluginOption>,
  downloadUrl: String? = null,
  onOpenDownloadUrl: ((String) -> Unit)? = null,
  onDismiss: () -> Unit,
  onSelect: (String) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("${componentId.displayName} のソース選択") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          "標準ではアプリ同梱のバイナリを使用します。Android 10+ の実行制限に対応するため、外部プラグイン APK から差し替えることもできます。",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          RadioButton(
            selected = currentPluginPkg == null,
            onClick = {
              onSelect("__bundled__")
              onDismiss()
            },
          )
          Column {
            Text("内蔵ランタイム（標準）", style = MaterialTheme.typography.bodyMedium)
            Text(
              "youtubedl-android 同梱バイナリを使用",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        if (plugins.isEmpty()) {
          Text(
            "対応プラグイン APK は検出されませんでした。導入後に設定画面から再スキャンできます。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
          )
        } else {
          plugins.forEach { plugin ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(
                selected = currentPluginPkg == plugin.packageName,
                onClick = {
                  onSelect(plugin.packageName)
                  onDismiss()
                },
              )
              Column {
                Text("${plugin.label} (${plugin.versionName})", style = MaterialTheme.typography.bodyMedium)
                Text(
                  plugin.packageName,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    },
    dismissButton =
      if (downloadUrl != null && onOpenDownloadUrl != null) {
        {
          TextButton(onClick = { onOpenDownloadUrl(downloadUrl) }) {
            Text("配布ページを開く")
          }
        }
      } else null,
    confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
  )
}

@Composable
fun AppUpdateDialog(
  info: com.example.data.model.AppUpdateInfo,
  onDismiss: () -> Unit,
  onOpenUrl: (String) -> Unit,
  onSkipVersion: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("nico-dl の更新") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "v${info.installedVersion} → v${info.latestVersion ?: "?"}",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        if (info.releaseNotes.isNotBlank()) {
          Text(
            text = info.releaseNotes.take(1200),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = "同じ署名鍵でビルドされた APK を上書きインストールすることでデータを保持したまま更新できます。",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val releaseUrl = info.releaseUrl
        if (!releaseUrl.isNullOrBlank()) {
          TextButton(onClick = { onOpenUrl(releaseUrl) }) {
            Text("GitHub リリースページを開く")
          }
        }
        if (info.latestVersion != null) {
          TextButton(
            onClick = {
              onSkipVersion()
              onDismiss()
            }
          ) {
            Text("このバージョンをスキップ")
          }
        }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("後で") } },
    confirmButton = {
      val downloadUrl = info.apkDownloadUrl ?: info.releaseUrl
      Button(
        onClick = {
          if (!downloadUrl.isNullOrBlank()) onOpenUrl(downloadUrl)
          onDismiss()
        },
        enabled = !downloadUrl.isNullOrBlank(),
        modifier = Modifier.testTag("app_update_download_button"),
      ) {
        Text(if (info.apkDownloadUrl != null) "APK をダウンロード" else "リリースを開く")
      }
    },
  )
}

@Composable
fun AppRepoEditDialog(
  initialRepo: String,
  defaultRepo: String,
  onDismiss: () -> Unit,
  onSave: (String) -> Unit,
) {
  var value by remember { mutableStateOf(initialRepo.ifBlank { defaultRepo }) }
  val valid = value.isBlank() || APP_REPO_PATTERN.matches(value.trim())

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("アプリ更新元 GitHub リポジトリ") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          "owner/repo 形式で指定します。認証なしで更新確認するため、リポジトリは Public である必要があります。",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = value,
          onValueChange = { value = it },
          label = { Text("例: mimizu0/nico-dl") },
          singleLine = true,
          isError = !valid,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
          keyboardActions =
            KeyboardActions(
              onDone = {
                if (valid) {
                  onSave(value.trim())
                  onDismiss()
                }
              }
            ),
          supportingText = if (!valid) {
            { Text("owner/repo 形式で入力してください") }
          } else null,
          modifier = Modifier.fillMaxWidth().testTag("app_repo_input"),
        )
        if (defaultRepo.isNotBlank() && value != defaultRepo) {
          TextButton(onClick = { value = defaultRepo }) {
            Text("ビルド時設定に戻す ($defaultRepo)")
          }
        }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    confirmButton = {
      Button(
        onClick = {
          onSave(value.trim())
          onDismiss()
        },
        enabled = valid,
        modifier = Modifier.testTag("app_repo_save_button"),
      ) {
        Text("保存")
      }
    },
  )
}

