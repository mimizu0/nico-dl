package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.comments.NiconiCommentRenderer
import com.example.data.db.CommandTemplateEntity
import com.example.data.model.AvailablePluginOption
import com.example.data.model.CommentRenderConfig
import com.example.data.model.ComponentId
import com.example.data.model.CookieType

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
            webViewRef?.destroy()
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
  onDismiss: () -> Unit,
  onSelect: (String) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("${componentId.displayName} のソース選択") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          "Android 10+ の実行制限に対応するため、外部プラグイン APK の read-only nativeLibraryDir から読み込めます。",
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
    confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
  )
}

@Composable
fun CommentRenderSettingsDialog(
  initial: CommentRenderConfig,
  onDismiss: () -> Unit,
  onSave: (CommentRenderConfig) -> Unit,
) {
  var opacity by remember { mutableFloatStateOf(initial.opacity) }
  var fontScale by remember { mutableFloatStateOf(initial.fontScale) }
  var strokeOpacity by remember { mutableFloatStateOf(initial.strokeOpacity) }
  var speedScale by remember { mutableFloatStateOf(initial.speedScale) }
  var maxLines by remember { mutableIntStateOf(initial.maxLines) }
  var showFixed by remember { mutableStateOf(initial.showFixedComments) }
  var showEasy by remember { mutableStateOf(initial.showEasyComments) }
  var ngWords by remember { mutableStateOf(initial.ngWordsCsv) }

  val currentConfig =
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

  // Static sample canvas preview (NOT a video player)
  val sampleBitmap =
    remember(currentConfig) {
      val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
      val c = Canvas(bmp)
      NiconiCommentRenderer.drawStaticSample(c, 640, 360, currentConfig)
      bmp
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("コメント描画設定（公式互換）") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .aspectRatio(16f / 9f)
              .clip(RoundedCornerShape(12.dp))
              .background(
                Brush.linearGradient(listOf(Color(0xFF1F2937), Color(0xFF334155), Color(0xFF0F172A)))
              )
        ) {
          Image(
            bitmap = sampleBitmap.asImageBitmap(),
            contentDescription = "コメント描画スタイル確認（静的サンプル）",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
          )
        }
        Text(
          "静的スタイル確認（動画再生プレビューではありません）",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SliderRow("不透明度: ${(opacity * 100).toInt()}%", opacity, 0.2f..1.0f) { opacity = it }
        SliderRow("フォント倍率: ${"%.2f".format(fontScale)}x", fontScale, 0.6f..1.4f) { fontScale = it }
        SliderRow("縁取りの濃さ: ${(strokeOpacity * 100).toInt()}%", strokeOpacity, 0.0f..1.0f) {
          strokeOpacity = it
        }
        SliderRow("スクロール速度: ${"%.2f".format(speedScale)}x", speedScale, 0.5f..2.0f) {
          speedScale = it
        }
        SliderRow("最大表示行数: ${maxLines}行", maxLines.toFloat(), 4f..18f) {
          maxLines = it.toInt()
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("固定コメント（ue / shita）", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = showFixed, onCheckedChange = { showFixed = it })
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("かんたんコメントを表示", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = showEasy, onCheckedChange = { showEasy = it })
        }

        OutlinedTextField(
          value = ngWords,
          onValueChange = { ngWords = it },
          label = { Text("NG ワード（カンマ区切り）") },
          minLines = 1,
          maxLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(2.dp))
        TextButton(
          onClick = {
            val d = CommentRenderConfig()
            opacity = d.opacity
            fontScale = d.fontScale
            strokeOpacity = d.strokeOpacity
            speedScale = d.speedScale
            maxLines = d.maxLines
            showFixed = d.showFixedComments
            showEasy = d.showEasyComments
            ngWords = d.ngWordsCsv
          },
          modifier = Modifier.testTag("render_reset_button"),
        ) {
          Text("公式互換デフォルトに戻す")
        }
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    confirmButton = {
      Button(
        onClick = {
          onSave(currentConfig)
          onDismiss()
        },
        modifier = Modifier.testTag("render_save_button"),
      ) {
        Text("保存")
      }
    },
  )
}

@Composable
private fun SliderRow(
  label: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
) {
  Column {
    Text(label, style = MaterialTheme.typography.labelMedium)
    Slider(value = value, onValueChange = onValueChange, valueRange = range)
  }
}
