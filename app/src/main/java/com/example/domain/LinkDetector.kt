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

  fun parseAllowedDomains(rawCsv: String): Set<String> {
    if (rawCsv.isBlank()) return emptySet()
    return rawCsv
      .split(',', ';', '\n', ' ')
      .mapNotNull { entry ->
        extractHost(entry)?.removePrefix("www.")?.lowercase()
      }
      .filter { it.contains('.') }
      .toSet()
  }

  fun containsAnyLink(message: TgMessage): Boolean =
    containsDisallowedLink(message, "")

  fun containsAnyLink(rawText: String): Boolean =
    containsDisallowedLink(rawText, "")

  fun containsDisallowedLink(message: TgMessage, allowedDomainsCsv: String): Boolean {
    val allowed = parseAllowedDomains(allowedDomainsCsv)
    if (hasDisallowedLinkEntity(message.text.orEmpty(), message.entities, allowed)) return true
    if (hasDisallowedLinkEntity(message.caption.orEmpty(), message.captionEntities, allowed)) return true
    return containsDisallowedLink(message.text.orEmpty(), allowed) ||
      containsDisallowedLink(message.caption.orEmpty(), allowed)
  }

  fun containsDisallowedLink(rawText: String, allowedDomainsCsv: String): Boolean {
    val allowed = parseAllowedDomains(allowedDomainsCsv)
    return containsDisallowedLink(rawText, allowed)
  }

  private fun containsDisallowedLink(rawText: String, allowed: Set<String>): Boolean {
    val text = rawText.trim()
    if (text.isEmpty()) return false

    val candidates = mutableListOf<String>()
    schemeUrlRegex.findAll(text).forEach { candidates.add(it.value) }
    wwwRegex.findAll(text).forEach { candidates.add(it.value) }
    shortenerDomainRegex.findAll(text).forEach { candidates.add(it.value) }
    bareDomainRegex.findAll(text).forEach { candidates.add(it.value) }
    ipv4LinkRegex.findAll(text).filter { isValidIpv4Host(it.value) }.forEach { candidates.add(it.value) }

    if (candidates.isEmpty()) return false
    if (allowed.isEmpty()) return true
    return candidates.any { link -> !isHostAllowed(link, allowed) }
  }

  private fun hasDisallowedLinkEntity(
    sourceText: String,
    entities: List<TgMessageEntity>?,
    allowed: Set<String>,
  ): Boolean {
    if (entities.isNullOrEmpty()) return false
    for (entity in entities) {
      val type = entity.type.lowercase()
      if (type !in linkEntityTypes) continue
      if (allowed.isEmpty()) return true
      val url =
        if (type == "text_link") {
          entity.url.orEmpty()
        } else {
          val start = entity.offset.coerceIn(0, sourceText.length)
          val end = (entity.offset + entity.length).coerceIn(start, sourceText.length)
          sourceText.substring(start, end)
        }
      if (url.isBlank() || !isHostAllowed(url, allowed)) return true
    }
    return false
  }

  private fun isHostAllowed(candidate: String, allowed: Set<String>): Boolean {
    val host = extractHost(candidate)?.removePrefix("www.")?.lowercase() ?: return false
    return allowed.any { domain -> host == domain || host.endsWith(".$domain") }
  }

  private fun extractHost(raw: String): String? {
    val trimmed = raw.trim().trimEnd('.', ',', ';', ')', ']', '>')
    if (trimmed.isEmpty()) return null
    val withoutScheme =
      if (trimmed.contains("://")) trimmed.substringAfter("://") else trimmed
    val authority =
      withoutScheme
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .substringAfter('@')
        .substringBefore(':')
        .trim()
    return authority.takeIf { it.isNotEmpty() }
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
