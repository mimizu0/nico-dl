package com.example.data.model

import java.net.URI

object UrlParser {
  private val VIDEO_ID_REGEX = Regex("^(sm|so|nm|nl|watch)[0-9]+$", RegexOption.IGNORE_CASE)
  private val URL_ID_REGEX = Regex("(?:watch/|nico\\.ms/)([a-z]{2}[0-9]+)", RegexOption.IGNORE_CASE)
  private val URL_EXTRACT_REGEX = Regex("https?://\\S+")
  private val INVALID_FILENAME_CHARS_REGEX = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
  private val WHITESPACE_REGEX = Regex("\\s+")
  private val UNSAFE_ID_CHARS_REGEX = Regex("[^a-zA-Z0-9_-]")
  private val ALLOWED_HOSTS =
    setOf(
      "nicovideo.jp",
      "www.nicovideo.jp",
      "sp.nicovideo.jp",
      "m.nicovideo.jp",
      "nico.ms",
      "ch.nicovideo.jp",
    )

  data class ParsedTarget(val normalizedUrl: String, val videoId: String, val isNiconico: Boolean)

  fun parse(rawInput: String, allowOtherSites: Boolean = false): ParsedTarget? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null

    // Bare video ID (e.g., sm9, so44123456)
    if (VIDEO_ID_REGEX.matches(trimmed)) {
      val id = trimmed.lowercase()
      return ParsedTarget(
        normalizedUrl = "https://www.nicovideo.jp/watch/$id",
        videoId = id,
        isNiconico = true,
      )
    }

    // Extract URL if shared text contains extra title/commentary
    val candidate =
      URL_EXTRACT_REGEX.find(trimmed)?.value?.trimEnd(')', ']', '>', '。', '、', ',')
        ?: return null

    val uri =
      try {
        URI(candidate)
      } catch (_: Exception) {
        return null
      }

    val scheme = uri.scheme?.lowercase()
    if (scheme != "https" && scheme != "http") return null
    val host = uri.host?.lowercase()?.trimEnd('.') ?: return null

    val isNiconico = ALLOWED_HOSTS.any { host == it || host.endsWith(".$it") }
    if (isNiconico) {
      val matchId = URL_ID_REGEX.find(candidate)?.groupValues?.getOrNull(1)?.lowercase()
      if (matchId != null) {
        return ParsedTarget(
          normalizedUrl = "https://www.nicovideo.jp/watch/$matchId",
          videoId = matchId,
          isNiconico = true,
        )
      }
      // Accept valid nicovideo HTTPS URLs even if ID is resolved later by yt-dlp
      if (host.contains("nicovideo.jp") && scheme == "https") {
        val fallbackId =
          uri.path?.trim('/')?.substringAfterLast('/')?.replace(UNSAFE_ID_CHARS_REGEX, "")
            ?.take(24)
            .orEmpty()
            .ifEmpty { "nico_${System.currentTimeMillis() % 100000}" }
        return ParsedTarget(
          normalizedUrl = candidate,
          videoId = fallbackId,
          isNiconico = true,
        )
      }
      return null
    }

    if (allowOtherSites && scheme == "https") {
      val fallbackId = "ext_${Integer.toHexString(candidate.hashCode())}"
      return ParsedTarget(normalizedUrl = candidate, videoId = fallbackId, isNiconico = false)
    }

    return null
  }

  fun sanitizeFilename(base: String, maxLength: Int = 60): String {
    val cleaned =
      base
        .replace(INVALID_FILENAME_CHARS_REGEX, "_")
        .replace(WHITESPACE_REGEX, " ")
        .trim()
        .trim('.')
    if (cleaned.isEmpty()) return "video"
    return if (cleaned.length > maxLength) cleaned.take(maxLength).trimEnd('_', ' ') else cleaned
  }
}
