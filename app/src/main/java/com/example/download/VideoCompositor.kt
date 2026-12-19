package com.example.download

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.comments.NiconiCommentRenderer
import com.example.data.model.CommentItem
import com.example.data.model.CommentRenderConfig
import java.io.File
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class VideoCompositor(private val context: Context) {
  @Volatile private var activeTransformer: Transformer? = null
  private val mainHandler = Handler(Looper.getMainLooper())

  @OptIn(UnstableApi::class)
  suspend fun burnComments(
    inputVideo: File,
    outputVideo: File,
    comments: List<CommentItem>,
    renderConfig: CommentRenderConfig,
    onProgress: (Int) -> Unit,
  ): Result<File> {
    if (outputVideo.exists()) outputVideo.delete()
    val (videoWidth, videoHeight) = MediaStoreExporter.readVideoResolution(inputVideo)
    val renderer = NiconiCommentRenderer(comments, renderConfig)
    val frameBitmap = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888)
    val frameCanvas = Canvas(frameBitmap)

    val dynamicOverlay =
      object : BitmapOverlay() {
        override fun getBitmap(presentationTimeUs: Long): Bitmap {
          val currentMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
          renderer.drawFrame(frameCanvas, videoWidth, videoHeight, currentMs)
          return frameBitmap
        }
      }

    val overlayEffect = OverlayEffect(listOf(dynamicOverlay))
    val mediaItem = MediaItem.fromUri(Uri.fromFile(inputVideo))
    val editedItem =
      EditedMediaItem.Builder(mediaItem)
        .setEffects(Effects(emptyList(), listOf(overlayEffect)))
        .build()

    return try {
      suspendCancellableCoroutine<File> { cont ->
        val progressHolder = ProgressHolder()
        var pollRunnable: Runnable? = null

        val listener =
          object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
              pollRunnable?.let { mainHandler.removeCallbacks(it) }
              activeTransformer = null
              frameBitmap.recycle()
              if (cont.isActive) cont.resume(outputVideo)
            }

            override fun onError(
              composition: Composition,
              exportResult: ExportResult,
              exportException: ExportException,
            ) {
              pollRunnable?.let { mainHandler.removeCallbacks(it) }
              activeTransformer = null
              frameBitmap.recycle()
              if (cont.isActive) cont.resumeWithException(exportException)
            }
          }

        mainHandler.post {
          if (!cont.isActive) {
            frameBitmap.recycle()
            return@post
          }
          try {
            val transformer =
              Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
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
            frameBitmap.recycle()
            if (cont.isActive) cont.resumeWithException(e)
          }
        }

        cont.invokeOnCancellation {
          cancelActive(cont)
          pollRunnable?.let { mainHandler.removeCallbacks(it) }
        }
      }
      Result.success(outputVideo)
    } catch (e: Throwable) {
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
  private fun cancelActive(@Suppress("UNUSED_PARAMETER") cont: CancellableContinuation<File>) {
    cancel()
  }
}
