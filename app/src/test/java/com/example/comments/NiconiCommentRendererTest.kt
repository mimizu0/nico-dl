package com.example.comments

import android.graphics.Bitmap
import android.graphics.Canvas
import com.example.data.model.CommentItem
import com.example.data.model.CommentRenderConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NiconiCommentRendererTest {
  @Test
  fun `fixed comment is active only inside its start and end window`() {
    val renderer =
      NiconiCommentRenderer(
        listOf(CommentItem("1", 1, 1000L, "ue comment", listOf("ue", "yellow"))),
        CommentRenderConfig(fixedDurationSec = 3f),
      )
    assertEquals(1, renderer.renderedCommentCount)
    assertFalse(renderer.hasActiveComments(999L))
    assertTrue(renderer.hasActiveComments(1000L))
    assertTrue(renderer.hasActiveComments(2500.5))
    assertTrue(renderer.hasActiveComments(4000L))
    assertFalse(renderer.hasActiveComments(4001L))
  }

  @Test
  fun `ng words easy invisible and blank comments are filtered`() {
    val comments =
      listOf(
        CommentItem("1", 1, 0L, "bad word", listOf("ue")),
        CommentItem("2", 2, 0L, "easy", listOf("ue"), fork = "easy"),
        CommentItem("3", 3, 0L, "hidden", listOf("invisible", "ue")),
        CommentItem("4", 4, 0L, "   ", listOf("ue")),
        CommentItem("5", 5, 0L, "visible", listOf("ue")),
      )
    val renderer = NiconiCommentRenderer(comments, CommentRenderConfig(ngWordsCsv = "BAD"))
    assertEquals(1, renderer.renderedCommentCount)
    assertTrue(renderer.hasActiveComments(0L))
  }

  @Test
  fun `naka comment duration respects speed offset`() {
    val renderer =
      NiconiCommentRenderer(
        listOf(CommentItem("1", 1, 0L, "naka", listOf("white"))),
        CommentRenderConfig(nakaDurationSec = 4f, nakaSpeedOffset = 0.95f),
      )
    val expectedEnd = (4f / 0.95f * 1000f).toLong()
    assertTrue(renderer.hasActiveComments(expectedEnd))
    assertFalse(renderer.hasActiveComments(expectedEnd + 1))
  }

  @Test
  fun `multiple comments are sorted by start time for binary search`() {
    val comments =
      listOf(
        CommentItem("late", 2, 5000L, "late", listOf("ue")),
        CommentItem("early", 1, 1000L, "early", listOf("ue")),
      )
    val renderer = NiconiCommentRenderer(comments, CommentRenderConfig(fixedDurationSec = 3f))
    assertFalse(renderer.hasActiveComments(500L))
    assertTrue(renderer.hasActiveComments(1000L))
    assertFalse(renderer.hasActiveComments(4500L))
    assertTrue(renderer.hasActiveComments(5000L))
    assertTrue(renderer.hasActiveComments(8000L))
    assertFalse(renderer.hasActiveComments(8001L))
  }

  @Test
  fun `drawFrame draws active comments and clearBeforeDraw clears them`() {
    val bitmap = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val renderer =
      NiconiCommentRenderer(
        listOf(CommentItem("1", 1, 0L, "test", listOf("ue", "white", "big"))),
        CommentRenderConfig(fixedDurationSec = 3f),
      )
    val pixels = IntArray(640 * 360)
    renderer.drawFrame(canvas, 640, 360, 1000L)
    bitmap.getPixels(pixels, 0, 640, 0, 0, 640, 360)
    assertTrue("Expected rendered comment pixels", pixels.any { (it ushr 24) != 0 })

    renderer.drawFrame(canvas, 640, 360, 5000L)
    bitmap.getPixels(pixels, 0, 640, 0, 0, 640, 360)
    assertTrue("Expected transparent frame after clear", pixels.all { (it ushr 24) == 0 })
  }
}
