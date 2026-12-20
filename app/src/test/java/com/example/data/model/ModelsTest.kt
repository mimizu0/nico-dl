package com.example.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelsTest {
  @Test
  fun `parseArray parses flat array sorted by vpos and lowercases commands`() {
    val json =
      """
      [
        {"id":"2","no":2,"vpos":150,"body":"second","commands":["UE","Yellow"]},
        {"id":"1","no":1,"vposMs":100,"body":"first","commands":["big"]}
      ]
      """
      .trimIndent()
    val parsed = CommentItem.parseArray(json)
    assertEquals(listOf("1", "2"), parsed.map { it.id })
    assertEquals(100L, parsed[0].vposMs)
    assertEquals(1500L, parsed[1].vposMs)
    assertEquals(listOf("ue", "yellow"), parsed[1].commands)
  }

  @Test
  fun `parseArray parses threads json and keeps thread fork`() {
    val json =
      """
      {
        "data": {
          "threads": [
            {"fork":"easy","comments":[{"id":"c1","vposMs":200,"body":"easy","commands":[]}]},
            {"fork":"main","comments":[{"id":"c2","vposMs":100,"body":"main","commands":["shita"]}]}
          ]
        }
      }
      """
      .trimIndent()
    val parsed = CommentItem.parseArray(json)
    assertEquals(listOf("c2", "c1"), parsed.map { it.id })
    assertEquals("main", parsed[0].fork)
    assertEquals("easy", parsed[1].fork)
  }

  @Test
  fun `parseArray returns empty for blank or invalid payload`() {
    assertTrue(CommentItem.parseArray("").isEmpty())
    assertTrue(CommentItem.parseArray("{}").isEmpty())
    assertTrue(CommentItem.parseArray("[]").isEmpty())
  }

  @Test
  fun `render config json roundtrip preserves values`() {
    val cfg =
      CommentRenderConfig(
        opacity = 0.6f,
        fontScale = 1.2f,
        strokeOpacity = 0.3f,
        speedScale = 1.5f,
        maxLines = 8,
        showFixedComments = false,
        showEasyComments = true,
        ngWordsCsv = "foo,bar",
      )
    val restored = CommentRenderConfig.fromJsonString(cfg.toJsonString())
    assertEquals(0.6f, restored.opacity, 0.0001f)
    assertEquals(1.2f, restored.fontScale, 0.0001f)
    assertEquals(0.3f, restored.strokeOpacity, 0.0001f)
    assertEquals(1.5f, restored.speedScale, 0.0001f)
    assertEquals(8, restored.maxLines)
    assertFalse(restored.showFixedComments)
    assertTrue(restored.showEasyComments)
    assertEquals("foo,bar", restored.ngWordsCsv)
  }

  @Test
  fun `render config json clamps out of range values`() {
    val restored =
      CommentRenderConfig.fromJsonString(
        """{"opacity":5.0,"fontScale":0.1,"strokeOpacity":2.0,"speedScale":99.0,"maxLines":100}"""
      )
    assertEquals(1.0f, restored.opacity, 0.0001f)
    assertEquals(0.6f, restored.fontScale, 0.0001f)
    assertEquals(1.0f, restored.strokeOpacity, 0.0001f)
    assertEquals(2.0f, restored.speedScale, 0.0001f)
    assertEquals(20, restored.maxLines)
  }

  @Test
  fun `ng word list splits on commas newlines and japanese commas`() {
    val cfg = CommentRenderConfig(ngWordsCsv = "foo, bar\nbaz、qux,,")
    assertEquals(listOf("foo", "bar", "baz", "qux"), cfg.ngWordList())
  }
}
