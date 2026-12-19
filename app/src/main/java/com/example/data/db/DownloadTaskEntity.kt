package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.OutputMode
import com.example.data.model.QualityPreset
import com.example.data.model.TaskStatus

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val videoId: String,
  val url: String,
  val title: String,
  val uploader: String = "",
  val thumbnailUrl: String = "",
  val durationSec: Long = 0L,
  val outputMode: OutputMode = OutputMode.WITH_COMMENTS,
  val qualityPreset: QualityPreset = QualityPreset.P720,
  val useAria2c: Boolean = true,
  val saveCommentsJson: Boolean = false,
  val templateArgs: String = "",
  val templateName: String = "",
  val renderConfigJson: String = "{}",
  val status: TaskStatus = TaskStatus.QUEUED,
  val progressPercent: Int = 0,
  val speedText: String = "",
  val etaText: String = "",
  val phaseMessage: String = "待機中",
  val logTail: String = "",
  val errorMessage: String? = null,
  val commentCount: Int = 0,
  val outputContentUri: String? = null,
  val commentsJsonUri: String? = null,
  val outputFileName: String = "",
  val outputSizeBytes: Long = 0L,
  val outputResolution: String = "",
  val isGuestMode: Boolean = true,
  val createdAtMs: Long = System.currentTimeMillis(),
  val updatedAtMs: Long = System.currentTimeMillis(),
)
