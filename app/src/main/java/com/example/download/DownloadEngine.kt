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
import kotlinx.coroutines.CancellationException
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

  suspend fun fetchMetadata(
    rawInput: String,
    allowCustomUrls: Boolean,
    processId: String? = null,
    isCancelled: () -> Boolean = { false },
  ): Result<VideoMetadata> =
    withContext(Dispatchers.IO) {
      if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました")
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
          val procId = processId ?: "meta_${System.nanoTime()}"
          var cancelSent = false
          val resp =
            YoutubeDL.getInstance().execute(req, procId) { _, _, _ ->
              if (!cancelSent && isCancelled()) {
                cancelSent = true
                runCatching { YoutubeDL.getInstance().destroyProcessById(procId) }
              }
            }
          if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました")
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
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました", e)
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
    isCancelled: () -> Boolean = { false },
    onProgress: (ProgressUpdate) -> Unit,
  ): Result<File> =
    withContext(Dispatchers.IO) {
      if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました")
      workDir.mkdirs()
      val outputTemplate = File(workDir, "short_%(id)s.%(ext)s").absolutePath
      val ffmpegPath = resolvePluginBinary(ComponentId.FFMPEG)
      val aria2cPath = resolvePluginBinary(ComponentId.ARIA2C) ?: if (useAria2c) "libaria2c.so" else null
      val firstAttempt =
        runVideoDownload(
          url = url,
          outputTemplate = outputTemplate,
          quality = quality,
          aria2cPath = if (useAria2c) aria2cPath else null,
          ffmpegPath = ffmpegPath,
          settings = settings,
          templateArgs = templateArgs,
          processId = processId,
          isCancelled = isCancelled,
          onProgress = onProgress,
        )
      if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました")

      val file = findDownloadedVideo(workDir, videoId)
      if (firstAttempt.isSuccess && file != null) {
        return@withContext Result.success(file)
      }

      // Automatic fallback from aria2c -> standard yt-dlp downloader (e.g., for HLS streams)
      if (useAria2c) {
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
            isCancelled = isCancelled,
            onProgress = onProgress,
          )
        if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました")
        val fbFile = findDownloadedVideo(workDir, videoId)
        if (fallbackAttempt.isSuccess && fbFile != null) {
          return@withContext Result.success(fbFile)
        }
        return@withContext Result.failure(
          fallbackAttempt.exceptionOrNull()
            ?: IllegalStateException("ダウンロードした動画ファイルが見つかりません")
        )
      }

      Result.failure(
        firstAttempt.exceptionOrNull()
          ?: IllegalStateException("ダウンロードした動画ファイルが見つかりません")
      )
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
    isCancelled: () -> Boolean,
    onProgress: (ProgressUpdate) -> Unit,
  ): Result<Unit> {
    return try {
      settingsStore.withTempCookiesFile { cookieFile ->
        val req =
          YoutubeDLRequest(url).apply {
            addOption("-f", quality.formatSelector)
            addOption("--merge-output-format", "mp4")
            if (ffmpegPath != null) {
              addOption("--ffmpeg-location", ffmpegPath)
            }
            addOption("--throttled-rate", "100K")
            addOption("--no-playlist")
            addOption("--newline")
            addOption("-o", outputTemplate)
            if (aria2cPath != null) {
              addOption("--downloader", aria2cPath)
              val connections = settings.aria2cConnections.coerceIn(1, 16)
              val split = settings.aria2cSplit.coerceIn(1, 16)
              addOption("--downloader-args", "aria2c:-x $connections -s $split -k 1M")
            } else {
              // Parallel fragment fetching speeds up HLS/DASH downloads with the native downloader.
              addOption("--concurrent-fragments", settings.aria2cSplit.coerceIn(1, 8).toString())
            }
            if (cookieFile != null) {
              addOption("--cookies", cookieFile.absolutePath)
            }
            applySafeTemplateArgs(this, templateArgs)
          }

        var cancelSent = false
        YoutubeDL.getInstance().execute(req, processId) { progress, etaInSeconds, line ->
          if (isCancelled()) {
            if (!cancelSent) {
              cancelSent = true
              runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
            }
            return@execute
          }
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
      if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました")
      Result.success(Unit)
    } catch (e: CancellationException) {
      Result.failure(e)
    } catch (e: Throwable) {
      Result.failure(e)
    }
  }

  suspend fun downloadCommentsJson(
    url: String,
    workDir: File,
    videoId: String,
    processId: String,
    isCancelled: () -> Boolean = { false },
    onLog: (String) -> Unit,
  ): Result<File?> =
    withContext(Dispatchers.IO) {
      if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました")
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
          var cancelSent = false
          YoutubeDL.getInstance().execute(req, processId) { _, _, line ->
            if (isCancelled()) {
              if (!cancelSent) {
                cancelSent = true
                runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
              }
              return@execute
            }
            if (line.isNotBlank()) onLog(line)
          }
        }
        if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました")
        val jsonFile =
          workDir.listFiles()?.firstOrNull {
            it.name.endsWith(".comments.json", ignoreCase = true) ||
              (it.name.startsWith("short_") && it.name.endsWith(".json", ignoreCase = true))
          } ?: File(workDir, "short_${videoId}.comments.json").takeIf { it.exists() }
        Result.success(jsonFile)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        if (isCancelled()) throw CancellationException("ユーザーによりキャンセルされました", e)
        Result.failure(e)
      }
    }

  fun cancelProcess(processId: String) {
    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    runCatching { YoutubeDL.getInstance().destroyProcessById("meta_$processId") }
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
        // Block unsafe external execution flags (both "--exec COMMAND" and "--exec=COMMAND")
        val optName = token.substringBefore('=')
        if (optName in BLOCKED_TEMPLATE_FLAGS) {
          i += if (token.contains('=')) 1 else 2
          continue
        }
        if (token.startsWith("--") && token.contains('=')) {
          val eq = token.indexOf('=')
          val opt = token.substring(0, eq)
          val value = token.substring(eq + 1)
          if (opt.length > 2) {
            if (value.isEmpty()) request.addOption(opt) else request.addOption(opt, value)
            i += 1
            continue
          }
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
    for (match in TOKENIZE_ARGS_REGEX.findAll(input)) {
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

  private companion object {
    val speedRegex = Regex("at\\s+([0-9.]+[KMG]?i?B/s)")
    val etaRegex = Regex("ETA\\s+([0-9:]+)")
    val TOKENIZE_ARGS_REGEX = Regex("\"([^\"]*)\"|'([^']*)'|(\\S+)")
    val BLOCKED_TEMPLATE_FLAGS = setOf("--exec", "--exec-before-download")
  }
}
