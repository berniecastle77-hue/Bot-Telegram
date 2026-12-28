package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

enum class ParseMode(val label: String, val apiValue: String?) {
  PLAIN("Texto plano", null),
  HTML("HTML", "HTML"),
  MARKDOWN("Markdown", "Markdown");

  companion object {
    fun fromKey(key: String?): ParseMode =
      entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: PLAIN
  }
}

enum class MediaType(val label: String) {
  NONE("Solo texto"),
  PHOTO("Imagen"),
  VIDEO("Video"),
  ANIMATION("GIF");

  companion object {
    fun fromKey(key: String?): MediaType =
      entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: NONE
  }
}

enum class WarnAction(val label: String) {
  KICK("Expulsar"),
  MUTE("Silenciar 1h"),
  BAN("Banear");

  companion object {
    fun fromKey(key: String?): WarnAction =
      entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: KICK
  }
}

enum class MatchType(val label: String, val hint: String) {
  CONTAINS("Contiene", "Activa si el mensaje incluye alguna palabra clave"),
  EXACT("Exacta", "Activa solo si el mensaje coincide exactamente"),
  STARTS_WITH("Empieza con", "Activa si el mensaje inicia con el texto"),
  REGEX("Regex", "Expresión regular avanzada para patrones flexibles");

  companion object {
    fun fromKey(key: String?): MatchType =
      entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: CONTAINS
  }
}

enum class LogDirection(val label: String) {
  INCOMING("Entrante"),
  OUTGOING("Enviado"),
  SYSTEM("Sistema"),
  ERROR("Error");

  companion object {
    fun fromKey(key: String?): LogDirection =
      entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: SYSTEM
  }
}

data class InlineButton(
  val text: String,
  val url: String = "",
  val callbackData: String = "",
)

object InlineButtonCodec {
  fun encode(buttons: List<InlineButton>): String {
    val clean = buttons.filter { it.text.isNotBlank() }
    if (clean.isEmpty()) return "[]"
    val array = JSONArray()
    clean.forEach { btn ->
      val obj =
        JSONObject().apply {
          put("text", btn.text.trim())
          put("url", btn.url.trim())
          put("callbackData", btn.callbackData.trim())
        }
      array.put(obj)
    }
    return array.toString()
  }

  fun decode(raw: String?): List<InlineButton> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
      val array = JSONArray(raw)
      buildList {
        for (i in 0 until array.length()) {
          val obj = array.optJSONObject(i) ?: continue
          val text = obj.optString("text").trim()
          if (text.isNotEmpty()) {
            add(
              InlineButton(
                text = text,
                url = obj.optString("url").trim(),
                callbackData = obj.optString("callbackData").trim(),
              )
            )
          }
        }
      }
    } catch (_: Exception) {
      emptyList()
    }
  }
}

