package com.example.ui.player

import android.content.Context
import android.graphics.Canvas
import android.view.View
import com.example.comments.NiconiCommentRenderer

/**
 * Hardware-accelerated transparent overlay view that draws Niconico comments at the display's
 * native refresh rate (60fps+), clipped and aligned to the actual fitted video frame area.
 */
class CommentOverlayView(context: Context) : View(context) {
  private var renderer: NiconiCommentRenderer? = null
  private var currentTimeMs: Double = 0.0
  private var showComments: Boolean = true
  private var videoAspectRatio: Float = 16f / 9f
  private var hadActiveComments: Boolean = false

  init {
    setWillNotDraw(false)
    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
  }

  fun setRenderer(newRenderer: NiconiCommentRenderer?) {
    if (renderer !== newRenderer) {
      renderer = newRenderer
      hadActiveComments = false
      invalidate()
    }
  }

  fun setShowComments(visible: Boolean) {
    if (showComments != visible) {
      showComments = visible
      hadActiveComments = false
      invalidate()
    }
  }

  fun setVideoAspectRatio(ratio: Float) {
    val safe = if (ratio.isFinite() && ratio > 0.1f) ratio else 16f / 9f
    if (kotlin.math.abs(videoAspectRatio - safe) > 0.001f) {
      videoAspectRatio = safe
      invalidate()
    }
  }

  fun updateTimeMs(timeMs: Double) {
    currentTimeMs = timeMs
    if (!showComments) return
    val activeRenderer = renderer ?: return
    val active = activeRenderer.hasActiveComments(timeMs)
    // Skip invalidation while nothing is on screen; invalidate once when the last
    // active comment disappears so its pixels are cleared from the overlay.
    if (active || hadActiveComments) {
      hadActiveComments = active
      invalidate()
    }
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val activeRenderer = renderer ?: return
    if (!showComments || width <= 0 || height <= 0) return

    val viewW = width.toFloat()
    val viewH = height.toFloat()
    val viewAspect = viewW / viewH

    val drawW: Int
    val drawH: Int
    val offsetX: Float
    val offsetY: Float
    if (viewAspect > videoAspectRatio) {
      // Pillarbox (black bars left/right)
      drawH = height
      drawW = (viewH * videoAspectRatio).toInt().coerceAtLeast(1)
      offsetX = (viewW - drawW) * 0.5f
      offsetY = 0f
    } else {
      // Letterbox (black bars top/bottom)
      drawW = width
      drawH = (viewW / videoAspectRatio).toInt().coerceAtLeast(1)
      offsetX = 0f
      offsetY = (viewH - drawH) * 0.5f
    }

    val saveCount = canvas.save()
    canvas.translate(offsetX, offsetY)
    canvas.clipRect(0, 0, drawW, drawH)
    activeRenderer.drawFrame(
      canvas = canvas,
      videoWidth = drawW,
      videoHeight = drawH,
      currentMs = currentTimeMs,
      clearBeforeDraw = false,
    )
    canvas.restoreToCount(saveCount)
  }
}
