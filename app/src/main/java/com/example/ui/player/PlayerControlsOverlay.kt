package com.example.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.comments.NiconiCommentRenderer
import com.example.data.model.CommentItem

@Composable
fun PlayerControlsOverlay(
  visible: Boolean,
  title: String,
  isPlaying: Boolean,
  isBuffering: Boolean,
  isFullscreen: Boolean,
  hasComments: Boolean,
  showComments: Boolean,
  supportsPip: Boolean,
  playbackSpeed: Float,
  currentPositionMs: () -> Long,
  durationMs: Long,
  onBack: () -> Unit,
  onTogglePlay: () -> Unit,
  onSeekBy: (Long) -> Unit,
  onSeekTo: (Long) -> Unit,
  onToggleComments: () -> Unit,
  onOpenSpeedSheet: () -> Unit,
  onEnterPip: () -> Unit,
  onToggleFullscreen: () -> Unit,
) {
  var isDragging by remember { mutableStateOf(false) }
  var dragFraction by remember { mutableFloatStateOf(0f) }

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.verticalGradient(
              0f to Color.Black.copy(alpha = 0.65f),
              0.32f to Color.Black.copy(alpha = 0.18f),
              0.68f to Color.Black.copy(alpha = 0.18f),
              1f to Color.Black.copy(alpha = 0.78f),
            )
          )
    ) {
      // Top bar
      Row(
        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("player_back_button")) {
          Icon(
            Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = if (isFullscreen) "全画面を終了" else "閉じる",
            tint = Color.White,
          )
        }
        if (isFullscreen) {
          Text(
            text = title,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
        } else {
          Spacer(Modifier.weight(1f))
        }

        if (hasComments) {
          IconButton(
            onClick = onToggleComments,
            modifier = Modifier.testTag("player_overlay_comment_toggle"),
          ) {
            Icon(
              if (showComments) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline,
              contentDescription = if (showComments) "コメント非表示" else "コメント表示",
              tint = if (showComments) Color.White else Color.White.copy(alpha = 0.6f),
            )
          }
        }

        if (supportsPip) {
          IconButton(
            onClick = onEnterPip,
            modifier = Modifier.testTag("player_overlay_pip_button"),
          ) {
            Icon(
              Icons.Outlined.PictureInPictureAlt,
              contentDescription = "ピクチャーインピクチャー",
              tint = Color.White,
            )
          }
        }

        IconButton(
          onClick = onOpenSpeedSheet,
          modifier = Modifier.testTag("player_overlay_speed_button"),
        ) {
          if (playbackSpeed != 1.0f) {
            Text(
              text = formatSpeedLabel(playbackSpeed),
              color = Color.White,
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            )
          } else {
            Icon(
              Icons.Rounded.Speed,
              contentDescription = "再生速度",
              tint = Color.White,
            )
          }
        }
      }

      // Center transport controls
      Row(
        modifier = Modifier.align(Alignment.Center),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
      ) {
        IconButton(
          onClick = { onSeekBy(-10_000L) },
          modifier = Modifier.size(48.dp).testTag("player_rewind_button"),
        ) {
          Icon(
            Icons.Rounded.Replay10,
            contentDescription = "10秒戻る",
            tint = Color.White,
            modifier = Modifier.size(34.dp),
          )
        }

        Box(
          modifier =
            Modifier.size(58.dp)
              .clip(CircleShape)
              .background(Color.Black.copy(alpha = 0.45f))
              .clickable(onClick = onTogglePlay)
              .testTag("player_play_pause_button"),
          contentAlignment = Alignment.Center,
        ) {
          if (isBuffering) {
            CircularProgressIndicator(
              color = Color.White,
              strokeWidth = 2.5.dp,
              modifier = Modifier.size(28.dp),
            )
          } else {
            Icon(
              if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (isPlaying) "一時停止" else "再生",
              tint = Color.White,
              modifier = Modifier.size(36.dp),
            )
          }
        }

        IconButton(
          onClick = { onSeekBy(10_000L) },
          modifier = Modifier.size(48.dp).testTag("player_forward_button"),
        ) {
          Icon(
            Icons.Rounded.Forward10,
            contentDescription = "10秒進む",
            tint = Color.White,
            modifier = Modifier.size(34.dp),
          )
        }
      }

      // Bottom seekbar and timestamps
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .align(Alignment.BottomCenter)
            .padding(horizontal = 12.dp, vertical = 4.dp),
      ) {
        // Read the ticking position inside this child scope so only the seekbar section
        // recomposes at 4Hz, instead of the whole controls overlay (top bar / transport / sheet).
        val positionMs = currentPositionMs()
        val safeDuration = durationMs.coerceAtLeast(1L)
        val liveFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
        val displayFraction = if (isDragging) dragFraction else liveFraction
        val displayMs = if (isDragging) (dragFraction * safeDuration).toLong() else positionMs

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = formatPlayerTime(displayMs),
              color = Color.White,
              style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
            Text(
              text = " / ${formatPlayerTime(durationMs)}",
              color = Color.White.copy(alpha = 0.72f),
              style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
          }
          IconButton(
            onClick = onToggleFullscreen,
            modifier = Modifier.testTag("player_fullscreen_button"),
          ) {
            Icon(
              if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
              contentDescription = if (isFullscreen) "全画面を終了" else "全画面",
              tint = Color.White,
            )
          }
        }

        Slider(
          value = displayFraction,
          onValueChange = {
            isDragging = true
            dragFraction = it
          },
          onValueChangeFinished = {
            onSeekTo((dragFraction * safeDuration).toLong())
            isDragging = false
          },
          colors =
            SliderDefaults.colors(
              thumbColor = Color(0xFFFF0033),
              activeTrackColor = Color(0xFFFF0033),
              inactiveTrackColor = Color.White.copy(alpha = 0.32f),
            ),
          modifier = Modifier.fillMaxWidth().height(28.dp).testTag("player_seek_slider"),
        )
      }
    }
  }
}

