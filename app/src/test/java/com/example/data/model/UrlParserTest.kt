package com.example.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlParserTest {
  @Test
  fun `bare video id is normalized to watch url`() {
    val parsed = UrlParser.parse("SM9")
    assertNotNull(parsed)
    assertEquals("sm9", parsed!!.videoId)
    assertEquals("https://www.nicovideo.jp/watch/sm9", parsed.normalizedUrl)
    assertTrue(parsed.isNiconico)
  }

  @Test
  fun `url embedded in shared text is extracted and trimmed`() {
    val parsed = UrlParser.parse("おすすめ動画 https://www.nicovideo.jp/watch/sm9?ref=share。")
    assertNotNull(parsed)
    assertEquals("sm9", parsed!!.videoId)
    assertEquals("https://www.nicovideo.jp/watch/sm9", parsed.normalizedUrl)
  }

  @Test
  fun `nico ms short url resolves video id`() {
    val parsed = UrlParser.parse("https://nico.ms/so44123456")
    assertEquals("so44123456", parsed?.videoId)
    assertTrue(parsed?.isNiconico == true)
  }

  @Test
  fun `fallback nicovideo url sanitizes path into video id`() {
    val parsed = UrlParser.parse("https://www.nicovideo.jp/watch/ab\$cd!")
    assertEquals("abcd", parsed?.videoId)
    assertTrue(parsed?.isNiconico == true)
  }

  @Test
  fun `other sites are rejected unless explicitly allowed`() {
    assertNull(UrlParser.parse("https://example.com/watch?v=1"))
    val allowed = UrlParser.parse("https://example.com/watch?v=1", allowOtherSites = true)
    assertNotNull(allowed)
    assertFalse(allowed!!.isNiconico)
    assertTrue(allowed.videoId.startsWith("ext_"))
  }

  @Test
  fun `invalid inputs return null`() {
    assertNull(UrlParser.parse(""))
    assertNull(UrlParser.parse("   "))
    assertNull(UrlParser.parse("not a url"))
    assertNull(UrlParser.parse("ftp://www.nicovideo.jp/watch/sm9"))
  }

  @Test
  fun `sanitizeFilename strips invalid chars and clamps length`() {
    assertEquals("a_b_c", UrlParser.sanitizeFilename("a/b:c"))
    assertEquals("video", UrlParser.sanitizeFilename(" ... "))
    assertEquals(10, UrlParser.sanitizeFilename("abcdefghijklmnop", 10).length)
    assertEquals("ab_cd", UrlParser.sanitizeFilename("ab\ncd"))
  }
}
