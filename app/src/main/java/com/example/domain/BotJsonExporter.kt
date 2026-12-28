package com.example.domain

import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotEntity
import com.example.data.local.InlineButton
import com.example.data.local.InlineButtonCodec
import com.example.data.local.MatchType
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import com.example.data.local.WarnAction
import org.json.JSONArray
import org.json.JSONObject

data class ImportedSecurityConfig(
  val antiLinkEnabled: Boolean,
  val antiLinkWarnLimit: Int,
  val antiLinkAction: String,
  val allowedDomains: String,
  val captchaEnabled: Boolean,
  val antiFloodEnabled: Boolean,
  val antiFloodLimit: Int,
  val cleanServiceMessages: Boolean,
  val autoDeleteWarningSec: Int,
  val blockForwards: Boolean,
  val blockStickers: Boolean,
  val blockGifs: Boolean,
  val blockVoiceAudio: Boolean,
  val bannedWords: String,
  val nightModeEnabled: Boolean,
  val nightModeStartHour: Int,
  val nightModeEndHour: Int,
  val nightModeChatId: String,
  val autoStartOnBoot: Boolean,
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
)

data class ImportedBotConfig(
  val commands: List<BotCommandEntity>,
  val autoReplies: List<AutoReplyEntity>,
  val fallbackReply: String?,
  val security: ImportedSecurityConfig? = null,
)

/**
 * Exports/imports bot commands, auto-reply rules, and security settings as portable JSON
 * without ever exposing bot tokens.
 */
object BotJsonExporter {
  fun export(
    bot: BotEntity,
    commands: List<BotCommandEntity>,
    autoReplies: List<AutoReplyEntity>,
  ): String {
    val root = JSONObject()
    root.put("schema", "teleforge.bot.v2")
    root.put("name", bot.name)
    root.put("username", bot.username)
    root.put("description", bot.description)
    root.put("fallbackReply", bot.fallbackReply)
    root.put("fallbackEnabled", bot.fallbackEnabled)
    root.put("defaultParseMode", bot.defaultParseMode)

    val securityObj =
      JSONObject().apply {
        put("antiLinkEnabled", bot.antiLinkEnabled)
        put("antiLinkWarnLimit", bot.antiLinkWarnLimit)
        put("antiLinkAction", bot.antiLinkAction)
        put("allowedDomains", bot.allowedDomains)
        put("captchaEnabled", bot.captchaEnabled)
        put("antiFloodEnabled", bot.antiFloodEnabled)
        put("antiFloodLimit", bot.antiFloodLimit)
        put("cleanServiceMessages", bot.cleanServiceMessages)
        put("autoDeleteWarningSec", bot.autoDeleteWarningSec)
        put("blockForwards", bot.blockForwards)
        put("blockStickers", bot.blockStickers)
        put("blockGifs", bot.blockGifs)
        put("blockVoiceAudio", bot.blockVoiceAudio)
        put("bannedWords", bot.bannedWords)
        put("nightModeEnabled", bot.nightModeEnabled)
        put("nightModeStartHour", bot.nightModeStartHour)
        put("nightModeEndHour", bot.nightModeEndHour)
        put("nightModeChatId", bot.nightModeChatId)
        put("autoStartOnBoot", bot.autoStartOnBoot)
        put("logChannelId", bot.logChannelId)
        put("raidModeEnabled", bot.raidModeEnabled)
        put("adminOnlyMode", bot.adminOnlyMode)
        put("progressivePunishment", bot.progressivePunishment)
        put("blockExcessiveCaps", bot.blockExcessiveCaps)
        put("maxMessageLength", bot.maxMessageLength)
        put("maxMentions", bot.maxMentions)
        put("captchaTimeoutSec", bot.captchaTimeoutSec)
        put("blockDuplicateMessages", bot.blockDuplicateMessages)
        put("blockUnauthorizedBots", bot.blockUnauthorizedBots)
        put("trustedUserIds", bot.trustedUserIds)
        put("blockSuspiciousText", bot.blockSuspiciousText)
      }
    root.put("security", securityObj)

    val cmdArray = JSONArray()
    commands.forEach { cmd ->
      cmdArray.put(
        JSONObject().apply {
          put("command", cmd.command)
          put("description", cmd.description)
          put("responseTemplate", cmd.responseTemplate)
          put("parseMode", cmd.parseMode)
          put("isEnabled", cmd.isEnabled)
          put("mediaType", cmd.mediaType)
          put("mediaSource", cmd.mediaSource)
          put("buttons", JSONArray(cmd.buttonsJson))
        }
      )
    }
    root.put("commands", cmdArray)

    val ruleArray = JSONArray()
    autoReplies.forEach { rule ->
      ruleArray.put(
        JSONObject().apply {
          put("name", rule.name)
          put("triggerPattern", rule.triggerPattern)
          put("matchType", rule.matchType)
          put("responseTemplate", rule.responseTemplate)
          put("parseMode", rule.parseMode)
          put("caseSensitive", rule.caseSensitive)
          put("priority", rule.priority)
          put("isEnabled", rule.isEnabled)
          put("mediaType", rule.mediaType)
          put("mediaSource", rule.mediaSource)
          put("buttons", JSONArray(rule.buttonsJson))
        }
      )
    }
    root.put("autoReplies", ruleArray)

    return root.toString(2)
  }

