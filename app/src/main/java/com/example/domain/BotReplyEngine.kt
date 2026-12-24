package com.example.domain

import com.example.data.local.AutoReplyEntity
import com.example.data.local.BotCommandEntity
import com.example.data.local.BotEntity
import com.example.data.local.InlineButton
import com.example.data.local.InlineButtonCodec
import com.example.data.local.MatchType
import com.example.data.local.MediaType
import com.example.data.local.ParseMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class IncomingContext(
  val text: String,
  val userName: String = "Usuario",
  val usernameHandle: String = "@usuario",
  val chatId: Long = 10042L,
  val botUsername: String = "",
  val groupTitle: String = "este grupo",
  val targetName: String = "",
  val reason: String = "",
)

sealed interface MatchSource {
  data class Command(val entity: BotCommandEntity) : MatchSource

  data class AutoReply(val entity: AutoReplyEntity) : MatchSource

  data object Fallback : MatchSource
}

data class ReplyMatch(
  val text: String,
  val parseMode: ParseMode,
  val buttons: List<InlineButton>,
  val source: MatchSource,
  val sourceLabel: String,
  val mediaType: MediaType = MediaType.NONE,
  val mediaSource: String = "",
  val cachedFileId: String = "",
) {
  val hasMedia: Boolean
    get() = mediaType != MediaType.NONE && mediaSource.isNotBlank()
}

/**
 * Pure Kotlin matching and template engine shared by live Telegram polling and the in-app simulator.
 */
object BotReplyEngine {
  private val commandSanitizeRegex = Regex("[^a-z0-9_]")
  private val tokenFormatRegex = Regex("^[0-9]{6,15}:[A-Za-z0-9_-]{20,80}$")

  fun normalizeCommand(raw: String): String {
    return raw.trim()
      .removePrefix("/")
      .lowercase(Locale.ROOT)
      .replace(commandSanitizeRegex, "_")
      .trim('_')
      .take(32)
  }

  fun isValidBotToken(raw: String): Boolean = tokenFormatRegex.matches(raw.trim())

  fun validateRegex(pattern: String): String? {
    if (pattern.isBlank()) return "Ingresa una expresión regular."
    return try {
      Regex(pattern)
      null
    } catch (e: Exception) {
      "Regex inválida: ${e.message ?: "sintaxis incorrecta"}"
    }
  }

  fun matchesRule(
    text: String,
    pattern: String,
    matchType: MatchType,
    caseSensitive: Boolean,
  ): Boolean {
    val cleanText = text.trim()
    val cleanPattern = pattern.trim()
    if (cleanText.isEmpty() || cleanPattern.isEmpty()) return false

    return when (matchType) {
      MatchType.REGEX -> {
        val options = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        try {
          Regex(cleanPattern, options).containsMatchIn(cleanText)
        } catch (_: Exception) {
          false
        }
      }
      MatchType.CONTAINS -> {
        splitKeywords(cleanPattern).any { kw ->
          cleanText.contains(kw, ignoreCase = !caseSensitive)
        }
      }
      MatchType.EXACT -> {
        splitKeywords(cleanPattern).any { kw ->
          cleanText.equals(kw, ignoreCase = !caseSensitive)
        }
      }
      MatchType.STARTS_WITH -> {
        splitKeywords(cleanPattern).any { kw ->
          cleanText.startsWith(kw, ignoreCase = !caseSensitive)
        }
      }
    }
  }

  private fun splitKeywords(raw: String): List<String> =
    raw.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

  fun renderTemplate(template: String, context: IncomingContext, args: String = ""): String {
    val now = Date()
    val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale("es", "ES")).format(now)
    val timeFmt = SimpleDateFormat("HH:mm", Locale("es", "ES")).format(now)
    val cleanHandle =
      if (context.usernameHandle.startsWith("@")) context.usernameHandle
      else "@${context.usernameHandle}"
    val resolvedTarget =
      context.targetName.ifBlank { args.substringBefore(' ').ifBlank { "usuario" } }
    val resolvedReason = context.reason.ifBlank { args.ifBlank { "No especificado" } }

