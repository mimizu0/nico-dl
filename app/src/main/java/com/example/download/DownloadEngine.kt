package com.example.download

import android.content.Context
import com.example.data.model.AppSettings
import com.example.data.model.ComponentId
import com.example.data.model.QualityPreset
import com.example.data.model.UrlParser
import com.example.data.model.VideoMetadata
import com.example.data.prefs.SettingsStore
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class DownloadEngine(
  private val context: Context,
  private val settingsStore: SettingsStore,
  private val resolvePluginBinary: (ComponentId) -> String? = { null },
) {
  data class ProgressUpdate(
    val percent: Int,
    val speedText: String,
    val etaText: String,
    val logLine: String,
  )

  private val speedRegex = Regex("at\\s+([0-9.]+[KMG]?i?B/s)")
  private val etaRegex = Regex("ETA\\s+([0-9:]+)")

  suspend fun fetchMetadata(
    rawInput: String,
    allowCustomUrls: Boolean,
  ): Result<VideoMetadata> =
    withContext(Dispatchers.IO) {
      val parsed =
        UrlParser.parse(rawInput, allowOtherSites = allowCustomUrls)
          ?: return@withContext Result.failure(
            IllegalArgumentException("有効なニコニコ動画の URL または動画 ID を入力してください。")
          )
      var outputJson = ""
      var errorOut = ""
      try {
        val settings = settingsStore.getCurrentSettings()
        settingsStore.withTempCookiesFile { cookieFile ->
          val req =
            YoutubeDLRequest(parsed.normalizedUrl).apply {
              addOption("--dump-single-json")
              addOption("--no-download")
              addOption("--no-playlist")
              addOption("--no-warnings")
              if (cookieFile != null) addOption("--cookies", cookieFile.absolutePath)
            }
          val resp = YoutubeDL.getInstance().execute(req, "meta_${System.nanoTime()}")
          outputJson = resp.out
          errorOut = resp.err
        }

        val jsonStart = outputJson.indexOf('{')
        if (jsonStart < 0) {
          return@withContext Result.failure(
            IllegalStateException(errorOut.ifBlank { "動画情報の解析に失敗しました。" })
          )
        }
        val obj = JSONObject(outputJson.substring(jsonStart))
        val id = obj.optString("id", parsed.videoId).ifBlank { parsed.videoId }
        val title = obj.optString("title", id)
        val uploader = obj.optString("uploader", obj.optString("channel", ""))
        val duration = obj.optLong("duration", 0L)
        val thumbnail = obj.optString("thumbnail", "")
        val commentCount = if (obj.has("comment_count") && !obj.isNull("comment_count")) obj.optInt("comment_count") else null

        val heights = mutableSetOf<Int>()
        val formats = obj.optJSONArray("formats")
        if (formats != null) {
          for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val h = f.optInt("height", 0)
            if (h >= 240) heights.add(h)
          }
        }

        val subtitles = obj.optJSONObject("subtitles")
        val hasCommentsSub = subtitles?.has("comments") == true

        val settingsAfter = settingsStore.getCurrentSettings()
        Result.success(
          VideoMetadata(
            videoId = id,
            url = parsed.normalizedUrl,
            title = title,
            uploader = uploader,
            durationSec = duration,
            thumbnailUrl = thumbnail,
            commentCount = commentCount,
            availableHeights = heights.sortedDescending(),
            hasCommentsSubtitle = hasCommentsSub || parsed.isNiconico,
            isGuestMode = !settingsAfter.cookieEnabled,
          )
        )
      } catch (e: Throwable) {
        val msg = e.message?.take(400) ?: errorOut.take(400).ifBlank { "メタデータ取得に失敗しました" }
        Result.failure(IllegalStateException(msg, e))
      }
    }

  suspend fun downloadVideoMp4(
    url: String,
    workDir: File,
    videoId: String,
    quality: QualityPreset,
    useAria2c: Boolean,
    settings: AppSettings,
    templateArgs: String,
    processId: String,
    onProgress: (ProgressUpdate) -> Unit,
  ): Result<File> =
    withContext(Dispatchers.IO) {
      workDir.mkdirs()
      val outputTemplate = File(workDir, "short_%(id)s.%(ext)s").absolutePath
      val ffmpegPath = resolvePluginBinary(ComponentId.FFMPEG)
      val aria2cPath = resolvePluginBinary(ComponentId.ARIA2C)
      val effectiveAria2c = useAria2c && aria2cPath != null
      if (useAria2c && aria2cPath == null) {
        onProgress(
          ProgressUpdate(
            percent = 0,
            speedText = "",
            etaText = "",
            logLine = "[info] aria2c プラグイン未導入のため標準ダウンローダを使用します。",
          )
        )
      }
      if (ffmpegPath == null) {
        onProgress(
          ProgressUpdate(
            percent = 0,
            speedText = "",
            etaText = "",
            logLine = "[info] FFmpeg プラグイン未導入のため単一ストリーム取得を試行します（HLS/結合が必要な動画は設定から FFmpeg プラグインを導入してください）。",
          )
        )
      }

      val firstAttempt =
        runVideoDownload(
          url = url,
          outputTemplate = outputTemplate,
          quality = quality,
          aria2cPath = if (effectiveAria2c) aria2cPath else null,
          ffmpegPath = ffmpegPath,
          settings = settings,
          templateArgs = templateArgs,
          processId = processId,
          onProgress = onProgress,
        )

      val file = findDownloadedVideo(workDir, videoId)
      if (firstAttempt.isSuccess && file != null) {
        return@withContext Result.success(file)
      }

      // Automatic fallback from aria2c -> standard yt-dlp downloader (e.g., for HLS streams)
      if (effectiveAria2c) {
        onProgress(
          ProgressUpdate(
            percent = 0,
            speedText = "",
            etaText = "",
            logLine = "[fallback] aria2c で失敗したため標準ダウンローダで再試行します…",
          )
        )
        val fallbackAttempt =
          runVideoDownload(
            url = url,
            outputTemplate = outputTemplate,
            quality = quality,
            aria2cPath = null,
            ffmpegPath = ffmpegPath,
            settings = settings,
            templateArgs = templateArgs,
            processId = "${processId}_fb",
            onProgress = onProgress,
          )
        val fbFile = findDownloadedVideo(workDir, videoId)
        if (fallbackAttempt.isSuccess && fbFile != null) {
          return@withContext Result.success(fbFile)
        }
        return@withContext Result.failure(
          enrichMissingFfmpegError(
            fallbackAttempt.exceptionOrNull()
              ?: IllegalStateException("ダウンロードした動画ファイルが見つかりません"),
            ffmpegPath == null,
          )
        )
      }

      Result.failure(
        enrichMissingFfmpegError(
          firstAttempt.exceptionOrNull()
            ?: IllegalStateException("ダウンロードした動画ファイルが見つかりません"),
          ffmpegPath == null,
        )
      )
    }

  private fun enrichMissingFfmpegError(error: Throwable, ffmpegMissing: Boolean): Throwable {
    val msg = error.message.orEmpty()
    if (ffmpegMissing && (msg.contains("ffmpeg", ignoreCase = true) || msg.contains("merge", ignoreCase = true) || msg.contains("hls", ignoreCase = true))) {
      return IllegalStateException(
        "この動画の変換・結合には FFmpeg プラグインが必要です。設定 → 全般 → FFmpeg からプラグインを導入して再試行してください。\n($msg)",
        error,
      )
    }
    return error
  }

  private suspend fun runVideoDownload(
    url: String,
    outputTemplate: String,
    quality: QualityPreset,
    aria2cPath: String?,
    ffmpegPath: String?,
    settings: AppSettings,
    templateArgs: String,
    processId: String,
    onProgress: (ProgressUpdate) -> Unit,
  ): Result<Unit> {
    return try {
      settingsStore.withTempCookiesFile { cookieFile ->
        val req =
          YoutubeDLRequest(url).apply {
            if (ffmpegPath != null) {
              addOption("-f", quality.formatSelector)
              addOption("--merge-output-format", "mp4")
              addOption("--ffmpeg-location", ffmpegPath)
            } else {
              addOption("-f", "best[ext=mp4]/best")
            }
            addOption("--throttled-rate", "100K")
            addOption("--no-playlist")
            addOption("--newline")
            addOption("-o", outputTemplate)
            if (aria2cPath != null) {
              addOption("--downloader", aria2cPath)
              addOption(
                "--downloader-args",
                "aria2c:-x ${settings.aria2cConnections} -s ${settings.aria2cSplit} -k 1M",
              )
            }
            if (cookieFile != null) {
              addOption("--cookies", cookieFile.absolutePath)
            }
            applySafeTemplateArgs(this, templateArgs)
          }

        YoutubeDL.getInstance().execute(req, processId) { progress, etaInSeconds, line ->
          val speed = speedRegex.find(line)?.groupValues?.getOrNull(1) ?: ""
          val eta =
            if (etaInSeconds > 0) formatSeconds(etaInSeconds)
            else etaRegex.find(line)?.groupValues?.getOrNull(1) ?: ""
          onProgress(
            ProgressUpdate(
              percent = progress.toInt().coerceIn(0, 100),
              speedText = speed,
              etaText = eta,
              logLine = line,
            )
          )
        }
      }
      Result.success(Unit)
    } catch (e: Throwable) {
      Result.failure(e)
    }
  }

  suspend fun downloadCommentsJson(
    url: String,
    workDir: File,
    videoId: String,
    processId: String,
    onLog: (String) -> Unit,
  ): Result<File?> =
    withContext(Dispatchers.IO) {
      workDir.mkdirs()
      val outputTemplate = File(workDir, "short_%(id)s").absolutePath
      try {
        settingsStore.withTempCookiesFile { cookieFile ->
          val req =
            YoutubeDLRequest(url).apply {
              addOption("--skip-download")
              addOption("--write-subs")
              addOption("--sub-langs", "comments")
              addOption("--no-playlist")
              addOption("-o", outputTemplate)
              if (cookieFile != null) {
                addOption("--cookies", cookieFile.absolutePath)
              }
            }
          YoutubeDL.getInstance().execute(req, processId) { _, _, line ->
            if (line.isNotBlank()) onLog(line)
          }
        }
        val jsonFile =
          workDir.listFiles()?.firstOrNull {
            it.name.endsWith(".comments.json", ignoreCase = true) ||
              (it.name.startsWith("short_") && it.name.endsWith(".json", ignoreCase = true))
          } ?: File(workDir, "short_${videoId}.comments.json").takeIf { it.exists() }
        Result.success(jsonFile)
      } catch (e: Throwable) {
        Result.failure(e)
      }
    }

  fun cancelProcess(processId: String) {
    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    runCatching { YoutubeDL.getInstance().destroyProcessById("${processId}_fb") }
    runCatching { YoutubeDL.getInstance().destroyProcessById("${processId}_cmt") }
  }

  private fun findDownloadedVideo(workDir: File, videoId: String): File? {
    val exact = File(workDir, "short_${videoId}.mp4")
    if (exact.exists() && exact.length() > 0L) return exact
    return workDir.listFiles()
      ?.filter { it.isFile && (it.extension.equals("mp4", true) || it.extension.equals("mkv", true)) }
      ?.maxByOrNull { it.length() }
  }

  /**
   * Splits custom template arguments safely into discrete tokens for YoutubeDLRequest
   * without invoking a shell interpreter.
   */
  private fun applySafeTemplateArgs(request: YoutubeDLRequest, rawArgs: String) {
    if (rawArgs.isBlank()) return
    val tokens = tokenizeArgs(rawArgs)
    var i = 0
    while (i < tokens.size) {
      val token = tokens[i]
      if (token.startsWith("-")) {
        // Block unsafe external execution flags
        if (token == "--exec" || token == "--exec-before-download") {
          i += 2
          continue
        }
        val next = tokens.getOrNull(i + 1)
        if (next != null && !next.startsWith("-")) {
          request.addOption(token, next)
          i += 2
        } else {
          request.addOption(token)
          i += 1
        }
      } else {
        i += 1
      }
    }
  }

  private fun tokenizeArgs(input: String): List<String> {
    val result = mutableListOf<String>()
    val regex = Regex("\"([^\"]*)\"|'([^']*)'|(\\S+)")
    for (match in regex.findAll(input)) {
      val value = match.groupValues[1].ifEmpty { match.groupValues[2].ifEmpty { match.groupValues[3] } }
      if (value.isNotEmpty()) result.add(value)
    }
    return result
  }

  private fun formatSeconds(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
  }
}
