package com.example.domain

import org.json.JSONArray
import org.json.JSONObject

data class GiveawayParticipant(
  val userId: Long,
  val label: String,
)

/**
 * Pure helpers for giveaway participants serialization and extracting Telegram Chat IDs from logs.
 */
object GiveawayCodec {
  private val CHAT_ID_REGEX = Regex("""Chat\s+(-?\d+)""")

  fun encode(participants: List<GiveawayParticipant>): String {
    val array = JSONArray()
    participants.forEach { p ->
      array.put(
        JSONObject().apply {
          put("id", p.userId)
          put("label", p.label)
        }
      )
    }
    return array.toString()
  }

  fun decode(raw: String?): List<GiveawayParticipant> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
      val array = JSONArray(raw)
      buildList {
        for (i in 0 until array.length()) {
          val obj = array.optJSONObject(i) ?: continue
          val id = obj.optLong("id", 0L)
          if (id != 0L) {
            add(GiveawayParticipant(id, obj.optString("label").ifBlank { "Usuario $id" }))
          }
        }
      }
    } catch (_: Exception) {
      emptyList()
    }
  }

  fun extractChatId(chatInfo: String): Long? =
    CHAT_ID_REGEX.find(chatInfo)?.groupValues?.getOrNull(1)?.toLongOrNull()

  fun normalizeNoteKey(raw: String): String =
    raw.trim()
      .removePrefix("#")
      .lowercase()
      .replace(Regex("""[^a-z0-9_áéíóúñ]"""), "")
      .take(32)
}
