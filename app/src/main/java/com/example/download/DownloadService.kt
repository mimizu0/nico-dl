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
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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

  private sealed interface TaskWrite {
    data class Progress(val task: DownloadTaskEntity) : TaskWrite

    data class Phase(val task: DownloadTaskEntity, val ack: CompletableDeferred<Unit>) : TaskWrite

    data class Cancel(val taskId: Long) : TaskWrite
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val updateChannel = Channel<TaskWrite>(Channel.BUFFERED)
  private val stateLock = Any()

  // Guarded by stateLock
  private var workerRunning = false
  private var restartRequested = false
  private var latestStartId = 0
  private val cancelledQueuedIds = mutableSetOf<Long>()

  @Volatile private var activeTaskId: Long? = null
  @Volatile private var activeProcessId: String? = null
  @Volatile private var cancelRequested: Boolean = false
  @Volatile private var progressSinkTaskId: Long? = null

  private lateinit var downloadEngine: DownloadEngine
  private lateinit var compositor: VideoCompositor

  override fun onCreate() {
    super.onCreate()
    NotificationHelper.ensureChannels(this)
    val app = application as NicoDlpApplication
    downloadEngine = DownloadEngine(this, app.settingsStore, app.engineManager::getPluginBinaryPath)
    compositor = VideoCompositor(this)
    scope.launch { consumeTaskWrites() }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_CANCEL_TASK -> {
        promoteToForeground("キャンセル処理中…", "キャンセルしています", 0, true, null)
        val targetId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        if (targetId == -1L) {
          requestCancelActive()
        } else {
          requestCancelTask(targetId)
        }
        ensureProcessing(startId)
      }
      else -> {
        promoteToForeground("キューを確認中…", "準備中", 0, true, null)
        ensureProcessing(startId)
      }
    }
    return START_NOT_STICKY
  }

  /** Single writer for all task DB/notification updates so older updates never overwrite newer ones. */
  private suspend fun consumeTaskWrites() {
    val app = application as NicoDlpApplication
    for (write in updateChannel) {
      when (write) {
        is TaskWrite.Progress -> {
          if (progressSinkTaskId == write.task.id && !write.task.status.isTerminal) {
            runCatching {
              app.repository.updateTask(write.task)
              updateNotification(write.task)
            }
          }
        }
        is TaskWrite.Phase -> {
          try {
            app.repository.updateTask(write.task)
            updateNotification(write.task)
            write.ack.complete(Unit)
          } catch (e: CancellationException) {
            write.ack.completeExceptionally(e)
            throw e
          } catch (e: Throwable) {
            write.ack.completeExceptionally(e)
          }
        }
        is TaskWrite.Cancel -> {
          runCatching {
            val current = app.repository.getTaskById(write.taskId)
            if (current != null && !current.status.isTerminal) {
              val cancelled =
                current.copy(
                  status = TaskStatus.CANCELLED,
                  phaseMessage = "キャンセルしました",
                  speedText = "",
                  etaText = "",
                )
              app.repository.updateTask(cancelled)
              updateNotification(cancelled)
            }
          }
          synchronized(stateLock) { cancelledQueuedIds.remove(write.taskId) }
        }
      }
    }
  }

  /**
   * Requests cancellation without cancelling the worker coroutine itself. The active download
   * process/transformer is stopped and the worker observes [cancelRequested] at the next boundary,
   * writes CANCELLED, and continues with the next queued task.
   */
  private fun requestCancelActive() {
    var processToKill: String? = null
    var shouldCancel = false
    synchronized(stateLock) {
      if (activeTaskId != null) {
        cancelRequested = true
        progressSinkTaskId = null
        processToKill = activeProcessId
        shouldCancel = true
      }
    }
    if (shouldCancel) {
      processToKill?.let { downloadEngine.cancelProcess(it) }
      compositor.cancel()
    }
  }

  private fun requestCancelTask(targetId: Long) {
    var processToKill: String? = null
    var activeCancelled = false
    synchronized(stateLock) {
      if (activeTaskId == targetId) {
        cancelRequested = true
        progressSinkTaskId = null
        processToKill = activeProcessId
        activeCancelled = true
      } else {
        // Worker may have fetched this task already; claim() checks this set before starting it.
        cancelledQueuedIds.add(targetId)
      }
    }
    if (activeCancelled) {
      processToKill?.let { downloadEngine.cancelProcess(it) }
      compositor.cancel()
    }
    scope.launch { updateChannel.send(TaskWrite.Cancel(targetId)) }
  }

  private fun ensureProcessing(startId: Int) {
    var launchWorker = false
    synchronized(stateLock) {
      latestStartId = startId
      if (workerRunning) {
        // Ask the running worker to re-check the queue before it exits.
        restartRequested = true
      } else {
        workerRunning = true
        restartRequested = false
        launchWorker = true
      }
    }
    if (launchWorker) {
      scope.launch { runWorkerLoop() }
    }
  }

  private suspend fun runWorkerLoop() {
    val app = application as NicoDlpApplication
    var stopStartId: Int? = null
    try {
      loop@ while (true) {
        while (true) {
          val next = app.repository.getNextQueuedTask() ?: break
          val claimed = synchronized(stateLock) {
            if (cancelledQueuedIds.contains(next.id)) {
              false
            } else {
              activeTaskId = next.id
              cancelRequested = false
              progressSinkTaskId = next.id
              true
            }
          }
          if (!claimed) {
            // The queued-cancel DB write is in flight; wait briefly so the row leaves QUEUED.
            delay(25L)
            continue
          }
          try {
            processSingleTask(app, next)
          } finally {
            synchronized(stateLock) {
              activeTaskId = null
              activeProcessId = null
              cancelRequested = false
              progressSinkTaskId = null
            }
          }
        }

        val shouldContinue = synchronized(stateLock) {
          if (restartRequested) {
            restartRequested = false
            true
          } else {
            workerRunning = false
            stopStartId = latestStartId
            false
          }
        }
        if (!shouldContinue) break@loop
      }
    } catch (t: Throwable) {
      synchronized(stateLock) {
        if (workerRunning) {
          workerRunning = false
          stopStartId = latestStartId
        }
      }
      if (t is CancellationException) throw t
    } finally {
      stopStartId?.let { id ->
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(id)
      }
    }
  }

  private suspend fun writeTaskPhase(task: DownloadTaskEntity) {
    val ack = CompletableDeferred<Unit>()
    updateChannel.send(TaskWrite.Phase(task, ack))
    ack.await()
  }

  private suspend fun processSingleTask(app: NicoDlpApplication, initialTask: DownloadTaskEntity) {
    val workDir = File(cacheDir, "task_${initialTask.id}").apply {
      deleteRecursively()
      mkdirs()
    }
    val logBuffer = ArrayDeque<String>()
    val latestTask = AtomicReference(initialTask)

    fun appendLog(line: String): String =
      synchronized(logBuffer) {
        if (line.isNotBlank()) {
          logBuffer.addLast(line.take(240))
          while (logBuffer.size > 40) logBuffer.removeFirst()
        }
        logBuffer.joinToString("\n")
      }

    suspend fun commitPhase(transform: (DownloadTaskEntity) -> DownloadTaskEntity): DownloadTaskEntity {
      val updated = latestTask.updateAndGet(transform)
      writeTaskPhase(updated)
      return updated
    }

    fun queueProgress(updated: DownloadTaskEntity) {
      // Conflated-ish progress: drop when the writer queue is saturated instead of building a backlog.
      updateChannel.trySend(TaskWrite.Progress(updated))
    }

    fun checkCancelled() {
      if (cancelRequested) throw CancellationException("ユーザーによりキャンセルされました")
    }

    val isCancelled = { cancelRequested }

    try {
      // Ensure runtime is ready
      app.engineManager.initializeRuntime(installLatestYtDlp = false)
      checkCancelled()
      val settings = app.settingsStore.getCurrentSettings()
      val processId = "dl_${initialTask.id}_${System.currentTimeMillis()}"
      synchronized(stateLock) { activeProcessId = processId }
      checkCancelled()

      // 1. Fetch/refresh metadata if title is bare ID
      val startTask = latestTask.get()
      if (startTask.title.isBlank() || startTask.title == startTask.videoId) {
        commitPhase {
          it.copy(
            status = TaskStatus.FETCHING_META,
            phaseMessage = "動画情報を取得中…",
            progressPercent = 2,
          )
        }
        val metaRes =
          downloadEngine.fetchMetadata(
            rawInput = startTask.url,
            allowCustomUrls = settings.allowCustomUrls,
            processId = processId,
            isCancelled = isCancelled,
          )
        checkCancelled()
        metaRes.onSuccess { meta ->
          commitPhase { current ->
            current.copy(
              videoId = meta.videoId,
              title = meta.title,
              uploader = meta.uploader,
              thumbnailUrl = meta.thumbnailUrl,
              durationSec = meta.durationSec,
              commentCount = meta.commentCount ?: current.commentCount,
              isGuestMode = meta.isGuestMode,
            )
          }
        }
      }

      // 2. Download video via yt-dlp (+ optional aria2c with fallback)
      val downloadTask =
        commitPhase {
          it.copy(
            status = TaskStatus.DOWNLOADING_VIDEO,
            phaseMessage =
              if (it.useAria2c) "動画をダウンロード中（aria2c）…" else "動画をダウンロード中…",
            progressPercent = 5,
            speedText = "",
            etaText = "",
          )
        }

      var lastUiPush = 0L
      val videoRes =
        downloadEngine.downloadVideoMp4(
          url = downloadTask.url,
          workDir = workDir,
          videoId = downloadTask.videoId,
          quality = downloadTask.qualityPreset,
          useAria2c = downloadTask.useAria2c,
          settings = settings,
          templateArgs = downloadTask.templateArgs,
          processId = processId,
          isCancelled = isCancelled,
        ) { p ->
          val tail = appendLog(p.logLine)
          val now = System.currentTimeMillis()
          if (now - lastUiPush >= 400L) {
            lastUiPush = now
            val updated = latestTask.updateAndGet { current ->
              val mappedProgress =
                if (current.outputMode == OutputMode.WITH_COMMENTS) (5 + (p.percent * 0.45f).toInt())
                else (5 + (p.percent * 0.85f).toInt())
              current.copy(
                progressPercent = mappedProgress.coerceIn(5, 90),
                speedText = p.speedText,
                etaText = p.etaText,
                logTail = tail,
              )
            }
            queueProgress(updated)
          } else {
            latestTask.updateAndGet { it.copy(logTail = tail) }
          }
        }

      checkCancelled()
      val downloadedMp4 = videoRes.getOrElse { throw it }

      // 3. Download comments JSON if requested
      var commentsFile: File? = null
      var parsedComments: List<CommentItem> = emptyList()
      val commentTask = latestTask.get()
      if (commentTask.outputMode == OutputMode.WITH_COMMENTS || commentTask.saveCommentsJson) {
        commitPhase {
          it.copy(
            status = TaskStatus.DOWNLOADING_COMMENTS,
            phaseMessage = "コメント JSON を取得中…",
            progressPercent = 52,
            speedText = "",
            etaText = "",
          )
        }

        val cmtRes =
          downloadEngine.downloadCommentsJson(
            url = commentTask.url,
            workDir = workDir,
            videoId = commentTask.videoId,
            processId = "${processId}_cmt",
            isCancelled = isCancelled,
          ) { line ->
            latestTask.updateAndGet { it.copy(logTail = appendLog(line)) }
          }
        checkCancelled()
        commentsFile = cmtRes.getOrNull()
        if (commentsFile != null && commentsFile.exists()) {
          parsedComments =
            runCatching { CommentItem.parseArray(commentsFile.readText(Charsets.UTF_8)) }
              .getOrDefault(emptyList())
          val fetchedLine = appendLog("コメント取得完了: ${parsedComments.size} 件")
          commitPhase { it.copy(commentCount = parsedComments.size, logTail = fetchedLine) }
        } else {
          val missingLine = appendLog("コメント JSON が取得できませんでした（動画のみ保存します）")
          commitPhase { it.copy(logTail = missingLine) }
        }
      }

      // 4. Composite comments via Media3 Transformer if WITH_COMMENTS and comments exist
      var finalLocalMp4 = downloadedMp4
      val renderTask = latestTask.get()
      if (renderTask.outputMode == OutputMode.WITH_COMMENTS && parsedComments.isNotEmpty()) {
        val composited = File(workDir, "short_${renderTask.videoId}_comments.mp4")
        val renderConfig = CommentRenderConfig.fromJsonString(renderTask.renderConfigJson)
        commitPhase {
          it.copy(
            status = TaskStatus.RENDERING_COMMENTS,
            phaseMessage = "公式互換コメントを合成中（${parsedComments.size}件）…",
            progressPercent = 58,
          )
        }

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
              val metaLine =
                appendLog(
                  "合成開始: ${meta.displayWidth}x${meta.displayHeight} @ ${fpsLabel}fps（回転 ${meta.rotationDegrees}°）"
                )
              latestTask.updateAndGet { it.copy(logTail = metaLine) }
            },
          ) { pct ->
            val updated = latestTask.updateAndGet {
              val mapped = 58 + (pct * 0.34f).toInt()
              it.copy(
                progressPercent = mapped.coerceIn(58, 92),
                phaseMessage = "コメント合成中… ${pct}%",
              )
            }
            queueProgress(updated)
          }
        checkCancelled()
        finalLocalMp4 = compRes.getOrElse { throw it }
      }

      // 5. Export to Download/nico-dl/ via MediaStore
      checkCancelled()
      commitPhase {
        it.copy(
          status = TaskStatus.SAVING,
          phaseMessage = "Download/nico-dl/ に保存中…",
          progressPercent = 94,
        )
      }

      val exportTask = latestTask.get()
      val suffix = if (exportTask.outputMode == OutputMode.WITH_COMMENTS) "_comments" else ""
      val baseName =
        when (settings.filenameTemplate) {
          FilenameTemplate.SHORT_ID -> "short_${UrlParser.sanitizeFilename(exportTask.videoId, 28)}"
          FilenameTemplate.SANITIZED_TITLE_ID ->
            "${UrlParser.sanitizeFilename(exportTask.title, 48)}_${UrlParser.sanitizeFilename(exportTask.videoId, 16)}"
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
      if (exportTask.saveCommentsJson && commentsFile != null && commentsFile.exists()) {
        val jsonName = "${baseName}.comments.json"
        MediaStoreExporter.exportToDownloads(
          context = this,
          sourceFile = commentsFile,
          displayName = jsonName,
          mimeType = "application/json",
        ).onSuccess { commentsJsonUri = it.contentUri.toString() }
      }

      checkCancelled()
      val completedLine = appendLog("保存完了: ${exportMp4.displayName}")
      commitPhase {
        it.copy(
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
          logTail = completedLine,
        )
      }
    } catch (e: CancellationException) {
      val cancelLine = appendLog("ユーザーによりキャンセルされました")
      val cancelled = latestTask.updateAndGet {
        it.copy(
          status = TaskStatus.CANCELLED,
          phaseMessage = "キャンセルしました",
          speedText = "",
          etaText = "",
          logTail = cancelLine,
        )
      }
      runCatching { writeTaskPhase(cancelled) }
    } catch (e: Throwable) {
      if (cancelRequested) {
        val cancelLine = appendLog("ユーザーによりキャンセルされました")
        val cancelled = latestTask.updateAndGet {
          it.copy(
            status = TaskStatus.CANCELLED,
            phaseMessage = "キャンセルしました",
            speedText = "",
            etaText = "",
            logTail = cancelLine,
          )
        }
        runCatching { writeTaskPhase(cancelled) }
      } else {
        val msg = e.message?.take(360) ?: "ダウンロードまたは合成に失敗しました"
        val errLine = appendLog("ERROR: $msg")
        val failed = latestTask.updateAndGet {
          it.copy(
            status = TaskStatus.FAILED,
            phaseMessage = "失敗",
            errorMessage = msg,
            speedText = "",
            etaText = "",
            logTail = errLine,
          )
        }
        runCatching { writeTaskPhase(failed) }
      }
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
    updateChannel.close()
    scope.cancel()
  }
}
