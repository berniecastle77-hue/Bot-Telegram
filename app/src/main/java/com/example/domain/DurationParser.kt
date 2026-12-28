package com.example.domain

import java.util.Locale

data class ParsedDuration(
  val seconds: Long,
  val label: String,
)

/**
 * Parses human-friendly Telegram moderation durations such as:
 * - "60" (plain minutes)
 * - "30m", "2h", "7d", "45s"
 * - "1d12h", "2h30m"
 * Clamps safely between 1 minute and 365 days for Telegram restriction API compatibility.
 */
object DurationParser {
  private const val MIN_SECONDS = 60L
  private const val MAX_SECONDS = 365L * 24L * 60L * 60L
  private val partRegex = Regex("""(\d+)\s*([dhms])""", RegexOption.IGNORE_CASE)

  fun parse(raw: String): ParsedDuration? {
    val token = raw.trim().lowercase(Locale.ROOT)
    if (token.isEmpty()) return null

    // Plain integer -> minutes (matches existing /mute 60 behavior)
    token.toLongOrNull()?.let { mins ->
      if (mins <= 0L) return null
      val secs = (mins * 60L).coerceIn(MIN_SECONDS, MAX_SECONDS)
      return ParsedDuration(secs, formatSeconds(secs))
    }

    val matches = partRegex.findAll(token).toList()
    if (matches.isEmpty()) return null
    val consumed = matches.joinToString("") { it.value.replace(" ", "") }
    if (consumed != token.replace(" ", "")) return null

    var total = 0L
    for (match in matches) {
      val value = match.groupValues[1].toLongOrNull() ?: return null
      val unit = match.groupValues[2].lowercase(Locale.ROOT)
      total +=
        when (unit) {
          "d" -> value * 86_400L
          "h" -> value * 3_600L
          "m" -> value * 60L
          "s" -> value
          else -> 0L
        }
    }
    if (total <= 0L) return null
    val clamped = total.coerceIn(MIN_SECONDS, MAX_SECONDS)
    return ParsedDuration(clamped, formatSeconds(clamped))
  }

  fun formatSeconds(seconds: Long): String {
    var rem = seconds.coerceAtLeast(0L)
    val days = rem / 86_400L
    rem %= 86_400L
    val hours = rem / 3_600L
    rem %= 3_600L
    val mins = rem / 60L
    return buildList {
      if (days > 0) add("${days}d")
      if (hours > 0) add("${hours}h")
      if (mins > 0 || isEmpty()) add("${mins} min")
    }.joinToString(" ")
  }
}
