package com.example.download

import android.content.Context
import android.graphics.Canvas
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.comments.NiconiCommentRenderer
import com.example.data.model.CommentItem
import com.example.data.model.CommentRenderConfig
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

class VideoCompositor(private val context: Context) {
  @Volatile private var activeTransformer: Transformer? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  private val cancelEpoch = AtomicLong(0L)

  // Accessed only on the main thread.
  private var activeContinuation: CancellableContinuation<File>? = null
  private var activeOutputVideo: File? = null
  private var activePollRunnable: Runnable? = null

  @OptIn(UnstableApi::class)
  suspend fun burnComments(
    inputVideo: File,
    outputVideo: File,
    comments: List<CommentItem>,
    renderConfig: CommentRenderConfig,
    onMetadataDetected: (MediaStoreExporter.VideoFileMetadata) -> Unit = {},
    onProgress: (Int) -> Unit,
  ): Result<File> {
    val startEpoch = cancelEpoch.get()
    if (outputVideo.exists()) outputVideo.delete()
    val metadata = MediaStoreExporter.readVideoMetadata(inputVideo)
    onMetadataDetected(metadata)

    val renderer = NiconiCommentRenderer(comments, renderConfig)
    val sourceFps = metadata.frameRate.takeIf { it.isFinite() && it in 10f..120f } ?: 30f
    val targetOperatingRate = sourceFps.roundToInt().coerceIn(10, 120)

    // CanvasOverlay matches the actual post-rotation frame size and manages bitmap lifecycle safely.
    val dynamicOverlay =
      object : CanvasOverlay(/* useInputFrameSize = */ true) {
        override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
          val currentMs = (presentationTimeUs / 1000.0).coerceAtLeast(0.0)
          renderer.drawFrame(
            canvas = canvas,
            videoWidth = canvas.width,
            videoHeight = canvas.height,
            currentMs = currentMs,
            clearBeforeDraw = true,
          )
        }
      }

    val overlayEffect = OverlayEffect(listOf(dynamicOverlay))
    val mediaItem = MediaItem.fromUri(Uri.fromFile(inputVideo))
    val editedItem =
      EditedMediaItem.Builder(mediaItem)
        .setEffects(Effects(emptyList(), listOf(overlayEffect)))
        .build()

    // Preserve the source video's real frame rate (avoiding 24/30fps mismatch on HLS/VFR MP4s).
    val encoderSettings =
      VideoEncoderSettings.Builder()
        .setEncoderPerformanceParameters(targetOperatingRate, /* priority = */ 0)
        .setiFrameIntervalSeconds(2f)
        .build()
    val baseEncoderFactory =
      DefaultEncoderFactory.Builder(context)
        .setRequestedVideoEncoderSettings(encoderSettings)
        .setEnableFallback(true)
        .build()
    val fpsPreservingFactory =
      object : Codec.EncoderFactory {
        override fun createForAudioEncoding(format: Format): Codec =
          baseEncoderFactory.createForAudioEncoding(format)

        override fun createForVideoEncoding(format: Format): Codec {
          val effectiveFps =
            if (format.frameRate <= 0f || abs(format.frameRate - sourceFps) > 2f) {
              sourceFps
            } else {
              format.frameRate
            }
          return baseEncoderFactory.createForVideoEncoding(
            format.buildUpon().setFrameRate(effectiveFps).build()
          )
        }

        override fun audioNeedsEncoding(): Boolean = baseEncoderFactory.audioNeedsEncoding()

        override fun videoNeedsEncoding(): Boolean = baseEncoderFactory.videoNeedsEncoding()
      }

