package com.example.data.model

import org.json.JSONArray
import org.json.JSONObject

enum class OutputMode(val label: String, val shortLabel: String) {
  WITH_COMMENTS("コメ付き MP4", "コメ付き"),
  WITHOUT_COMMENTS("非コメ付き MP4", "非コメ付き"),
}

enum class QualityPreset(val label: String, val formatSelector: String, val maxHeight: Int) {
  P720("720p 上限（推奨）", "bv*[height<=720]+ba/b[height<=720]/b", 720),
  BEST("最高画質", "bv*+ba/b", 1080),
  P480("480p 上限", "bv*[height<=480]+ba/b[height<=480]/b", 480),
  P360("360p 上限", "bv*[height<=360]+ba/b[height<=360]/b", 360),
}

enum class TaskStatus(val label: String, val isTerminal: Boolean) {
  QUEUED("待機中", false),
  FETCHING_META("メタデータ取得中", false),
  DOWNLOADING_VIDEO("動画取得中", false),
  DOWNLOADING_COMMENTS("コメント取得中", false),
  RENDERING_COMMENTS("コメント合成中", false),
  SAVING("Download/nico-dlp 保存中", false),
  COMPLETED("完了", true),
  FAILED("失敗", true),
  CANCELLED("キャンセル", true),
}

enum class ThemeMode(val label: String) {
  SYSTEM("システム連動"),
  LIGHT("ライト"),
  DARK("ダーク"),
}

enum class UpdateChannel(val label: String, val description: String) {
  STABLE("Stable", "安定版（推奨）"),
  NIGHTLY("Nightly", "最新修正版（毎日ビルド）"),
  MASTER("Master", "開発ブランチ（上級者向け）"),
}

enum class UpdateFrequency(val label: String, val intervalHours: Long?) {
  ON_LAUNCH("アプリ起動時のみ", null),
  DAILY("毎日", 24L),
  EVERY_3_DAYS("3日ごと", 72L),
  WEEKLY("毎週", 168L),
  MANUAL("手動のみ", null),
}

enum class UpdateBehavior(val label: String) {
  NOTIFY_ONLY("通知のみ"),
  AUTO_UPDATE_YTDLP("yt-dlp は自動更新"),
}

enum class CookieType(val label: String) {
  NONE("ゲスト（未設定）"),
  USER_SESSION("user_session 直接入力"),
  NETSCAPE_FILE("Netscape cookies.txt"),
  WEBVIEW_LOGIN("アプリ内ログイン取得"),
}

enum class FilenameTemplate(val label: String, val description: String) {
  SHORT_ID("short_<id>", "Linux版互換の短い固定名（長タイトルエラー回避）"),
  SANITIZED_TITLE_ID("タイトル_<id>", "安全な文字のみ残し最大60文字に制限"),
}

enum class ComponentId(val displayName: String, val summary: String) {
  YTDLP("yt-dlp", "動画・コメント抽出エンジン（アプリ内直接更新）"),
  PYTHON("Python", "yt-dlp 実行ランタイム（プラグイン差し替え対応）"),
  FFMPEG("FFmpeg", "映像・音声結合・プローブ（プラグイン差し替え対応）"),
  ARIA2C("aria2c", "高速並列ダウンローダ（プラグイン差し替え対応）"),
}

enum class ComponentSource(val label: String) {
  BUNDLED("内蔵"),
  DIRECT_UPDATE("個別更新"),
  PLUGIN_APK("プラグイン"),
  MISSING("未準備"),
}

data class ComponentInfo(
  val id: ComponentId,
  val installedVersion: String = "未確認",
  val latestVersion: String? = null,
  val source: ComponentSource = ComponentSource.BUNDLED,
  val pluginPackageName: String? = null,
  val pluginNativeLibDir: String? = null,
  val canDirectUpdate: Boolean = false,
  val updateAvailable: Boolean = false,
  val updateUrl: String? = null,
  val isBusy: Boolean = false,
  val lastError: String? = null,
)

