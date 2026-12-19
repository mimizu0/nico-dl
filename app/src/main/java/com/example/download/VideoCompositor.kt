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
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

class VideoCompositor(private val context: Context) {
  @Volatile private var activeTransformer: Transformer? = null
  private val mainHandler = Handler(Looper.getMainLooper())

  @OptIn(UnstableApi::class)
  suspend fun burnComments(
    inputVideo: File,
    outputVideo: File,
    comments: List<CommentItem>,
    renderConfig: CommentRenderConfig,
    onMetadataDetected: (MediaStoreExporter.VideoFileMetadata) -> Unit = {},
    onProgress: (Int) -> Unit,
  ): Result<File> {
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

        val listener =
          object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
              pollRunnable?.let { mainHandler.removeCallbacks(it) }
              activeTransformer = null
              if (cont.isActive) cont.resume(outputVideo)
            }

            override fun onError(
              composition: Composition,
              exportResult: ExportResult,
              exportException: ExportException,
            ) {
              pollRunnable?.let { mainHandler.removeCallbacks(it) }
              activeTransformer = null
              runCatching { if (outputVideo.exists()) outputVideo.delete() }
              if (cont.isActive) cont.resumeWithException(exportException)
            }
          }

        mainHandler.post {
          if (!cont.isActive) return@post
          try {
            val transformer =
              Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(fpsPreservingFactory)
                .addListener(listener)
                .build()
            activeTransformer = transformer
            transformer.start(editedItem, outputVideo.absolutePath)

            val runnable =
              object : Runnable {
                override fun run() {
                  val t = activeTransformer ?: return
                  val state = t.getProgress(progressHolder)
                  if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(progressHolder.progress.coerceIn(0, 100))
                  }
                  if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                    mainHandler.postDelayed(this, 400L)
                  }
                }
              }
            pollRunnable = runnable
            mainHandler.postDelayed(runnable, 300L)
          } catch (e: Throwable) {
            activeTransformer = null
            runCatching { if (outputVideo.exists()) outputVideo.delete() }
            if (cont.isActive) cont.resumeWithException(e)
          }
        }

        cont.invokeOnCancellation {
          cancelActive(cont, outputVideo)
          pollRunnable?.let { mainHandler.removeCallbacks(it) }
        }
      }
      Result.success(outputVideo)
    } catch (e: Throwable) {
      runCatching { if (outputVideo.exists()) outputVideo.delete() }
      Result.failure(e)
    }
  }

  @OptIn(UnstableApi::class)
  fun cancel() {
    mainHandler.post {
      runCatching { activeTransformer?.cancel() }
      activeTransformer = null
    }
  }

  @OptIn(UnstableApi::class)
  private fun cancelActive(
    @Suppress("UNUSED_PARAMETER") cont: CancellableContinuation<File>,
    outputVideo: File,
  ) {
    mainHandler.post {
      runCatching { activeTransformer?.cancel() }
      activeTransformer = null
      runCatching { if (outputVideo.exists()) outputVideo.delete() }
    }
  }
}