    return try {
      suspendCancellableCoroutine<File> { cont ->
        val progressHolder = ProgressHolder()
        var pollRunnable: Runnable? = null
        var localTransformer: Transformer? = null

        // Cleanup for this invocation only; a stale listener from an earlier/cancelled run must
        // never clear state that belongs to a newer run.
        fun clearActive(owner: Transformer?) {
          if (activeContinuation !== cont) return
          val ownerTransformer = owner ?: localTransformer
          if (ownerTransformer != null && activeTransformer !== ownerTransformer) return
          activeTransformer = null
          activeContinuation = null
          if (activeOutputVideo === outputVideo) activeOutputVideo = null
          pollRunnable?.let { mainHandler.removeCallbacks(it) }
          if (activePollRunnable === pollRunnable) activePollRunnable = null
        }

        val listener =
          object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
              clearActive(localTransformer)
              if (cont.isActive) cont.resume(outputVideo)
            }

            override fun onError(
              composition: Composition,
              exportResult: ExportResult,
              exportException: ExportException,
            ) {
              clearActive(localTransformer)
              runCatching { if (outputVideo.exists()) outputVideo.delete() }
              if (cont.isActive) cont.resumeWithException(exportException)
            }
          }

        mainHandler.post {
          if (!cont.isActive) return@post
          if (cancelEpoch.get() != startEpoch) {
            runCatching { if (outputVideo.exists()) outputVideo.delete() }
            cont.resumeWithException(CancellationException("ユーザーによりキャンセルされました"))
            return@post
          }
          try {
            val transformer =
              Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(fpsPreservingFactory)
                .addListener(listener)
                .build()
            localTransformer = transformer
            activeTransformer = transformer
            activeContinuation = cont
            activeOutputVideo = outputVideo
            transformer.start(editedItem, outputVideo.absolutePath)
            // The listener may complete/fail synchronously during start(); don't arm polling then.
            if (activeTransformer !== transformer) return@post

            val runnable =
              object : Runnable {
                override fun run() {
                  if (activeTransformer !== transformer) return
                  val state = transformer.getProgress(progressHolder)
                  if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(progressHolder.progress.coerceIn(0, 100))
                  }
                  if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                    mainHandler.postDelayed(this, 400L)
                  }
                }
              }
            pollRunnable = runnable
            activePollRunnable = runnable
            mainHandler.postDelayed(runnable, 300L)
          } catch (e: Throwable) {
            clearActive(null)
            runCatching { if (outputVideo.exists()) outputVideo.delete() }
            if (cont.isActive) cont.resumeWithException(e)
          }
        }

        cont.invokeOnCancellation {
          mainHandler.post {
            val transformer = localTransformer
            if (transformer != null && activeTransformer === transformer) {
              activeTransformer = null
              runCatching { transformer.cancel() }
            }
            if (activeContinuation === cont) {
              activeContinuation = null
              if (activeOutputVideo === outputVideo) activeOutputVideo = null
              runCatching { if (outputVideo.exists()) outputVideo.delete() }
            }
            if (activePollRunnable === pollRunnable) {
              pollRunnable?.let { mainHandler.removeCallbacks(it) }
              activePollRunnable = null
            }
          }
        }
      }
      Result.success(outputVideo)
    } catch (e: CancellationException) {
      runCatching { if (outputVideo.exists()) outputVideo.delete() }
      throw e
    } catch (e: Throwable) {
      runCatching { if (outputVideo.exists()) outputVideo.delete() }
      Result.failure(e)
    }
  }

  /**
   * Cancels any in-flight export and completes the pending [burnComments] continuation with a
   * [CancellationException], so callers never hang on a stopped Transformer.
   */
  @OptIn(UnstableApi::class)
  fun cancel() {
    cancelEpoch.incrementAndGet()
    mainHandler.post {
      val transformer = activeTransformer
      val output = activeOutputVideo
      val cont = activeContinuation
      activeTransformer = null
      activeContinuation = null
      activeOutputVideo = null
      activePollRunnable?.let { mainHandler.removeCallbacks(it) }
      activePollRunnable = null
      // Resume first so a synchronous listener callback from cancel() cannot win the race.
      if (cont != null && cont.isActive) {
        cont.resumeWithException(CancellationException("ユーザーによりキャンセルされました"))
      }
      runCatching { transformer?.cancel() }
      if (output != null) runCatching { if (output.exists()) output.delete() }
    }
  }
}
