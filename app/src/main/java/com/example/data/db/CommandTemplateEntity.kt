package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "command_templates")
data class CommandTemplateEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val name: String,
  val args: String,
  val updatedAtMs: Long = System.currentTimeMillis(),
)
