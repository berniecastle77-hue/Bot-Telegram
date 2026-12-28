package com.example.domain

import com.example.data.local.BotEntity
import com.example.data.remote.TgMessage
import java.util.Locale

/**
 * Pure-Kotlin helpers for banned word detection, content locks (forwards, stickers, GIFs, audio),
 * and automatic night-mode schedule evaluation.
 */
object ContentFilter {

  fun parseWordList(csv: String): List<String> =
    csv.split(',', '\n', ';')
      .map { it.trim().lowercase(Locale.ROOT) }
      .filter { it.isNotEmpty() }
      .distinct()

  fun parseChatIds(csv: String): List<Long> =
    csv.split(',', '\n', ';', ' ')
      .mapNotNull { it.trim().toLongOrNull() }
      .distinct()

  fun parseUserIds(csv: String): Set<Long> =
    parseChatIds(csv).toSet()

  fun normalizeForDuplicateCheck(rawText: String): String =
    rawText.trim()
      .lowercase(Locale.ROOT)
      .replace(Regex("""\s+"""), " ")

  /**
   * Finds the first banned word/phrase present in [rawText] using Unicode-safe word boundaries
   * so partial substrings inside harmless words are not falsely flagged.
   */
  fun findBannedWord(rawText: String, bannedWordsCsv: String): String? {
    val words = parseWordList(bannedWordsCsv)
    if (words.isEmpty() || rawText.isBlank()) return null
    val normalized = rawText.lowercase(Locale.ROOT)
    for (word in words) {
      val escaped = Regex.escape(word)
      val pattern = Regex("(?<![\\p{L}\\p{N}])$escaped(?![\\p{L}\\p{N}])")
      if (pattern.containsMatchIn(normalized)) {
        return word
      }
    }
    return null
  }

  /**
   * Returns a human-readable Spanish reason if [message] violates any enabled content lock
   * or banned word list on [bot], or null if allowed.
   */
  fun detectBlockedContent(message: TgMessage, bot: BotEntity): String? {
    if (bot.blockForwards && message.isForwarded) return "Mensaje reenviado no permitido"
    if (bot.blockStickers && message.sticker != null) return "Sticker no permitido"
    if (bot.blockGifs && message.animation != null) return "GIF no permitido"
    if (bot.blockVoiceAudio && (message.voice != null || message.audio != null)) {
      return "Audio o nota de voz no permitido"
    }
    val combined = listOfNotNull(message.text, message.caption).joinToString(" ")
    if (combined.isNotBlank() && bot.bannedWords.isNotBlank()) {
      val matched = findBannedWord(combined, bot.bannedWords)
      if (matched != null) return "Palabra prohibida («$matched»)"
    }
    if (bot.maxMessageLength > 0 && combined.length > bot.maxMessageLength) {
      return "Mensaje demasiado largo (${combined.length}/${bot.maxMessageLength} car.)"
    }
    if (bot.maxMentions > 0) {
      val mentions = countMentions(message)
      if (mentions > bot.maxMentions) {
        return "Menciones excesivas ($mentions/${bot.maxMentions})"
      }
    }
    if (bot.blockExcessiveCaps && isExcessiveCaps(combined)) {
      return "Exceso de mayúsculas"
    }
    if (bot.blockSuspiciousText) {
      findSuspiciousTextReason(combined)?.let { return it }
    }
    return null
  }

  /**
   * Detects invisible zero-width character floods, BiDi/RTL override spoofing,
   * and non-Latin script spam (Cyrillic, Arabic, Hebrew) when enabled.
   */
  fun findSuspiciousTextReason(rawText: String): String? {
    if (rawText.isEmpty()) return null
    var zeroWidthCount = 0
    var foreignScriptCount = 0
    for (ch in rawText) {
      when (ch) {
        '\u200B', '\u200C', '\u200D', '\u2060', '\uFEFF' -> {
          zeroWidthCount++
          if (zeroWidthCount >= 3) return "Caracteres invisibles sospechosos"
        }
        in '\u202A'..'\u202E', in '\u2066'..'\u2069', '\u200E', '\u200F' -> {
          return "Texto invertido / control RTL sospechoso"
        }
        else -> {
          val block = Character.UnicodeBlock.of(ch)
          if (block == Character.UnicodeBlock.CYRILLIC ||
            block == Character.UnicodeBlock.ARABIC ||
            block == Character.UnicodeBlock.ARABIC_SUPPLEMENT ||
            block == Character.UnicodeBlock.HEBREW
          ) {
            foreignScriptCount++
            if (foreignScriptCount >= 4) return "Alfabeto no permitido (anti-spam)"
          }
        }
      }
    }
    return null
  }

  fun countMentions(message: TgMessage): Int {
    val entityMentions =
      (message.entities.orEmpty() + message.captionEntities.orEmpty())
        .count { it.type == "mention" || it.type == "text_mention" }
    if (entityMentions > 0) return entityMentions
    val combined = listOfNotNull(message.text, message.caption).joinToString(" ")
    return Regex("""(?<![\p{L}\p{N}_])@[a-zA-Z0-9_]{3,}""").findAll(combined).count()
  }

  fun isExcessiveCaps(rawText: String, minLetters: Int = 16, ratioThreshold: Double = 0.75): Boolean {
    var letters = 0
    var upper = 0
    for (ch in rawText) {
      if (ch.isLetter()) {
        letters++
        if (ch.isUpperCase()) upper++
      }
    }
    if (letters < minLetters) return false
    return upper.toDouble() / letters.toDouble() >= ratioThreshold
  }

  /**
   * Returns true when [currentHour] (0..23) falls inside [startHour, endHour).
   * Handles overnight windows (e.g. 23 -> 7) as well as daytime windows (e.g. 9 -> 17).
   */
  fun isNightModeActive(currentHour: Int, startHour: Int, endHour: Int): Boolean {
    val h = currentHour.coerceIn(0, 23)
    val start = startHour.coerceIn(0, 23)
    val end = endHour.coerceIn(0, 23)
    if (start == end) return false
    return if (start < end) {
      h >= start && h < end
    } else {
      h >= start || h < end
    }
  }
}
