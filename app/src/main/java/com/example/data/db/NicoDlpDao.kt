package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NicoDlpDao {
  @Query("SELECT * FROM download_tasks ORDER BY createdAtMs DESC")
  fun observeAllTasks(): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE status = 'COMPLETED' ORDER BY updatedAtMs DESC")
  fun observeCompletedTasks(): Flow<List<DownloadTaskEntity>>

  @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
  suspend fun getTaskById(id: Long): DownloadTaskEntity?

  @Query("SELECT * FROM download_tasks WHERE status = 'QUEUED' ORDER BY createdAtMs ASC LIMIT 1")
  suspend fun getNextQueuedTask(): DownloadTaskEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertTask(task: DownloadTaskEntity): Long

  @Update
  suspend fun updateTask(task: DownloadTaskEntity)

  @Query("DELETE FROM download_tasks WHERE id = :id")
  suspend fun deleteTaskById(id: Long)

  @Query("DELETE FROM download_tasks WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
  suspend fun clearFinishedTasks()

  @Query(
    """
    UPDATE download_tasks
    SET status = 'CANCELLED', phaseMessage = '中断されました（再試行可）', updatedAtMs = :nowMs
    WHERE status IN ('FETCHING_META', 'DOWNLOADING_VIDEO', 'DOWNLOADING_COMMENTS', 'RENDERING_COMMENTS', 'SAVING')
    """
  )
  suspend fun markStaleRunningTasksCancelled(nowMs: Long)

  @Query("SELECT * FROM command_templates ORDER BY updatedAtMs DESC")
  fun observeTemplates(): Flow<List<CommandTemplateEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertTemplate(template: CommandTemplateEntity): Long

  @Query("DELETE FROM command_templates WHERE id = :id")
  suspend fun deleteTemplateById(id: Long)
}