@Composable
fun DoubleTapSeekIndicator(
  seekDeltaSeconds: Int,
  isForward: Boolean,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = seekDeltaSeconds > 0,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    Box(
      modifier =
        Modifier.fillMaxHeight()
          .fillMaxWidth(0.42f)
          .clip(
            if (isForward) RoundedCornerShape(topStart = 120.dp, bottomStart = 120.dp)
            else RoundedCornerShape(topEnd = 120.dp, bottomEnd = 120.dp)
          )
          .background(Color.White.copy(alpha = 0.2f)),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
          if (isForward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
          text = if (isForward) "+${seekDeltaSeconds}秒" else "-${seekDeltaSeconds}秒",
          color = Color.White,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        )
      }
    }
  }
}

@Composable
fun SpeedBoostBadge(visible: Boolean, modifier: Modifier = Modifier) {
  AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
    Surface(
      color = Color.Black.copy(alpha = 0.72f),
      shape = RoundedCornerShape(20.dp),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = "2x 再生中",
          color = Color.White,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Icon(
          Icons.Rounded.FastForward,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackSpeedSheet(
  currentSpeed: Float,
  onSelectSpeed: (Float) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
      Text(
        text = "再生速度",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
      )
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
      PLAYBACK_SPEEDS.forEach { speed ->
        val selected = kotlin.math.abs(currentSpeed - speed) < 0.01f
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clickable {
                onSelectSpeed(speed)
                onDismiss()
              }
              .padding(horizontal = 24.dp, vertical = 14.dp)
              .testTag("speed_option_${formatSpeedLabel(speed)}"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (selected) {
            Icon(
              Icons.Rounded.Check,
              contentDescription = "選択中",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          } else {
            Spacer(Modifier.size(20.dp))
          }
          Spacer(Modifier.width(16.dp))
          Text(
            text = if (speed == 1.0f) "標準 (1.0x)" else formatSpeedLabel(speed),
            style =
              MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
              ),
            color =
              if (selected) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }
}

@Composable
fun CommentListRow(
  item: CommentItem,
  onSeek: (Long) -> Unit,
) {
  val dotColor = remember(item.commands) { Color(NiconiCommentRenderer.resolveColor(item.commands)) }
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable { onSeek(item.vposMs) }
        .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerHighest,
      shape = RoundedCornerShape(6.dp),
    ) {
      Text(
        text = formatPlayerTime(item.vposMs),
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
      )
    }

    Box(
      modifier =
        Modifier.padding(top = 6.dp)
          .size(8.dp)
          .clip(CircleShape)
          .background(
            if (dotColor == Color.White) MaterialTheme.colorScheme.outlineVariant else dotColor
          )
    )

    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = item.body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      val positionTag =
        when {
          item.commands.contains("ue") -> "上固定"
          item.commands.contains("shita") -> "下固定"
          item.fork == "easy" -> "かんたん"
          else -> null
        }
      if (positionTag != null || item.nicoruCount > 0) {
        Text(
          text =
            buildString {
              if (positionTag != null) append(positionTag)
              if (item.nicoruCount > 0) {
                if (isNotEmpty()) append(" • ")
                append("ニコる ${item.nicoruCount}")
              }
            },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
