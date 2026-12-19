package com.example.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object MediaStoreExporter {
  const val SUBFOLDER_NAME = "nico-dlp"

  data class ExportResult(
    val contentUri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val resolution: String,
  )

  fun readVideoResolution(file: File): Pair<Int, Int> {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
      val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
      w to h
    } catch (_: Exception) {
      1280 to 720
    } finally {
      runCatching { retriever.release() }
    }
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
            FileInputStream(sourceFile).use { input -> input.copyTo(out, bufferSize = 64 * 1024) }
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
          FileOutputStream(target).use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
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