    return template
      .replace("{nombre}", context.userName)
      .replace("{usuario}", cleanHandle)
      .replace("{chat_id}", context.chatId.toString())
      .replace("{mensaje}", context.text)
      .replace("{args}", args)
      .replace("{fecha}", dateFmt)
      .replace("{hora}", timeFmt)
      .replace("{grupo}", context.groupTitle.ifBlank { "este grupo" })
      .replace("{target}", resolvedTarget)
      .replace("{motivo}", resolvedReason)
  }

  fun evaluate(
    bot: BotEntity,
    commands: List<BotCommandEntity>,
    autoReplies: List<AutoReplyEntity>,
    context: IncomingContext,
  ): ReplyMatch? {
    val text = context.text.trim()
    if (text.isEmpty()) return null

    // 1. Check slash commands first (/comando or /comando@mi_bot argumentos)
    if (text.startsWith("/")) {
      val firstSpace = text.indexOfFirst { it.isWhitespace() }
      val rawCmdToken = if (firstSpace == -1) text.substring(1) else text.substring(1, firstSpace)
      val args = if (firstSpace == -1) "" else text.substring(firstSpace + 1).trim()

      val atIdx = rawCmdToken.indexOf('@')
      val cmdName =
        (if (atIdx == -1) rawCmdToken else rawCmdToken.substring(0, atIdx))
          .lowercase(Locale.ROOT)
      val targetBot = if (atIdx == -1) "" else rawCmdToken.substring(atIdx + 1)

      val addressesThisBot =
        targetBot.isEmpty() ||
          bot.username.isBlank() ||
          targetBot.equals(bot.username.removePrefix("@"), ignoreCase = true)

      if (addressesThisBot) {
        val matched =
          commands.firstOrNull {
            it.isEnabled && it.command.equals(cmdName, ignoreCase = true)
          }
        if (matched != null) {
          return ReplyMatch(
            text = renderTemplate(matched.responseTemplate, context, args),
            parseMode = ParseMode.fromKey(matched.parseMode),
            buttons = InlineButtonCodec.decode(matched.buttonsJson),
            source = MatchSource.Command(matched),
            sourceLabel = "Comando /${matched.command}",
            mediaType = MediaType.fromKey(matched.mediaType),
            mediaSource = matched.mediaSource.trim(),
            cachedFileId =
              if (matched.cachedFileId.isNotBlank() && matched.cachedForSource == matched.mediaSource.trim())
                matched.cachedFileId
              else "",
          )
        }
      }
    }

    // 2. Check auto-reply rules ordered by priority DESC
    val orderedRules = autoReplies.filter { it.isEnabled }.sortedByDescending { it.priority }
    for (rule in orderedRules) {
      val type = MatchType.fromKey(rule.matchType)
      if (matchesRule(text, rule.triggerPattern, type, rule.caseSensitive)) {
        return ReplyMatch(
          text = renderTemplate(rule.responseTemplate, context),
          parseMode = ParseMode.fromKey(rule.parseMode),
          buttons = InlineButtonCodec.decode(rule.buttonsJson),
          source = MatchSource.AutoReply(rule),
          sourceLabel = "Regla: ${rule.name}",
          mediaType = MediaType.fromKey(rule.mediaType),
          mediaSource = rule.mediaSource.trim(),
          cachedFileId =
            if (rule.cachedFileId.isNotBlank() && rule.cachedForSource == rule.mediaSource.trim())
              rule.cachedFileId
            else "",
        )
      }
    }

    // 3. Fallback reply if enabled
    if (bot.fallbackEnabled && bot.fallbackReply.isNotBlank()) {
      return ReplyMatch(
        text = renderTemplate(bot.fallbackReply, context),
        parseMode = ParseMode.fromKey(bot.defaultParseMode),
        buttons = emptyList(),
        source = MatchSource.Fallback,
        sourceLabel = "Respuesta de respaldo",
      )
    }

    return null
  }
}