  fun parse(botId: Long, rawJson: String): Result<ImportedBotConfig> = runCatching {
    val root = JSONObject(rawJson.trim())
    val fallback = root.optString("fallbackReply").takeIf { it.isNotBlank() }

    val security =
      root.optJSONObject("security")?.let { sec ->
        ImportedSecurityConfig(
          antiLinkEnabled = sec.optBoolean("antiLinkEnabled", true),
          antiLinkWarnLimit = sec.optInt("antiLinkWarnLimit", 3).coerceIn(2, 5),
          antiLinkAction = WarnAction.fromKey(sec.optString("antiLinkAction")).name,
          allowedDomains = sec.optString("allowedDomains").trim(),
          captchaEnabled = sec.optBoolean("captchaEnabled", false),
          antiFloodEnabled = sec.optBoolean("antiFloodEnabled", false),
          antiFloodLimit = sec.optInt("antiFloodLimit", 5).coerceIn(3, 15),
          cleanServiceMessages = sec.optBoolean("cleanServiceMessages", false),
          autoDeleteWarningSec = sec.optInt("autoDeleteWarningSec", 0).coerceIn(0, 300),
          blockForwards = sec.optBoolean("blockForwards", false),
          blockStickers = sec.optBoolean("blockStickers", false),
          blockGifs = sec.optBoolean("blockGifs", false),
          blockVoiceAudio = sec.optBoolean("blockVoiceAudio", false),
          bannedWords = sec.optString("bannedWords").trim(),
          nightModeEnabled = sec.optBoolean("nightModeEnabled", false),
          nightModeStartHour = sec.optInt("nightModeStartHour", 23).coerceIn(0, 23),
          nightModeEndHour = sec.optInt("nightModeEndHour", 7).coerceIn(0, 23),
          nightModeChatId = sec.optString("nightModeChatId").trim(),
          autoStartOnBoot = sec.optBoolean("autoStartOnBoot", false),
          logChannelId = sec.optString("logChannelId").trim(),
          raidModeEnabled = sec.optBoolean("raidModeEnabled", false),
          adminOnlyMode = sec.optBoolean("adminOnlyMode", false),
          progressivePunishment = sec.optBoolean("progressivePunishment", false),
          blockExcessiveCaps = sec.optBoolean("blockExcessiveCaps", false),
          maxMessageLength = sec.optInt("maxMessageLength", 0).coerceIn(0, 4000),
          maxMentions = sec.optInt("maxMentions", 0).coerceIn(0, 50),
          captchaTimeoutSec = sec.optInt("captchaTimeoutSec", 0).coerceIn(0, 600),
          blockDuplicateMessages = sec.optBoolean("blockDuplicateMessages", false),
          blockUnauthorizedBots = sec.optBoolean("blockUnauthorizedBots", false),
          trustedUserIds = sec.optString("trustedUserIds").trim(),
          blockSuspiciousText = sec.optBoolean("blockSuspiciousText", false),
        )
      }

    val commands = buildList {
      val arr = root.optJSONArray("commands") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val cmd = BotReplyEngine.normalizeCommand(obj.optString("command"))
        val resp = obj.optString("responseTemplate").trim()
        if (cmd.isNotEmpty() && resp.isNotEmpty()) {
          val buttons = obj.optJSONArray("buttons")?.toString() ?: "[]"
          val safeButtons = InlineButtonCodec.encode(InlineButtonCodec.decode(buttons))
          add(
            BotCommandEntity(
              botId = botId,
              command = cmd,
              description = obj.optString("description").ifBlank { "Comando /$cmd" }.take(256),
              responseTemplate = resp,
              parseMode = ParseMode.fromKey(obj.optString("parseMode")).name,
              buttonsJson = safeButtons,
              mediaType = MediaType.fromKey(obj.optString("mediaType")).name,
              mediaSource = obj.optString("mediaSource").trim(),
              isEnabled = obj.optBoolean("isEnabled", true),
              sortOrder = i,
            )
          )
        }
      }
    }

    val rules = buildList {
      val arr = root.optJSONArray("autoReplies") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val pattern = obj.optString("triggerPattern").trim()
        val resp = obj.optString("responseTemplate").trim()
        if (pattern.isNotEmpty() && resp.isNotEmpty()) {
          val buttons = obj.optJSONArray("buttons")?.toString() ?: "[]"
          val safeButtons = InlineButtonCodec.encode(InlineButtonCodec.decode(buttons))
          add(
            AutoReplyEntity(
              botId = botId,
              name = obj.optString("name").ifBlank { "Regla ${i + 1}" },
              triggerPattern = pattern,
              matchType = MatchType.fromKey(obj.optString("matchType")).name,
              responseTemplate = resp,
              parseMode = ParseMode.fromKey(obj.optString("parseMode")).name,
              buttonsJson = safeButtons,
              mediaType = MediaType.fromKey(obj.optString("mediaType")).name,
              mediaSource = obj.optString("mediaSource").trim(),
              caseSensitive = obj.optBoolean("caseSensitive", false),
              priority = obj.optInt("priority", 50).coerceIn(1, 100),
              isEnabled = obj.optBoolean("isEnabled", true),
            )
          )
        }
      }
    }

    require(commands.isNotEmpty() || rules.isNotEmpty() || security != null) {
      "El JSON no contiene comandos, reglas ni configuración de seguridad válida."
    }

    ImportedBotConfig(
      commands = commands,
      autoReplies = rules,
      fallbackReply = fallback,
      security = security,
    )
  }

  fun validateButton(btn: InlineButton): Boolean {
    if (btn.text.isBlank()) return false
    val hasValidUrl =
      btn.url.isNotBlank() &&
        (btn.url.startsWith("https://", true) || btn.url.startsWith("http://", true) || btn.url.startsWith("tg://", true))
    val hasCallback = btn.callbackData.isNotBlank()
    return hasValidUrl || hasCallback
  }
}