data class AppUpdateInfo(
  val installedVersion: String = "",
  val installedVersionCode: Int = 0,
  val repo: String = "",
  val latestVersion: String? = null,
  val releaseNotes: String = "",
  val releaseUrl: String? = null,
  val apkDownloadUrl: String? = null,
  val apkFileName: String? = null,
  val updateAvailable: Boolean = false,
  val lastError: String? = null,
)

data class AvailablePluginOption(
  val componentId: ComponentId,
  val packageName: String,
  val label: String,
  val versionName: String,
  val nativeLibDir: String,
)

/**
 * Official HTML5 player constants from @xpadev-net/niconicomments (initConfig.ts)
 * with user-adjustable multipliers and filter settings.
 */
data class CommentRenderConfig(
  val stageWidth: Int = 512,
  val stageFullWidth: Int = 683,
  val stageHeight: Int = 384,
  val bigFontSize: Float = 39f,
  val mediumFontSize: Float = 27f,
  val smallFontSize: Float = 18f,
  val strokeWidth: Float = 2.8f,
  val strokeOpacity: Float = 0.4f,
  val nakaDurationSec: Float = 4.0f,
  val fixedDurationSec: Float = 3.0f,
  val nakaSpeedOffset: Float = 0.95f,
  val opacity: Float = 1.0f,
  val fontScale: Float = 1.0f,
  val speedScale: Float = 1.0f,
  val maxLines: Int = 11,
  val bigLineBreakLimit: Int = 3,
  val mediumLineBreakLimit: Int = 5,
  val smallLineBreakLimit: Int = 7,
  val showFixedComments: Boolean = true,
  val showEasyComments: Boolean = false,
  val ngWordsCsv: String = "",
) {
  fun ngWordList(): List<String> =
    ngWordsCsv.split(',', '\n', '、').map { it.trim() }.filter { it.isNotEmpty() }

  fun toJsonString(): String =
    JSONObject()
      .apply {
        put("opacity", opacity.toDouble())
        put("fontScale", fontScale.toDouble())
        put("strokeOpacity", strokeOpacity.toDouble())
        put("speedScale", speedScale.toDouble())
        put("maxLines", maxLines)
        put("showFixedComments", showFixedComments)
        put("showEasyComments", showEasyComments)
        put("ngWordsCsv", ngWordsCsv)
      }
      .toString()

  companion object {
    fun fromJsonString(raw: String): CommentRenderConfig {
      return try {
        val obj = JSONObject(raw)
        CommentRenderConfig(
          opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0.2f, 1.0f),
          fontScale = obj.optDouble("fontScale", 1.0).toFloat().coerceIn(0.6f, 1.5f),
          strokeOpacity = obj.optDouble("strokeOpacity", 0.4).toFloat().coerceIn(0.0f, 1.0f),
          speedScale = obj.optDouble("speedScale", 1.0).toFloat().coerceIn(0.5f, 2.0f),
          maxLines = obj.optInt("maxLines", 11).coerceIn(3, 20),
          showFixedComments = obj.optBoolean("showFixedComments", true),
          showEasyComments = obj.optBoolean("showEasyComments", false),
          ngWordsCsv = obj.optString("ngWordsCsv", ""),
        )
      } catch (_: Exception) {
        CommentRenderConfig()
      }
    }
  }
}

