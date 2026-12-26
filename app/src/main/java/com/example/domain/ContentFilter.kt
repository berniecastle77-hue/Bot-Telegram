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
    return null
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
