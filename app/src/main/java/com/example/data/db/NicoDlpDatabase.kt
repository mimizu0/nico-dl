package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.data.model.OutputMode
import com.example.data.model.QualityPreset
import com.example.data.model.TaskStatus

class NicoDlpConverters {
  @TypeConverter fun fromOutputMode(value: OutputMode): String = value.name

  @TypeConverter
  fun toOutputMode(value: String): OutputMode =
    runCatching { OutputMode.valueOf(value) }.getOrDefault(OutputMode.WITH_COMMENTS)

  @TypeConverter fun fromQualityPreset(value: QualityPreset): String = value.name

  @TypeConverter
  fun toQualityPreset(value: String): QualityPreset =
    runCatching { QualityPreset.valueOf(value) }.getOrDefault(QualityPreset.P720)

  @TypeConverter fun fromTaskStatus(value: TaskStatus): String = value.name

  @TypeConverter
  fun toTaskStatus(value: String): TaskStatus =
    runCatching { TaskStatus.valueOf(value) }.getOrDefault(TaskStatus.QUEUED)
}

@Database(
  entities = [DownloadTaskEntity::class, CommandTemplateEntity::class],
  version = 1,
  exportSchema = false,
)
@TypeConverters(NicoDlpConverters::class)
abstract class NicoDlpDatabase : RoomDatabase() {
  abstract fun dao(): NicoDlpDao

  companion object {
    @Volatile private var instance: NicoDlpDatabase? = null

    fun getInstance(context: Context): NicoDlpDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                NicoDlpDatabase::class.java,
                "nico_dlp.db",
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
    }
  }
}