data class CommentItem(
  val id: String,
  val no: Int,
  val vposMs: Long,
  val body: String,
  val commands: List<String>,
  val userId: String = "guest",
  val isPremium: Boolean = false,
  val score: Int = 0,
  val nicoruCount: Int = 0,
  val postedAt: String = "",
  val fork: String = "main",
) {
  companion object {
    fun parseArray(jsonText: String): List<CommentItem> {
      val trimmed = jsonText.trim()
      if (trimmed.isEmpty()) return emptyList()
      val array =
        when {
          trimmed.startsWith("[") -> JSONArray(trimmed)
          trimmed.startsWith("{") -> {
            val root = JSONObject(trimmed)
            when {
              root.has("comments") -> root.getJSONArray("comments")
              root.has("data") && root.getJSONObject("data").has("threads") -> {
                val list = mutableListOf<CommentItem>()
                val threads = root.getJSONObject("data").getJSONArray("threads")
                for (i in 0 until threads.length()) {
                  val t = threads.getJSONObject(i)
                  val fork = t.optString("fork", "main")
                  val comments = t.optJSONArray("comments") ?: continue
                  for (j in 0 until comments.length()) {
                    list.add(fromJsonObject(comments.getJSONObject(j), fork))
                  }
                }
                return list.sortedBy { it.vposMs }
              }
              else -> JSONArray()
            }
          }
          else -> JSONArray()
        }
      val out = ArrayList<CommentItem>(array.length())
      for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        out.add(fromJsonObject(obj, obj.optString("fork", "main")))
      }
      return out.sortedBy { it.vposMs }
    }

    private fun fromJsonObject(obj: JSONObject, defaultFork: String): CommentItem {
      val cmds = mutableListOf<String>()
      val cmdArr = obj.optJSONArray("commands")
      if (cmdArr != null) {
        for (k in 0 until cmdArr.length()) {
          val cmd = cmdArr.optString(k, "").trim().lowercase()
          if (cmd.isNotEmpty()) cmds.add(cmd)
        }
      }
      return CommentItem(
        id = obj.optString("id", "0"),
        no = obj.optInt("no", 0),
        vposMs = obj.optLong("vposMs", obj.optLong("vpos", 0L) * 10L),
        body = obj.optString("body", ""),
        commands = cmds,
        userId = obj.optString("userId", "guest"),
        isPremium = obj.optBoolean("isPremium", false),
        score = obj.optInt("score", 0),
        nicoruCount = obj.optInt("nicoruCount", 0),
        postedAt = obj.optString("postedAt", ""),
        fork = defaultFork,
      )
    }
  }
}

data class VideoMetadata(
  val videoId: String,
  val url: String,
  val title: String,
  val uploader: String,
  val durationSec: Long,
  val thumbnailUrl: String,
  val commentCount: Int?,
  val availableHeights: List<Int>,
  val hasCommentsSubtitle: Boolean,
  val isGuestMode: Boolean,
)

data class AppSettings(
  val setupCompleted: Boolean = false,
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val dynamicColor: Boolean = true,
  val defaultOutputMode: OutputMode = OutputMode.WITH_COMMENTS,
  val defaultQuality: QualityPreset = QualityPreset.P720,
  val saveCommentsJson: Boolean = false,
  val filenameTemplate: FilenameTemplate = FilenameTemplate.SHORT_ID,
  val useAria2c: Boolean = true,
  val aria2cConnections: Int = 4,
  val aria2cSplit: Int = 4,
  val updateChannel: UpdateChannel = UpdateChannel.STABLE,
  val updateFrequency: UpdateFrequency = UpdateFrequency.DAILY,
  val checkUpdateOnLaunch: Boolean = true,
  val wifiOnlyUpdateCheck: Boolean = false,
  val updateBehavior: UpdateBehavior = UpdateBehavior.NOTIFY_ONLY,
  val lastUpdateCheckEpochMs: Long = 0L,
  val skippedYtDlpVersion: String = "",
  val appUpdateRepo: String = "",
  val skippedAppVersion: String = "",
  val cookieEnabled: Boolean = false,
  val cookieType: CookieType = CookieType.NONE,
  val allowCustomUrls: Boolean = false,
  val preferredPythonPlugin: String = "",
  val preferredFfmpegPlugin: String = "",
  val preferredAria2cPlugin: String = "",
  val commentRenderConfig: CommentRenderConfig = CommentRenderConfig(),
)
