package com.example.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

object MediaStoreExporter {
  const val SUBFOLDER_NAME = "nico-dl"
  private const val COPY_BUFFER_BYTES = 256 * 1024

  data class VideoFileMetadata(
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val frameRate: Float,
  ) {
    val displayWidth: Int
      get() = if (rotationDegrees == 90 || rotationDegrees == 270) height else width
    val displayHeight: Int
      get() = if (rotationDegrees == 90 || rotationDegrees == 270) width else height
  }

  data class ExportResult(
    val contentUri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val resolution: String,
  )

  fun readVideoMetadata(file: File): VideoFileMetadata {
    var width = 1280
    var height = 720
    var rotation = 0
    var retrieverFps = 0f

    val retriever = MediaMetadataRetriever()
    try {
      retriever.setDataSource(file.absolutePath)
      width =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
          ?: 1280
      height =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
          ?: 720
      rotation =
        (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            ?.toIntOrNull()
            ?: 0) % 360
      retrieverFps =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
          ?.toFloatOrNull()
          ?: 0f
    } catch (_: Exception) {
      // Keep fallback defaults
    } finally {
      runCatching { retriever.release() }
    }

    val (containerFps, measuredFps) = extractVideoFrameRates(file)
    val resolvedFps =
      when {
        // Prefer actual PTS sample rate if valid and container metadata is missing or disagrees markedly
        measuredFps in 10f..120f &&
          (containerFps !in 10f..120f || abs(measuredFps - containerFps) > 2f) ->
          snapStandardFrameRate(measuredFps)
        containerFps in 10f..120f -> containerFps
        measuredFps in 10f..120f -> snapStandardFrameRate(measuredFps)
        retrieverFps in 10f..120f -> retrieverFps
        else -> 30f
      }

    return VideoFileMetadata(
      width = width.coerceAtLeast(1),
      height = height.coerceAtLeast(1),
      rotationDegrees = if (rotation < 0) rotation + 360 else rotation,
      frameRate = resolvedFps,
    )
  }

  private fun extractVideoFrameRates(file: File): Pair<Float, Float> {
    val extractor = MediaExtractor()
    var containerFps = 0f
    var measuredFps = 0f
    try {
      extractor.setDataSource(file.absolutePath)
      var videoTrackIndex = -1
      for (i in 0 until extractor.trackCount) {
        val format = extractor.getTrackFormat(i)
        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime.startsWith("video/")) {
          videoTrackIndex = i
          containerFps = readFormatFrameRate(format)
          break
        }
      }
      if (videoTrackIndex >= 0) {
        extractor.selectTrack(videoTrackIndex)
        val timestamps = ArrayList<Long>(180)
        while (timestamps.size < 180) {
          val pts = extractor.sampleTime
          if (pts < 0L) break
          timestamps.add(pts)
          if (!extractor.advance()) break
        }
        if (timestamps.size >= 4) {
          timestamps.sort()
          val deltas = ArrayList<Long>(timestamps.size - 1)
          for (i in 1 until timestamps.size) {
            val d = timestamps[i] - timestamps[i - 1]
            if (d in 4_000L..200_000L) deltas.add(d)
          }
          if (deltas.isNotEmpty()) {
            deltas.sort()
            val medianUs = deltas[deltas.size / 2]
            if (medianUs > 0L) {
              measuredFps = (1_000_000.0 / medianUs.toDouble()).toFloat()
            }
          }
        }
      }
    } catch (_: Exception) {
      // Ignore probe failures
    } finally {
      runCatching { extractor.release() }
    }
    return containerFps to measuredFps
  }

  private fun readFormatFrameRate(format: MediaFormat): Float {
    if (!format.containsKey(MediaFormat.KEY_FRAME_RATE)) return 0f
    return runCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }
      .recoverCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
      .getOrDefault(0f)
  }

  private fun snapStandardFrameRate(rawFps: Float): Float {
    val standards = floatArrayOf(23.976f, 24f, 25f, 29.97f, 30f, 48f, 50f, 59.94f, 60f, 90f, 120f)
    for (std in standards) {
      if (abs(rawFps - std) <= 0.4f) return std
    }
    return rawFps.roundToInt().toFloat().coerceIn(10f, 120f)
  }

  fun readVideoResolution(file: File): Pair<Int, Int> {
    val meta = readVideoMetadata(file)
    return meta.displayWidth to meta.displayHeight
  }

  fun exportToDownloads(
    context: Context,
    sourceFile: File,
    displayName: String,
    mimeType: String,
  ): Result<ExportResult> {
    return try {
      val (w, h) =
        if (mimeType.startsWith("video/")) readVideoResolution(sourceFile) else (0 to 0)
      val resolutionStr = if (w > 0 && h > 0) "${w}x${h}" else ""

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values =
          ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(
              MediaStore.Downloads.RELATIVE_PATH,
              "${Environment.DIRECTORY_DOWNLOADS}/$SUBFOLDER_NAME",
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
          }
        val resolver = context.contentResolver
        val uri =
          resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return Result.failure(IllegalStateException("MediaStore への登録に失敗しました"))
        try {
          resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(sourceFile).use { input -> input.copyTo(out, bufferSize = COPY_BUFFER_BYTES) }
          } ?: error("出力ストリームを開けませんでした")

          val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
          resolver.update(uri, doneValues, null, null)
        } catch (e: Throwable) {
          runCatching { resolver.delete(uri, null, null) }
          throw e
        }

        Result.success(
          ExportResult(
            contentUri = uri,
            displayName = displayName,
            sizeBytes = sourceFile.length(),
            resolution = resolutionStr,
          )
        )
      } else {
        @Suppress("DEPRECATION")
        val downloadsDir =
          File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            SUBFOLDER_NAME,
          ).apply { mkdirs() }
        val target = File(downloadsDir, displayName)
        FileInputStream(sourceFile).use { input ->
          FileOutputStream(target).use { output -> input.copyTo(output, bufferSize = COPY_BUFFER_BYTES) }
        }
        Result.success(
          ExportResult(
            contentUri = Uri.fromFile(target),
            displayName = displayName,
            sizeBytes = target.length(),
            resolution = resolutionStr,
          )
        )
      }
    } catch (e: Throwable) {
      Result.failure(e)
    }
  }

  fun deleteExportedFile(context: Context, uriString: String?): Boolean {
    if (uriString.isNullOrBlank()) return false
    return runCatching {
      val uri = Uri.parse(uriString)
      if (uri.scheme == "file") {
        val f = File(uri.path ?: return false)
        !f.exists() || f.delete()
      } else {
        context.contentResolver.delete(uri, null, null) > 0
      }
    }.getOrDefault(false)
  }
}