@Entity(tableName = "bots")
data class BotEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String,
  val username: String = "",
  val telegramBotId: Long? = null,
  val encryptedToken: String = "",
  val description: String = "",
  val fallbackReply: String = "",
  val fallbackEnabled: Boolean = false,
  val defaultParseMode: String = ParseMode.PLAIN.name,
  val isRunning: Boolean = false,
  val isVerified: Boolean = false,
  val isDemoTemplate: Boolean = false,
  val lastUpdateId: Long = 0L,
  val lastSyncAt: Long? = null,
  val totalMessagesHandled: Int = 0,
  val antiLinkEnabled: Boolean = true,
  val antiLinkWarnLimit: Int = 3,
  val antiLinkAction: String = WarnAction.KICK.name,
  val allowedDomains: String = "",
  val captchaEnabled: Boolean = false,
  val antiFloodEnabled: Boolean = false,
  val antiFloodLimit: Int = 5,
  val cleanServiceMessages: Boolean = false,
  val autoDeleteWarningSec: Int = 0,
  val blockForwards: Boolean = false,
  val blockStickers: Boolean = false,
  val blockGifs: Boolean = false,
  val blockVoiceAudio: Boolean = false,
  val bannedWords: String = "",
  val nightModeEnabled: Boolean = false,
  val nightModeStartHour: Int = 23,
  val nightModeEndHour: Int = 7,
  val nightModeChatId: String = "",
  val nightModeLastState: String = "",
  val autoStartOnBoot: Boolean = false,
  val logChannelId: String = "",
  val raidModeEnabled: Boolean = false,
  val adminOnlyMode: Boolean = false,
  val progressivePunishment: Boolean = false,
  val blockExcessiveCaps: Boolean = false,
  val maxMessageLength: Int = 0,
  val maxMentions: Int = 0,
  val captchaTimeoutSec: Int = 0,
  val blockDuplicateMessages: Boolean = false,
  val blockUnauthorizedBots: Boolean = false,
  val trustedUserIds: String = "",
  val blockSuspiciousText: Boolean = false,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "bot_commands",
  foreignKeys =
    [
      ForeignKey(
        entity = BotEntity::class,
        parentColumns = ["id"],
        childColumns = ["botId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("botId"), Index(value = ["botId", "command"], unique = true)],
)
data class BotCommandEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val botId: Long,
  val command: String,
  val description: String,
  val responseTemplate: String,
  val parseMode: String = ParseMode.PLAIN.name,
  val buttonsJson: String = "[]",
  val mediaType: String = MediaType.NONE.name,
  val mediaSource: String = "",
  val cachedFileId: String = "",
  val cachedForSource: String = "",
  val isEnabled: Boolean = true,
  val usageCount: Int = 0,
  val sortOrder: Int = 0,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "auto_replies",
  foreignKeys =
    [
      ForeignKey(
        entity = BotEntity::class,
        parentColumns = ["id"],
        childColumns = ["botId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("botId")],
)
data class AutoReplyEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val botId: Long,
  val name: String,
  val triggerPattern: String,
  val matchType: String = MatchType.CONTAINS.name,
  val responseTemplate: String,
  val parseMode: String = ParseMode.PLAIN.name,
  val buttonsJson: String = "[]",
  val mediaType: String = MediaType.NONE.name,
  val mediaSource: String = "",
  val cachedFileId: String = "",
  val cachedForSource: String = "",
  val caseSensitive: Boolean = false,
  val priority: Int = 50,
  val isEnabled: Boolean = true,
  val hitCount: Int = 0,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "bot_logs",
  foreignKeys =
    [
      ForeignKey(
        entity = BotEntity::class,
        parentColumns = ["id"],
        childColumns = ["botId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("botId"), Index("timestamp")],
)
data class BotLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val botId: Long,
  val direction: String,
  val title: String,
  val detail: String,
  val chatInfo: String = "",
  val timestamp: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "user_warns",
  primaryKeys = ["botId", "chatId", "userId"],
  foreignKeys =
    [
      ForeignKey(
        entity = BotEntity::class,
        parentColumns = ["id"],
        childColumns = ["botId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("botId")],
)
data class UserWarnEntity(
  val botId: Long,
  val chatId: Long,
  val userId: Long,
  val count: Int = 0,
  val lastReason: String = "",
  val displayName: String = "",
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "scheduled_messages",
  foreignKeys =
    [
      ForeignKey(
        entity = BotEntity::class,
        parentColumns = ["id"],
        childColumns = ["botId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("botId"), Index("nextRunAt")],
)
data class ScheduledMessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val botId: Long,
  val title: String,
  val chatId: Long,
  val messageText: String,
  val parseMode: String = ParseMode.HTML.name,
  val buttonsJson: String = "[]",
  val intervalHours: Int = 12,
  val nextRunAt: Long = System.currentTimeMillis(),
  val lastSentAt: Long? = null,
  val isEnabled: Boolean = true,
)

@Entity(
  tableName = "bot_notes",
  foreignKeys =
    [
      ForeignKey(
        entity = BotEntity::class,
        parentColumns = ["id"],
        childColumns = ["botId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("botId"), Index(value = ["botId", "noteKey"], unique = true)],
)
data class BotNoteEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val botId: Long,
  val noteKey: String,
  val content: String,
  val parseMode: String = ParseMode.HTML.name,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "giveaways",
  foreignKeys =
    [
      ForeignKey(
        entity = BotEntity::class,
        parentColumns = ["id"],
        childColumns = ["botId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index("botId")],
)
data class GiveawayEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val botId: Long,
  val chatId: Long,
  val messageId: Long = 0L,
  val prize: String,
  val participantsJson: String = "[]",
  val isActive: Boolean = true,
  val winnerLabel: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "global_bans")
data class GlobalBanEntity(
  @PrimaryKey val userId: Long,
  val displayName: String = "",
  val reason: String = "Ban global",
  val bannedBy: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)
