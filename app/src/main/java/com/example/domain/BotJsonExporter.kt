package com.example.domain

import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotEntity
import com.example.data.local.InlineButton
import com.example.data.local.InlineButtonCodec
import com.example.data.local.MatchType
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import org.json.JSONArray
import org.json.JSONObject

data class ImportedBotConfig(
  val commands: List<BotCommandEntity>,
  val autoReplies: List<AutoReplyEntity>,
  val fallbackReply: String?,
)

/**
 * Exports/imports bot commands and auto-reply rules as portable JSON without exposing bot tokens.
 */
object BotJsonExporter {
  fun export(
    bot: BotEntity,
    commands: List<BotCommandEntity>,
    autoReplies: List<AutoReplyEntity>,
  ): String {
    val root = JSONObject()
    root.put("schema", "teleforge.bot.v1")
    root.put("name", bot.name)
    root.put("username", bot.username)
    root.put("description", bot.description)
    root.put("fallbackReply", bot.fallbackReply)
    root.put("fallbackEnabled", bot.fallbackEnabled)
    root.put("defaultParseMode", bot.defaultParseMode)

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

    require(commands.isNotEmpty() || rules.isNotEmpty()) {
      "El JSON no contiene comandos ni respuestas automáticas válidas."
    }

    ImportedBotConfig(commands = commands, autoReplies = rules, fallbackReply = fallback)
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
