package com.example.data.db

import kotlinx.coroutines.flow.Flow

class NicoDlpRepository(private val dao: NicoDlpDao) {
  val allTasks: Flow<List<DownloadTaskEntity>> = dao.observeAllTasks()
  val completedTasks: Flow<List<DownloadTaskEntity>> = dao.observeCompletedTasks()
  val templates: Flow<List<CommandTemplateEntity>> = dao.observeTemplates()

  suspend fun getTaskById(id: Long): DownloadTaskEntity? = dao.getTaskById(id)

  suspend fun getNextQueuedTask(): DownloadTaskEntity? = dao.getNextQueuedTask()

  suspend fun enqueueTask(task: DownloadTaskEntity): Long = dao.insertTask(task)

  suspend fun updateTask(task: DownloadTaskEntity) =
    dao.updateTask(task.copy(updatedAtMs = System.currentTimeMillis()))

  suspend fun deleteTaskById(id: Long) = dao.deleteTaskById(id)

  suspend fun clearFinishedTasks() = dao.clearFinishedTasks()

  suspend fun recoverStaleTasks() = dao.markStaleRunningTasksCancelled(System.currentTimeMillis())

  suspend fun saveTemplate(name: String, args: String, existingId: Long = 0L): Long =
    dao.insertTemplate(
      CommandTemplateEntity(
        id = existingId,
        name = name.trim(),
        args = args.trim(),
        updatedAtMs = System.currentTimeMillis(),
      )
    )

  suspend fun deleteTemplate(id: Long) = dao.deleteTemplateById(id)
}
