package com.example.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.comments.NiconiCommentRenderer
import com.example.data.model.CommentItem
import com.example.data.model.CommentRenderConfig
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VideoPlayerScreen(
  request: PlayerRequest,
  renderConfig: CommentRenderConfig,
  isInPictureInPictureMode: Boolean,
  onAttachCommentsJson: (String) -> Unit,
  onActivePlayingChanged: (Boolean) -> Unit,
  onOpenExternal: (Intent) -> Unit,
  onMessage: (String) -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val view = LocalView.current
  val activity = remember(context) { context.findActivity() }
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val latestInPip by rememberUpdatedState(isInPictureInPictureMode)

  fun showToastMessage(msg: String) {
    scope.launch { snackbarHostState.showSnackbar(msg) }
  }

  val supportsPip =
    remember(context) {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

  val exoPlayer =
    remember(request.videoUri) {
      ExoPlayer.Builder(context).build().apply {
        setMediaItem(MediaItem.fromUri(Uri.parse(request.videoUri)))
        playWhenReady = true
        prepare()
      }
    }

  var isPlaying by remember { mutableStateOf(false) }
  var isBuffering by remember { mutableStateOf(true) }
  var durationMs by remember { mutableLongStateOf(request.durationMs.coerceAtLeast(0L)) }
  var currentPositionMs by remember { mutableLongStateOf(0L) }
  var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
  var playbackError by remember { mutableStateOf<String?>(null) }

  var baseSpeed by remember { mutableFloatStateOf(1.0f) }
  var isSpeedBoostActive by remember { mutableStateOf(false) }
  val effectiveSpeed = if (isSpeedBoostActive) 2.0f else baseSpeed

  var controlsVisible by remember { mutableStateOf(true) }
  var showSpeedSheet by remember { mutableStateOf(false) }
  var isFullscreen by remember { mutableStateOf(false) }
  var controlsInteractionTick by remember { mutableIntStateOf(0) }

  // Double-tap ±10s accumulation feedback
  var rewindAccumSec by remember { mutableIntStateOf(0) }
  var forwardAccumSec by remember { mutableIntStateOf(0) }
  var rewindTick by remember { mutableIntStateOf(0) }
  var forwardTick by remember { mutableIntStateOf(0) }

  // Separate comment JSON loading & 60fps renderer
  var comments by remember(request.commentsJsonUri) { mutableStateOf<List<CommentItem>>(emptyList()) }
  var renderer by remember(request.commentsJsonUri, renderConfig) {
    mutableStateOf<NiconiCommentRenderer?>(null)
  }
  var isLoadingComments by remember(request.commentsJsonUri) { mutableStateOf(false) }
  var showComments by remember(request.commentsJsonUri, request.isBurnedInVideo) {
    mutableStateOf(!request.isBurnedInVideo && request.commentsJsonUri != null)
  }

  // Keep reference to the transparent 60fps CommentOverlayView for direct invalidate() without recomposing tree
  val commentOverlayRef = remember { arrayOfNulls<CommentOverlayView>(1) }
  // Read the latest controls visibility inside the long-running clock loop without restarting it
  val latestControlsVisible by rememberUpdatedState(controlsVisible)

  // Anchor clock for sub-millisecond 60fps+ comment interpolation independent of video FPS
  val clockAnchorPosMs = remember { longArrayOf(0L) }
  val clockAnchorNanos = remember { longArrayOf(0L) }

  fun resyncCommentClock(posMs: Long) {
    clockAnchorPosMs[0] = posMs
    clockAnchorNanos[0] = System.nanoTime()
    currentPositionMs = posMs
    commentOverlayRef[0]?.updateTimeMs(posMs.toDouble())
  }

  fun seekToPosition(targetMs: Long) {
    val clamped = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
    exoPlayer.seekTo(clamped)
    resyncCommentClock(clamped)
    controlsInteractionTick++
  }

  fun seekByDelta(deltaMs: Long) {
    seekToPosition(exoPlayer.currentPosition + deltaMs)
  }

  fun enterPip() {
    if (!supportsPip || activity == null) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val ratio = videoAspectRatio.coerceIn(0.45f, 2.35f)
      val num = (ratio * 1000f).toInt().coerceAtLeast(1)
      val params =
        PictureInPictureParams.Builder()
          .setAspectRatio(Rational(num, 1000))
          .build()
      runCatching { activity.enterPictureInPictureMode(params) }
    }
  }

  val jsonPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
        onAttachCommentsJson(uri.toString())
        showToastMessage("コメント JSON を読み込みました")
      }
    }

  // Load & pre-layout comments off the main thread
  LaunchedEffect(request.commentsJsonUri, renderConfig) {
    val jsonUriStr = request.commentsJsonUri
    if (jsonUriStr.isNullOrBlank()) {
      comments = emptyList()
      renderer = null
      isLoadingComments = false
      return@LaunchedEffect
    }
    isLoadingComments = true
    val loaded =
      withContext(Dispatchers.IO) {
        runCatching {
          context.contentResolver.openInputStream(Uri.parse(jsonUriStr))?.use { stream ->
            val text = stream.bufferedReader(Charsets.UTF_8).readText()
            CommentItem.parseArray(text)
          }.orEmpty()
        }.getOrElse { emptyList() }
      }
    val builtRenderer =
      withContext(Dispatchers.Default) {
        if (loaded.isNotEmpty()) NiconiCommentRenderer(loaded, renderConfig) else null
      }
    comments = loaded
    renderer = builtRenderer
    isLoadingComments = false
    if (loaded.isNotEmpty() && !request.isBurnedInVideo) {
      showComments = true
    } else if (loaded.isEmpty()) {
      showToastMessage("コメントが見つかりませんでした")
    }
    resyncCommentClock(exoPlayer.currentPosition)
  }

  // Sync ExoPlayer listener + lifecycle
  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
          onActivePlayingChanged(playing)
          resyncCommentClock(exoPlayer.currentPosition)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          isBuffering = playbackState == Player.STATE_BUFFERING
          if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
          resyncCommentClock(exoPlayer.currentPosition)
        }

        override fun onPositionDiscontinuity(
          oldPosition: Player.PositionInfo,
          newPosition: Player.PositionInfo,
          reason: Int,
        ) {
          resyncCommentClock(newPosition.positionMs)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
          if (videoSize.width > 0 && videoSize.height > 0) {
            videoAspectRatio =
              (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) /
                videoSize.height.toFloat()
            commentOverlayRef[0]?.setVideoAspectRatio(videoAspectRatio)
          }
        }

        override fun onPlayerError(error: PlaybackException) {
          playbackError = "動画を再生できませんでした（${error.errorCodeName}）"
        }
      }
    exoPlayer.addListener(listener)

    val lifecycleObserver =
      LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP && !latestInPip) {
          exoPlayer.pause()
        }
      }
    lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

    onDispose {
      onActivePlayingChanged(false)
      lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
      exoPlayer.removeListener(listener)
      exoPlayer.release()
    }
  }

  // Apply playback speed cleanly & re-anchor comment clock
  LaunchedEffect(effectiveSpeed, exoPlayer) {
    val curPos = exoPlayer.currentPosition
    clockAnchorPosMs[0] = curPos
    clockAnchorNanos[0] = System.nanoTime()
    exoPlayer.playbackParameters = PlaybackParameters(effectiveSpeed)
  }

  // Keep CommentOverlayView configuration synced
  LaunchedEffect(renderer, showComments, videoAspectRatio) {
    commentOverlayRef[0]?.apply {
      setRenderer(renderer)
      setShowComments(showComments)
      setVideoAspectRatio(videoAspectRatio)
      updateTimeMs(exoPlayer.currentPosition.toDouble())
    }
  }

  // Display-synced 60fps+ (60/90/120Hz) comment rendering loop independent of video FPS.
  // When no comment overlay is visible, fall back to a low-frequency poll to avoid waking up
  // every display frame for nothing.
  val isCommentOverlayActive = showComments && renderer != null
  LaunchedEffect(isPlaying, isBuffering, effectiveSpeed, exoPlayer, isCommentOverlayActive) {
    if (isPlaying && !isBuffering) {
      if (isCommentOverlayActive) {
        clockAnchorPosMs[0] = exoPlayer.currentPosition
        clockAnchorNanos[0] = System.nanoTime()
        var lastUiSecUpdateMs = -1000L

        while (true) {
          withFrameNanos { frameNanos ->
            val elapsedMs = ((frameNanos - clockAnchorNanos[0]) / 1_000_000.0) * effectiveSpeed
            var interpolatedMs = clockAnchorPosMs[0].toDouble() + elapsedMs

            val actualPos = exoPlayer.currentPosition
            if (abs(interpolatedMs - actualPos.toDouble()) > 65.0) {
              clockAnchorPosMs[0] = actualPos
              clockAnchorNanos[0] = frameNanos
              interpolatedMs = actualPos.toDouble()
            }

            commentOverlayRef[0]?.updateTimeMs(interpolatedMs)

            // Update Compose timestamp / seekbar at ~4Hz only while controls are visible.
            // Hidden controls do not read currentPositionMs, so avoid 4Hz recomposition churn entirely.
            val posLong = interpolatedMs.toLong()
            if (latestControlsVisible && abs(posLong - lastUiSecUpdateMs) >= 250L) {
              lastUiSecUpdateMs = posLong
              currentPositionMs = posLong
            }
            if (exoPlayer.duration > 0L && durationMs != exoPlayer.duration) {
              durationMs = exoPlayer.duration
            }
          }
        }
      } else {
        // No overlay: update the seekbar position lazily at 4Hz, only while controls are visible.
        while (true) {
          delay(250L)
          if (latestControlsVisible) {
            currentPositionMs = exoPlayer.currentPosition
          }
          if (exoPlayer.duration > 0L && durationMs != exoPlayer.duration) {
            durationMs = exoPlayer.duration
          }
        }
      }
    } else {
      val pos = exoPlayer.currentPosition
      currentPositionMs = pos
      if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
      commentOverlayRef[0]?.updateTimeMs(pos.toDouble())
      if (isCommentOverlayActive) {
        clockAnchorPosMs[0] = pos
        clockAnchorNanos[0] = System.nanoTime()
      }
    }
  }

  // Refresh the seekbar timestamp as soon as controls appear (avoids waiting for the next tick).
  LaunchedEffect(controlsVisible, exoPlayer) {
    if (controlsVisible) {
      currentPositionMs = exoPlayer.currentPosition
      if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
    }
  }

  // Auto-hide controls after 3.5s while playing
  LaunchedEffect(controlsVisible, isPlaying, controlsInteractionTick) {
    if (controlsVisible && isPlaying) {
      delay(3500L)
      controlsVisible = false
    }
  }

  // Auto-clear double-tap seek badges
  LaunchedEffect(rewindTick) {
    if (rewindTick > 0) {
      delay(700L)
      rewindAccumSec = 0
    }
  }
  LaunchedEffect(forwardTick) {
    if (forwardTick > 0) {
      delay(700L)
      forwardAccumSec = 0
    }
  }

  // Manage fullscreen orientation & system bars
  DisposableEffect(isFullscreen, isInPictureInPictureMode) {
    val window = activity?.window
    if (activity != null && window != null) {
      val controller = WindowCompat.getInsetsController(window, view)
      if (isFullscreen && !isInPictureInPictureMode) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        controller.systemBarsBehavior =
          WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
      } else {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        controller.show(WindowInsetsCompat.Type.systemBars())
      }
    }
    onDispose {
      if (activity != null && activity.window != null && isFullscreen) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.show(WindowInsetsCompat.Type.systemBars())
      }
    }
  }

  BackHandler(enabled = !isInPictureInPictureMode) {
    if (isFullscreen) {
      isFullscreen = false
    } else {
      onClose()
    }
  }

  // Video stage composable reused across PiP, fullscreen, and portrait layouts
  val videoStage: @Composable (Modifier) -> Unit = { stageModifier ->
    Box(
      modifier =
        stageModifier
          .background(Color.Black)
          .pointerInput(isInPictureInPictureMode) {
            if (!isInPictureInPictureMode) {
              detectTapGestures(
                onTap = {
                  controlsVisible = !controlsVisible
                  controlsInteractionTick++
                },
                onDoubleTap = { offset ->
                  if (offset.x < size.width * 0.5f) {
                    seekByDelta(-10_000L)
                    rewindAccumSec += 10
                    forwardAccumSec = 0
                    rewindTick++
                  } else {
                    seekByDelta(10_000L)
                    forwardAccumSec += 10
                    rewindAccumSec = 0
                    forwardTick++
                  }
                },
                onLongPress = {
                  isSpeedBoostActive = true
                },
                onPress = {
                  tryAwaitRelease()
                  if (isSpeedBoostActive) {
                    isSpeedBoostActive = false
                  }
                },
              )
            }
          }
    ) {
      AndroidView(
        factory = { ctx ->
          (LayoutInflater.from(ctx).inflate(R.layout.view_video_player, null) as PlayerView).apply {
            player = exoPlayer
            useController = false
          }
        },
        update = { pv ->
          if (pv.player !== exoPlayer) pv.player = exoPlayer
        },
        modifier = Modifier.fillMaxSize(),
      )

      // Hardware-accelerated transparent 60fps+ comment overlay aligned to video frame
      AndroidView(
        factory = { ctx ->
          CommentOverlayView(ctx).apply {
            commentOverlayRef[0] = this
            setRenderer(renderer)
            setShowComments(showComments)
            setVideoAspectRatio(videoAspectRatio)
            updateTimeMs(exoPlayer.currentPosition.toDouble())
          }
        },
        modifier = Modifier.fillMaxSize(),
      )

      if (!isInPictureInPictureMode) {
        DoubleTapSeekIndicator(
          seekDeltaSeconds = rewindAccumSec,
          isForward = false,
          modifier = Modifier.align(Alignment.CenterStart),
        )
        DoubleTapSeekIndicator(
          seekDeltaSeconds = forwardAccumSec,
          isForward = true,
          modifier = Modifier.align(Alignment.CenterEnd),
        )
        SpeedBoostBadge(
          visible = isSpeedBoostActive,
          modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
        )

        PlayerControlsOverlay(
          visible = controlsVisible,
          title = request.title,
          isPlaying = isPlaying,
          isBuffering = isBuffering,
          isFullscreen = isFullscreen,
          hasComments = comments.isNotEmpty(),
          showComments = showComments,
          supportsPip = supportsPip,
          playbackSpeed = baseSpeed,
          // Deferred read: seekbar ticks recompose only the seekbar section, not the whole screen.
          currentPositionMs = { currentPositionMs },
          durationMs = durationMs,
          onBack = {
            if (isFullscreen) isFullscreen = false else onClose()
          },
          onTogglePlay = {
            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
            controlsInteractionTick++
          },
          onSeekBy = ::seekByDelta,
          onSeekTo = ::seekToPosition,
          onToggleComments = {
            showComments = !showComments
            controlsInteractionTick++
          },
          onOpenSpeedSheet = {
            showSpeedSheet = true
            controlsInteractionTick++
          },
          onEnterPip = ::enterPip,
          onToggleFullscreen = {
            isFullscreen = !isFullscreen
            controlsInteractionTick++
          },
        )
      }

      playbackError?.let { msg ->
        Box(
          modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = msg,
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(24.dp),
          )
        }
      }
    }
  }

  // Render mode: PiP / Fullscreen / Portrait YouTube layout
  when {
    isInPictureInPictureMode -> {
      videoStage(Modifier.fillMaxSize())
    }
    isFullscreen -> {
      videoStage(Modifier.fillMaxSize())
    }
    else -> {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
      ) {
      Column(modifier = Modifier.fillMaxSize()) {
        // Sticky 16:9 top video stage (YouTube mobile style)
        videoStage(Modifier.fillMaxWidth().aspectRatio(16f / 9f))

        // Below-video metadata, action pills, and scrollable comment list
        val listState = rememberLazyListState()
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxWidth().weight(1f),
          contentPadding = PaddingValues(bottom = 24.dp),
        ) {
          item(key = "header") {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = request.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  buildString {
                    if (request.uploader.isNotBlank()) append(request.uploader)
                    val count = if (comments.isNotEmpty()) comments.size else request.commentCountHint
                    if (count > 0) {
                      if (isNotEmpty()) append(" • ")
                      append("コメント ${count}件")
                    }
                    if (comments.isNotEmpty()) {
                      if (isNotEmpty()) append(" • ")
                      append("60fps合成")
                    } else if (request.isBurnedInVideo) {
                      if (isNotEmpty()) append(" • ")
                      append("コメント焼込済み")
                    }
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          item(key = "actions") {
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .horizontalScroll(rememberScrollState())
                  .padding(horizontal = 16.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (comments.isNotEmpty()) {
                FilterChip(
                  selected = showComments,
                  onClick = { showComments = !showComments },
                  leadingIcon = {
                    Icon(
                      if (showComments) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                  },
                  label = { Text(if (showComments) "コメ表示 ON" else "コメ表示 OFF") },
                  modifier = Modifier.testTag("player_chip_comments"),
                )
              }

              FilterChip(
                selected = false,
                onClick = { jsonPickerLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                leadingIcon = {
                  Icon(
                    Icons.Outlined.FileOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                label = { Text(if (comments.isEmpty()) "コメントJSON読込" else "JSON変更") },
                modifier = Modifier.testTag("player_chip_load_json"),
              )

              FilterChip(
                selected = baseSpeed != 1.0f,
                onClick = { showSpeedSheet = true },
                leadingIcon = {
                  Icon(
                    Icons.Rounded.Speed,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                label = { Text(formatSpeedLabel(baseSpeed)) },
                modifier = Modifier.testTag("player_chip_speed"),
              )

              if (supportsPip) {
                FilterChip(
                  selected = false,
                  onClick = ::enterPip,
                  leadingIcon = {
                    Icon(
                      Icons.Outlined.PictureInPictureAlt,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                  },
                  label = { Text("PiP") },
                  modifier = Modifier.testTag("player_chip_pip"),
                )
              }

              FilterChip(
                selected = false,
                onClick = { isFullscreen = true },
                leadingIcon = {
                  Icon(
                    Icons.Rounded.Fullscreen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                label = { Text("全画面") },
                modifier = Modifier.testTag("player_chip_fullscreen"),
              )

              FilterChip(
                selected = false,
                onClick = {
                  val intent =
                    Intent(Intent.ACTION_SEND).apply {
                      type = "video/mp4"
                      putExtra(Intent.EXTRA_STREAM, Uri.parse(request.videoUri))
                      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                  onOpenExternal(Intent.createChooser(intent, "動画を共有"))
                },
                leadingIcon = {
                  Icon(
                    Icons.Outlined.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                label = { Text("共有") },
              )

              FilterChip(
                selected = false,
                onClick = {
                  val intent =
                    Intent(Intent.ACTION_VIEW).apply {
                      setDataAndType(Uri.parse(request.videoUri), "video/mp4")
                      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                  onOpenExternal(intent)
                },
                leadingIcon = {
                  Icon(
                    Icons.Outlined.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                label = { Text("外部で開く") },
              )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
          }

          item(key = "comments_header") {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "コメント（${comments.size}）",
                style = MaterialTheme.typography.titleSmall,
              )
              if (comments.isNotEmpty()) {
                Text(
                  text = "タップで移動",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          when {
            isLoadingComments -> {
              item(key = "loading") {
                Box(
                  modifier = Modifier.fillMaxWidth().padding(32.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                }
              }
            }
            comments.isEmpty() -> {
              item(key = "empty_comments") {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text =
                      if (request.isBurnedInVideo) "この動画はコメント焼き込み済みです"
                      else "別保存のコメント JSON がありません",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = "「コメントJSON読込」から手元の .comments.json を重ねて60fps表示できます",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                  )
                }
              }
            }
            else -> {
              itemsIndexed(
                items = comments,
                // Lightweight allocation-free stable key (idx keeps keys unique)
                key = { idx, item ->
                  (idx.toLong() shl 32) or (item.id.hashCode().toLong() and 0xFFFFFFFFL)
                },
              ) { _, item ->
                CommentListRow(
                  item = item,
                  onSeek = { targetMs ->
                    seekToPosition(targetMs)
                    scope.launch {
                      if (!exoPlayer.isPlaying) exoPlayer.play()
                    }
                  },
                )
                HorizontalDivider(
                  modifier = Modifier.padding(horizontal = 16.dp),
                  color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                )
              }
            }
          }
        }
      }
      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
      )
      }
    }
  }

  if (showSpeedSheet && !isInPictureInPictureMode) {
    PlaybackSpeedSheet(
      currentSpeed = baseSpeed,
      onSelectSpeed = { baseSpeed = it },
      onDismiss = { showSpeedSheet = false },
    )
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
