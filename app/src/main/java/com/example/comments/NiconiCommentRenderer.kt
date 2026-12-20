package com.example.comments

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import com.example.data.model.CommentItem
import com.example.data.model.CommentRenderConfig
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin / Android Canvas renderer implementing @xpadev-net/niconicomments HTML5 constants:
 * - stage size: 512 (normal) / 683 (full) x 384
 * - font sizes: big 39, medium 27, small 18
 * - stroke: black 40%, width 2.8
 * - duration: naka 4.0s (speedOffset 0.95), fixed (ue/shita) 3.0s
 */
class NiconiCommentRenderer(
  rawComments: List<CommentItem>,
  private val config: CommentRenderConfig = CommentRenderConfig(),
) {
  enum class Position {
    NAKA,
    UE,
    SHITA,
  }

  enum class FontSizeType(val baseSize: Float, val lineBreakLimit: Int) {
    BIG(39f, 3),
    MEDIUM(27f, 5),
    SMALL(18f, 7),
  }

  private data class LayoutComment(
    val lines: List<String>,
    val startMs: Long,
    val endMs: Long,
    val position: Position,
    val color: Int,
    val strokeColor: Int,
    val lineIndex: Int,
    val textWidthStage: Float,
    val fontSizeStage: Float,
    val lineHeightStage: Float,
    val blockHeightStage: Float,
    val fillAlpha: Int,
    val strokeAlpha: Int,
    val invDuration: Double,
  )

  private val layoutComments: List<LayoutComment>
  private val maxDurationMs: Long
  private val strokeWidthStage: Float
  private val fillPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
  private val strokePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeJoin = Paint.Join.ROUND
      strokeCap = Paint.Cap.ROUND
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

  init {
    layoutComments = buildLayout(rawComments, config)
    maxDurationMs = layoutComments.maxOfOrNull { it.endMs - it.startMs } ?: 0L
    strokeWidthStage =
      config.strokeWidth.coerceAtLeast(0f) * config.fontScale.coerceIn(0.7f, 1.4f)
  }

  val renderedCommentCount: Int
    get() = layoutComments.size

  /**
   * Returns true when at least one comment is visible at [currentMs]. Used by overlays to skip
   * redundant invalidations (and the associated full-frame redraw) while nothing is on screen.
   */
  fun hasActiveComments(currentMs: Double): Boolean {
    if (layoutComments.isEmpty()) return false
    val earliestStart = (currentMs - maxDurationMs).toLong()
    var low = 0
    var high = layoutComments.size
    while (low < high) {
      val mid = (low + high) ushr 1
      if (layoutComments[mid].startMs < earliestStart) low = mid + 1 else high = mid
    }
    for (index in low until layoutComments.size) {
      val item = layoutComments[index]
      if (item.startMs.toDouble() > currentMs) break
      if (currentMs > item.endMs.toDouble()) continue
      if (item.fillAlpha > 0 || item.strokeAlpha > 0) return true
    }
    return false
  }

  fun hasActiveComments(currentMs: Long): Boolean = hasActiveComments(currentMs.toDouble())

  fun drawFrame(
    canvas: Canvas,
    videoWidth: Int,
    videoHeight: Int,
    currentMs: Long,
    clearBeforeDraw: Boolean = true,
  ) {
    drawFrame(
      canvas = canvas,
      videoWidth = videoWidth,
      videoHeight = videoHeight,
      currentMs = currentMs.toDouble(),
      clearBeforeDraw = clearBeforeDraw,
    )
  }

  fun drawFrame(
    canvas: Canvas,
    videoWidth: Int,
    videoHeight: Int,
    currentMs: Double,
    clearBeforeDraw: Boolean = true,
  ) {
    if (clearBeforeDraw) {
      canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
    }
    if (layoutComments.isEmpty() || videoWidth <= 0 || videoHeight <= 0) return

    val scale = videoHeight.toFloat() / config.stageHeight.toFloat()
    val stageDrawWidth = videoWidth.toFloat() / scale
    val scaledStrokeWidth = strokeWidthStage * scale
    val strokeVisibleOnFrame = scaledStrokeWidth > 0.2f

    // Binary search first possible active comment (layoutComments is sorted by startMs)
    val earliestStart = (currentMs - maxDurationMs).toLong()
    var low = 0
    var high = layoutComments.size
    while (low < high) {
      val mid = (low + high) ushr 1
      if (layoutComments[mid].startMs < earliestStart) {
        low = mid + 1
      } else {
        high = mid
      }
    }

    // Cache Paint state across comments in this frame (only 3 font sizes exist)
    var lastFontSize = -1f
    var lastBaselineOffset = 0f
    var lastAlign: Paint.Align? = null
    strokePaint.strokeWidth = scaledStrokeWidth

    for (index in low until layoutComments.size) {
      val item = layoutComments[index]
      if (item.startMs.toDouble() > currentMs) break
      if (currentMs > item.endMs.toDouble()) continue

      val progress = ((currentMs - item.startMs) * item.invDuration).toFloat().coerceIn(0f, 1f)

      val scaledFontSize = item.fontSizeStage * scale
      val scaledLineHeight = item.lineHeightStage * scale
      val blockHeight = item.blockHeightStage * scale

      if (scaledFontSize != lastFontSize) {
        lastFontSize = scaledFontSize
        fillPaint.textSize = scaledFontSize
        strokePaint.textSize = scaledFontSize
        val fm = fillPaint.fontMetrics
        lastBaselineOffset = (scaledLineHeight - (fm.descent - fm.ascent)) * 0.5f - fm.ascent
      }
      fillPaint.color = item.color
      fillPaint.alpha = item.fillAlpha

      val desiredAlign: Paint.Align
      val xStart: Float
      val yTop: Float
      when (item.position) {
        Position.NAKA -> {
          val travelTotal = stageDrawWidth + item.textWidthStage
          val xStage = stageDrawWidth - progress * travelTotal
          xStart = xStage * scale
          yTop = item.lineIndex * scaledLineHeight
          desiredAlign = Paint.Align.LEFT
        }
        Position.UE -> {
          xStart = videoWidth * 0.5f
          yTop = item.lineIndex * scaledLineHeight
          desiredAlign = Paint.Align.CENTER
        }
        Position.SHITA -> {
          xStart = videoWidth * 0.5f
          yTop = videoHeight - blockHeight - item.lineIndex * scaledLineHeight
          desiredAlign = Paint.Align.CENTER
        }
      }

      if (yTop + blockHeight < 0 || yTop > videoHeight) continue

      if (desiredAlign != lastAlign) {
        lastAlign = desiredAlign
        fillPaint.textAlign = desiredAlign
        strokePaint.textAlign = desiredAlign
      }

      val drawStroke = item.strokeAlpha > 0 && strokeVisibleOnFrame
      if (drawStroke) {
        strokePaint.color = item.strokeColor
        strokePaint.alpha = item.strokeAlpha
      }

      for (lineIdx in item.lines.indices) {
        val text = item.lines[lineIdx]
        val baselineY = yTop + lineIdx * scaledLineHeight + lastBaselineOffset
        if (drawStroke) {
          canvas.drawText(text, xStart, baselineY, strokePaint)
        }
        canvas.drawText(text, xStart, baselineY, fillPaint)
      }
    }
  }

  private fun buildLayout(comments: List<CommentItem>, cfg: CommentRenderConfig): List<LayoutComment> {
    if (comments.isEmpty()) return emptyList()
    val ngWords = cfg.ngWordList().map { it.lowercase() }
    val measurePaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      }

    // Track end timestamps / exit timings for row collision avoidance
    val maxLines = cfg.maxLines.coerceIn(3, 20)
    val nakaRowEndMs = LongArray(maxLines) { Long.MIN_VALUE }
    val ueRowEndMs = LongArray(maxLines) { Long.MIN_VALUE }
    val shitaRowEndMs = LongArray(maxLines) { Long.MIN_VALUE }

    val result = ArrayList<LayoutComment>(comments.size)
    val sorted = comments.sortedWith(compareBy<CommentItem> { it.vposMs }.thenBy { it.no })

    for (c in sorted) {
      if (c.body.isBlank()) continue
      if (c.fork == "easy" && !cfg.showEasyComments) continue

      val bodyLower = c.body.lowercase()
      if (ngWords.any { bodyLower.contains(it) }) continue

      val cmds = c.commands
      if (cmds.contains("invisible")) continue

      val position =
        when {
          cmds.contains("ue") -> Position.UE
          cmds.contains("shita") -> Position.SHITA
          else -> Position.NAKA
        }
      if (!cfg.showFixedComments && position != Position.NAKA) continue

      val sizeType =
        when {
          cmds.contains("big") -> FontSizeType.BIG
          cmds.contains("small") -> FontSizeType.SMALL
          else -> FontSizeType.MEDIUM
        }

      val color = resolveColor(cmds)
      val baseSize =
        when (sizeType) {
          FontSizeType.BIG -> cfg.bigFontSize
          FontSizeType.MEDIUM -> cfg.mediumFontSize
          FontSizeType.SMALL -> cfg.smallFontSize
        }
      val fontSizeStage = baseSize * cfg.fontScale.coerceIn(0.6f, 1.5f)
      val lineHeightStage = fontSizeStage * 1.18f
      measurePaint.textSize = fontSizeStage

      val lines = c.body.replace("\r\n", "\n").split('\n').take(sizeType.lineBreakLimit)
      val textWidthStage = lines.maxOfOrNull { measurePaint.measureText(it) } ?: 0f

      val baseDurationSec =
        if (position == Position.NAKA) {
          (cfg.nakaDurationSec / cfg.speedScale.coerceIn(0.5f, 2.0f)) *
            (1f / cfg.nakaSpeedOffset.coerceIn(0.5f, 1.5f))
        } else {
          cfg.fixedDurationSec
        }
      val durationMs = max(800L, (baseDurationSec * 1000f).toLong())
      val startMs = max(0L, c.vposMs)
      val endMs = startMs + durationMs

      val rowOccupancy =
        when (position) {
          Position.NAKA -> nakaRowEndMs
          Position.UE -> ueRowEndMs
          Position.SHITA -> shitaRowEndMs
        }

      val rowSpan = min(maxLines, max(1, lines.size))
      var chosenRow = 0
      var found = false
      for (candidate in 0..(maxLines - rowSpan)) {
        var clear = true
        for (r in candidate until candidate + rowSpan) {
          if (position == Position.NAKA) {
            // Allow next scrolling comment sooner once the previous one is partway across
            val prevEnd = rowOccupancy[r]
            if (prevEnd > startMs + (durationMs * 0.45f).toLong()) {
              clear = false
              break
            }
          } else {
            if (rowOccupancy[r] > startMs) {
              clear = false
              break
            }
          }
        }
        if (clear) {
          chosenRow = candidate
          found = true
          break
        }
      }
      if (!found) {
        // Pick row that frees up soonest
        chosenRow =
          (0..(maxLines - rowSpan)).minByOrNull { candidate ->
            (candidate until candidate + rowSpan).maxOf { rowOccupancy[it] }
          } ?: 0
      }

      val occupancyUntil =
        if (position == Position.NAKA) startMs + durationMs else endMs
      for (r in chosenRow until min(maxLines, chosenRow + rowSpan)) {
        rowOccupancy[r] = occupancyUntil
      }

      val opacityMult = if (cmds.contains("_live")) 0.5f else 1.0f
      val alphaFactor = (cfg.opacity.coerceIn(0.1f, 1.0f) * opacityMult).coerceIn(0f, 1f)

      result.add(
        LayoutComment(
          lines = lines,
          startMs = startMs,
          endMs = endMs,
          position = position,
          color = color,
          strokeColor = if (isDarkColor(color)) Color.WHITE else Color.BLACK,
          lineIndex = chosenRow,
          textWidthStage = textWidthStage,
          fontSizeStage = fontSizeStage,
          lineHeightStage = lineHeightStage,
          blockHeightStage = lineHeightStage * lines.size,
          fillAlpha = (alphaFactor * 255f).toInt().coerceIn(0, 255),
          strokeAlpha = (alphaFactor * cfg.strokeOpacity * 255f).toInt().coerceIn(0, 255),
          invDuration = 1.0 / durationMs.toDouble(),
        )
      )
    }
    return result
  }

  companion object {
    private val NAMED_COLORS =
      mapOf(
        "white" to 0xFFFFFFFF.toInt(),
        "red" to 0xFFFF0000.toInt(),
        "pink" to 0xFFFF8080.toInt(),
        "orange" to 0xFFFFCC00.toInt(),
        "yellow" to 0xFFFFFF00.toInt(),
        "green" to 0xFF00FF00.toInt(),
        "cyan" to 0xFF00FFFF.toInt(),
        "blue" to 0xFF0000FF.toInt(),
        "purple" to 0xFFC000FF.toInt(),
        "black" to 0xFF000000.toInt(),
        "white2" to 0xFFCCCC99.toInt(),
        "niconicowhite" to 0xFFCCCC99.toInt(),
        "red2" to 0xFFCC0033.toInt(),
        "truered" to 0xFFCC0033.toInt(),
        "pink2" to 0xFFFF33CC.toInt(),
        "orange2" to 0xFFFF6600.toInt(),
        "passionorange" to 0xFFFF6600.toInt(),
        "yellow2" to 0xFF999900.toInt(),
        "madyellow" to 0xFF999900.toInt(),
        "green2" to 0xFF00CC66.toInt(),
        "elementalgreen" to 0xFF00CC66.toInt(),
        "cyan2" to 0xFF00CCCC.toInt(),
        "blue2" to 0xFF3399FF.toInt(),
        "marineblue" to 0xFF3399FF.toInt(),
        "purple2" to 0xFF6633CC.toInt(),
        "nobleviolet" to 0xFF6633CC.toInt(),
        "black2" to 0xFF666666.toInt(),
      )

    fun resolveColor(commands: List<String>): Int {
      for (cmd in commands) {
        NAMED_COLORS[cmd]?.let { return it }
        if (cmd.startsWith("#") && (cmd.length == 7 || cmd.length == 4)) {
          runCatching { return Color.parseColor(cmd) }
        }
      }
      return Color.WHITE
    }

    private fun isDarkColor(color: Int): Boolean {
      val r = Color.red(color) * 0.299
      val g = Color.green(color) * 0.587
      val b = Color.blue(color) * 0.114
      return (r + g + b) < 40.0
    }

    private val STATIC_SAMPLE_COMMENTS =
      listOf(
        CommentItem("1", 1, 0L, "うぽつ！公式互換レンダリング", listOf("ue", "yellow", "big")),
        CommentItem("2", 2, 0L, "8888888888888888", listOf("white")),
        CommentItem("3", 3, 1200L, "ここすき", listOf("cyan", "big")),
        CommentItem("4", 4, 800L, "コメント描画の見た目を確認できます", listOf("white")),
        CommentItem("5", 5, 400L, "固定コメント（下）", listOf("shita", "green", "small")),
        CommentItem("6", 6, 1500L, "縁取りとサイズ倍率も反映されます", listOf("pink")),
      )

    fun createStaticSampleRenderer(config: CommentRenderConfig): NiconiCommentRenderer =
      NiconiCommentRenderer(STATIC_SAMPLE_COMMENTS, config)

    /**
     * Static style preview helper for Settings (NOT a video player).
     */
    fun drawStaticSample(
      canvas: Canvas,
      width: Int,
      height: Int,
      config: CommentRenderConfig,
      clearBeforeDraw: Boolean = true,
    ) {
      createStaticSampleRenderer(config)
        .drawFrame(canvas, width, height, currentMs = 2000L, clearBeforeDraw = clearBeforeDraw)
    }
  }
}
