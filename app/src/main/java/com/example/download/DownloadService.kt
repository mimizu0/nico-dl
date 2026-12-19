package com.example.download

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import com.example.NicoDlpApplication
import com.example.data.db.DownloadTaskEntity
import com.example.data.model.CommentItem
import com.example.data.model.CommentRenderConfig
import com.example.data.model.FilenameTemplate
import com.example.data.model.OutputMode
import com.example.data.model.TaskStatus
import com.example.data.model.UrlParser
import com.example.engine.NotificationHelper
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DownloadService : Service() {
  companion object {
    const val ACTION_START_QUEUE = "com.example.nicodlp.START_QUEUE"
    const val ACTION_CANCEL_TASK = "com.example.nicodlp.CANCEL_TASK"
    const val EXTRA_TASK_ID = "task_id"

    fun startQueue(context: Context) {
      val intent = Intent(context, DownloadService::class.java).apply { action = ACTION_START_QUEUE }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun cancelTask(context: Context, taskId: Long) {
      val intent =
        Intent(context, DownloadService::class.java).apply {
          action = ACTION_CANCEL_TASK
          putExtra(EXTRA_TASK_ID, taskId)
        }
      context.startService(intent)
    }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var workerJob: Job? = null
  @Volatile private var activeTaskId: Long? = null
  @Volatile private var activeProcessId: String? = null
  private lateinit var downloadEngine: DownloadEngine
  private lateinit var compositor: VideoCompositor

  override fun onCreate() {
    super.onCreate()
    NotificationHelper.ensureChannels(this)
    val app = application as NicoDlpApplication
    downloadEngine = DownloadEngine(this, app.settingsStore, app.engineManager::getPluginBinaryPath)
    compositor = VideoCompositor(this)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_CANCEL_TASK -> {
        val targetId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        if (targetId == -1L || targetId == activeTaskId) {
          activeProcessId?.let { downloadEngine.cancelProcess(it) }
          compositor.cancel()
          workerJob?.cancel()
          workerJob = null
          if (targetId > 0L) {
            scope.launch {
              val app = application as NicoDlpApplication
              app.repository.getTaskById(targetId)?.let {
                app.repository.updateTask(
                  it.copy(status = TaskStatus.CANCELLED, phaseMessage = "キャンセルしました")
                )
              }
              ensureProcessing()
            }
          }
        }
      }
      else -> {
        promoteToForeground("キューを確認中…", "準備中", 0, true, null)
        ensureProcessing()
      }
    }
    return START_NOT_STICKY
  }

  private fun ensureProcessing() {
    if (workerJob?.isActive == true) return
    workerJob =
      scope.launch {
        val app = application as NicoDlpApplication
        try {
          while (true) {
            val next = app.repository.getNextQueuedTask() ?: break
            activeTaskId = next.id
            processSingleTask(app, next)
            activeTaskId = null
            activeProcessId = null
          }
        } finally {
          stopForeground(STOP_FOREGROUND_REMOVE)
          stopSelf()
        }
      }
  }

  private suspend fun processSingleTask(app: NicoDlpApplication, initialTask: DownloadTaskEntity) {
    var task = initialTask
    val workDir = File(cacheDir, "task_${task.id}").apply {
      deleteRecursively()
      mkdirs()
    }
    val logBuffer = ArrayDeque<String>()

    fun appendLog(line: String): String =
      synchronized(logBuffer) {
        if (line.isNotBlank()) {
          logBuffer.addLast(line.take(240))
          while (logBuffer.size > 40) logBuffer.removeFirst()
        }
        logBuffer.joinToString("\n")
      }

    try {
      // Ensure runtime is ready
      app.engineManager.initializeRuntime(installLatestYtDlp = false)
      val settings = app.settingsStore.getCurrentSettings()
      val processId = "dl_${task.id}_${System.currentTimeMillis()}"
      activeProcessId = processId

      // 1. Fetch/refresh metadata if title is bare ID
      if (task.title.isBlank() || task.title == task.videoId) {
        task =
          task.copy(
            status = TaskStatus.FETCHING_META,
            phaseMessage = "動画情報を取得中…",
            progressPercent = 2,
          )
        app.repository.updateTask(task)
        updateNotification(task)
        downloadEngine.fetchMetadata(task.url, settings.allowCustomUrls).onSuccess { meta ->
          task =
            task.copy(
              videoId = meta.videoId,
              title = meta.title,
              uploader = meta.uploader,
              thumbnailUrl = meta.thumbnailUrl,
              durationSec = meta.durationSec,
              commentCount = meta.commentCount ?: task.commentCount,
              isGuestMode = meta.isGuestMode,
            )
          app.repository.updateTask(task)
        }
      }

      // 2. Download video via yt-dlp (+ optional aria2c with fallback)
      task =
        task.copy(
          status = TaskStatus.DOWNLOADING_VIDEO,
          phaseMessage =
            if (task.useAria2c) "動画をダウンロード中（aria2c）…" else "動画をダウンロード中…",
          progressPercent = 5,
        )
      app.repository.updateTask(task)
      updateNotification(task)

      var lastUiPush = 0L
      val videoRes =
        downloadEngine.downloadVideoMp4(
          url = task.url,
          workDir = workDir,
          videoId = task.videoId,
          quality = task.qualityPreset,
          useAria2c = task.useAria2c,
          settings = settings,
          templateArgs = task.templateArgs,
          processId = processId,
        ) { p ->
          val tail = appendLog(p.logLine)
          val now = System.currentTimeMillis()
          if (now - lastUiPush >= 400L || p.percent >= 99) {
            lastUiPush = now
            val mappedProgress =
              if (task.outputMode == OutputMode.WITH_COMMENTS) (5 + (p.percent * 0.45f).toInt())
              else (5 + (p.percent * 0.85f).toInt())
            val updated =
              task.copy(
                progressPercent = mappedProgress.coerceIn(5, 90),
                speedText = p.speedText,
                etaText = p.etaText,
                logTail = tail,
              )
            task = updated
            scope.launch {
              if (activeTaskId == updated.id && !updated.status.isTerminal) {
                app.repository.updateTask(updated)
                updateNotification(updated)
              }
            }
          }
        }

      val downloadedMp4 =
        videoRes.getOrElse { throw it }

      // 3. Download comments JSON if requested
      var commentsFile: File? = null
      var parsedComments: List<CommentItem> = emptyList()
      if (task.outputMode == OutputMode.WITH_COMMENTS || task.saveCommentsJson) {
        task =
          task.copy(
            status = TaskStatus.DOWNLOADING_COMMENTS,
            phaseMessage = "コメント JSON を取得中…",
            progressPercent = 52,
            speedText = "",
            etaText = "",
          )
        app.repository.updateTask(task)
        updateNotification(task)

        val cmtRes =
          downloadEngine.downloadCommentsJson(
            url = task.url,
            workDir = workDir,
            videoId = task.videoId,
            processId = "${processId}_cmt",
          ) { line ->
            task = task.copy(logTail = appendLog(line))
          }
        commentsFile = cmtRes.getOrNull()
        if (commentsFile != null && commentsFile.exists()) {
          parsedComments =
            runCatching { CommentItem.parseArray(commentsFile.readText(Charsets.UTF_8)) }
              .getOrDefault(emptyList())
          task =
            task.copy(
              commentCount = parsedComments.size,
              logTail = appendLog("コメント取得完了: ${parsedComments.size} 件"),
            )
          app.repository.updateTask(task)
        } else {
          task = task.copy(logTail = appendLog("コメント JSON が取得できませんでした（動画のみ保存します）"))
          app.repository.updateTask(task)
        }
      }

      // 4. Composite comments via Media3 Transformer if WITH_COMMENTS and comments exist
      var finalLocalMp4 = downloadedMp4
      if (task.outputMode == OutputMode.WITH_COMMENTS && parsedComments.isNotEmpty()) {
        val composited = File(workDir, "short_${task.videoId}_comments.mp4")
        val renderConfig = CommentRenderConfig.fromJsonString(task.renderConfigJson)
        task =
          task.copy(
            status = TaskStatus.RENDERING_COMMENTS,
            phaseMessage = "公式互換コメントを合成中（${parsedComments.size}件）…",
            progressPercent = 58,
          )
        app.repository.updateTask(task)
        updateNotification(task)

        val compRes =
          compositor.burnComments(
            inputVideo = downloadedMp4,
            outputVideo = composited,
            comments = parsedComments,
            renderConfig = renderConfig,
            onMetadataDetected = { meta ->
              val fpsLabel =
                if (meta.frameRate % 1f < 0.05f) "${meta.frameRate.toInt()}"
                else "%.2f".format(meta.frameRate)
              val updated =
                task.copy(
                  logTail =
                    appendLog(
                      "合成開始: ${meta.displayWidth}x${meta.displayHeight} @ ${fpsLabel}fps（回転 ${meta.rotationDegrees}°）"
                    )
                )
              task = updated
              scope.launch { app.repository.updateTask(updated) }
            },
          ) { pct ->
            val mapped = 58 + (pct * 0.34f).toInt()
            val updated =
              task.copy(
                progressPercent = mapped.coerceIn(58, 92),
                phaseMessage = "コメント合成中… ${pct}%",
              )
            task = updated
            scope.launch {
              if (activeTaskId == updated.id && !updated.status.isTerminal) {
                app.repository.updateTask(updated)
                updateNotification(updated)
              }
            }
          }
        finalLocalMp4 = compRes.getOrElse { throw it }
      }

      // 5. Export to Download/nico-dl/ via MediaStore
      task =
        task.copy(
          status = TaskStatus.SAVING,
          phaseMessage = "Download/nico-dl/ に保存中…",
          progressPercent = 94,
        )
      app.repository.updateTask(task)
      updateNotification(task)

      val suffix = if (task.outputMode == OutputMode.WITH_COMMENTS) "_comments" else ""
      val baseName =
        when (settings.filenameTemplate) {
          FilenameTemplate.SHORT_ID -> "short_${UrlParser.sanitizeFilename(task.videoId, 28)}"
          FilenameTemplate.SANITIZED_TITLE_ID ->
            "${UrlParser.sanitizeFilename(task.title, 48)}_${UrlParser.sanitizeFilename(task.videoId, 16)}"
        }
      val displayMp4Name = "${baseName}${suffix}.mp4"
      val exportMp4 =
        MediaStoreExporter.exportToDownloads(
          context = this,
          sourceFile = finalLocalMp4,
          displayName = displayMp4Name,
          mimeType = "video/mp4",
        ).getOrElse { throw it }

      var commentsJsonUri: String? = null
      if (task.saveCommentsJson && commentsFile != null && commentsFile.exists()) {
        val jsonName = "${baseName}.comments.json"
        MediaStoreExporter.exportToDownloads(
          context = this,
          sourceFile = commentsFile,
          displayName = jsonName,
          mimeType = "application/json",
        ).onSuccess { commentsJsonUri = it.contentUri.toString() }
      }

      task =
        task.copy(
          status = TaskStatus.COMPLETED,
          progressPercent = 100,
          speedText = "",
          etaText = "",
          phaseMessage = "保存完了（Download/nico-dl/）",
          outputContentUri = exportMp4.contentUri.toString(),
          commentsJsonUri = commentsJsonUri,
          outputFileName = exportMp4.displayName,
          outputSizeBytes = exportMp4.sizeBytes,
          outputResolution = exportMp4.resolution,
          errorMessage = null,
          logTail = appendLog("保存完了: ${exportMp4.displayName}"),
        )
      app.repository.updateTask(task)
    } catch (_: CancellationException) {
      app.repository.updateTask(
        task.copy(
          status = TaskStatus.CANCELLED,
          phaseMessage = "キャンセルしました",
          logTail = appendLog("ユーザーによりキャンセルされました"),
        )
      )
    } catch (e: Throwable) {
      val msg = e.message?.take(360) ?: "ダウンロードまたは合成に失敗しました"
      app.repository.updateTask(
        task.copy(
          status = TaskStatus.FAILED,
          phaseMessage = "失敗",
          errorMessage = msg,
          logTail = appendLog("ERROR: $msg"),
        )
      )
    } finally {
      runCatching { workDir.deleteRecursively() }
    }
  }

  private fun promoteToForeground(
    title: String,
    phase: String,
    progress: Int,
    indeterminate: Boolean,
    taskId: Long?,
  ) {
    val cancelIntent =
      if (taskId != null) {
        PendingIntent.getService(
          this,
          taskId.toInt(),
          Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL_TASK
            putExtra(EXTRA_TASK_ID, taskId)
          },
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      } else {
        null
      }
    val notif =
      NotificationHelper.buildDownloadNotification(
        context = this,
        title = title,
        phase = phase,
        progressPercent = progress,
        indeterminate = indeterminate,
        cancelIntent = cancelIntent,
      )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NotificationHelper.NOTIFICATION_ID_DOWNLOAD,
        notif,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
      )
    } else {
      startForeground(NotificationHelper.NOTIFICATION_ID_DOWNLOAD, notif)
    }
  }

  private fun updateNotification(task: DownloadTaskEntity) {
    if (!NotificationHelper.canPostNotifications(this)) return
    val cancelIntent =
      PendingIntent.getService(
        this,
        task.id.toInt(),
        Intent(this, DownloadService::class.java).apply {
          action = ACTION_CANCEL_TASK
          putExtra(EXTRA_TASK_ID, task.id)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val sub =
      buildString {
        append(task.phaseMessage)
        if (task.speedText.isNotBlank()) append(" • ${task.speedText}")
        if (task.etaText.isNotBlank()) append(" • 残 ${task.etaText}")
      }
    val notif =
      NotificationHelper.buildDownloadNotification(
        context = this,
        title = task.title.ifBlank { task.videoId },
        phase = sub,
        progressPercent = task.progressPercent,
        indeterminate = task.status == TaskStatus.FETCHING_META || task.status == TaskStatus.SAVING,
        cancelIntent = cancelIntent,
      )
    runCatching {
      NotificationManagerCompat.from(this)
        .notify(NotificationHelper.NOTIFICATION_ID_DOWNLOAD, notif)
    }
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    super.onDestroy()
    activeProcessId?.let { downloadEngine.cancelProcess(it) }
    compositor.cancel()
    scope.cancel()
  }
}
