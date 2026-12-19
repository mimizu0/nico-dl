package com.example.ui.player

data class PlayerRequest(
  val videoUri: String,
  val commentsJsonUri: String? = null,
  val title: String,
  val uploader: String = "",
  val durationMs: Long = 0L,
  val isBurnedInVideo: Boolean = false,
  val commentCountHint: Int = 0,
  val outputTaskId: Long? = null,
)

val PLAYBACK_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

fun formatSpeedLabel(speed: Float): String {
  return if (speed == 1.0f) "1.0x"
  else if (speed % 1f == 0f) "${speed.toInt()}.0x"
  else if ((speed * 10f) % 1f == 0f) "%.1fx".format(speed)
  else "%.2fx".format(speed)
}

fun formatPlayerTime(ms: Long): String {
  val totalSec = (ms.coerceAtLeast(0L)) / 1000L
  val h = totalSec / 3600L
  val m = (totalSec % 3600L) / 60L
  val s = totalSec % 60L
  return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
