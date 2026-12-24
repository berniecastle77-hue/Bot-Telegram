package com.example.domain

import com.example.data.remote.TgMessage
import com.example.data.remote.TgMessageEntity

/**
 * Detects any kind of link inside Telegram messages:
 * - Telegram parsed entities ("url" and hidden hyperlinks "text_link") in text or media captions.
 * - Full URLs with scheme (http://, https://, ftp://, tg://).
 * - Links starting with www.
 * - Known shorteners and messaging/invite domains (t.me, wa.me, discord.gg, bit.ly, etc.).
 * - Bare domains with common TLDs (e.g. ejemplo.com, sitio.es/promo, app.io).
 * - Direct IPv4 URLs/links.
 */
object LinkDetector {
  private val linkEntityTypes = setOf("url", "text_link")

  private val schemeUrlRegex =
    Regex("""\b(?:https?|ftp|tg)://[^\s<>]+""", RegexOption.IGNORE_CASE)

  private val wwwRegex =
    Regex("""(?<![a-zA-Z0-9_@.-])www\.[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+(?:/[^\s<>]*)?""", RegexOption.IGNORE_CASE)

  private val ipv4LinkRegex =
    Regex("""(?<![0-9.])(?:https?://)?(?:\d{1,3}\.){3}\d{1,3}(?::\d{1,5})?(?:/[^\s<>]*)?""", RegexOption.IGNORE_CASE)

  private val commonTlds =
    listOf(
      "com", "net", "org", "info", "biz", "edu", "gov", "io", "ai", "dev", "app", "me", "co", "tv",
      "gg", "ly", "cc", "ws", "to", "be", "us", "eu", "uk", "de", "fr", "it", "es", "mx", "ar",
      "cl", "pe", "ec", "ve", "uy", "bo", "py", "cr", "pa", "gt", "do", "sv", "hn", "ni", "cu",
      "pr", "br", "ru", "xyz", "online", "site", "website", "shop", "store", "link", "club",
      "vip", "pro", "tech", "cloud", "live", "top", "click", "lat", "page", "bio", "fun", "win",
      "bet", "cash", "money", "news", "blog", "wiki", "gl", "gd", "gy", "at", "sh", "tk", "ml",
      "ga", "cf", "gq",
    ).joinToString("|")

  private val bareDomainRegex =
    Regex(
      """(?<![a-zA-Z0-9_@./-])(?:[a-zA-Z0-9-]+\.)+(?:$commonTlds)(?:\b|/[^\s<>]*)""",
      RegexOption.IGNORE_CASE,
    )

  private val shortenerDomainRegex =
    Regex(
      """(?<![a-zA-Z0-9_@./-])(?:t\.me|telegram\.me|telegram\.dog|wa\.me|chat\.whatsapp\.com|discord\.gg|youtu\.be|goo\.gl|bit\.ly|tinyurl\.com|cutt\.ly|rb\.gy|is\.gd|shorturl\.at)(?:/[^\s<>]*)?\b""",
      RegexOption.IGNORE_CASE,
    )

  fun containsAnyLink(message: TgMessage): Boolean {
    if (hasLinkEntity(message.entities) || hasLinkEntity(message.captionEntities)) {
      return true
    }
    val text = message.text.orEmpty()
    val caption = message.caption.orEmpty()
    return containsAnyLink(text) || containsAnyLink(caption)
  }

  fun containsAnyLink(rawText: String): Boolean {
    val text = rawText.trim()
    if (text.isEmpty()) return false
    return schemeUrlRegex.containsMatchIn(text) ||
      wwwRegex.containsMatchIn(text) ||
      shortenerDomainRegex.containsMatchIn(text) ||
      bareDomainRegex.containsMatchIn(text) ||
      (ipv4LinkRegex.findAll(text).any { match -> isValidIpv4Host(match.value) })
  }

  private fun hasLinkEntity(entities: List<TgMessageEntity>?): Boolean {
    if (entities.isNullOrEmpty()) return false
    return entities.any { it.type.lowercase() in linkEntityTypes }
  }

  private fun isValidIpv4Host(candidate: String): Boolean {
    val host = candidate.substringAfter("://").substringBefore('/').substringBefore(':')
    val parts = host.split('.')
    if (parts.size != 4) return false
    return parts.all { part ->
      val num = part.toIntOrNull()
      num != null && num in 0..255
    }
  }
}
