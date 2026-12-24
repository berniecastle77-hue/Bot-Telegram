package com.example.domain

import com.example.data.local.BotEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.LogDirection
import com.example.data.local.ParseMode
import com.example.data.remote.TgMessage
import com.example.data.repository.BotRepository
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles real Telegram group-administration commands when the bot runs in a group or supergroup.
 * Falls back cleanly to template evaluation when a command is not a live moderation action or runs in a private chat.
 */
class GroupAdminActionExecutor(private val repository: BotRepository) {
  private val warnsMap = ConcurrentHashMap<String, Int>()
  private val warnThreshold = 3

  private val moderationCommands =
    setOf("ban", "unban", "kick", "mute", "unmute", "warn", "warns", "resetwarns", "pin", "unpin", "del", "miembros", "admins")

  /**
   * Automatically detects any link in group/supergroup messages (text or media captions),
   * skips group admins/bots, deletes the offending message, adds a warn, and kicks at 3/3.
   */
  suspend fun tryHandleAntiLink(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
  ): Boolean {
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val sender = message.from ?: return false
    if (sender.isBot) return false

    if (!LinkDetector.containsAnyLink(message)) return false

    val chatId = message.chat.id
    // Admins and group creators are exempt from anti-link deletion/warns.
    if (repository.isChatAdmin(token, chatId, sender.id)) return false

    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val userLabel =
      escapeHtml(
        sender.username?.let { "@$it" }
          ?: sender.firstName.ifBlank { "Usuario" }
      )

    val deleteRes = repository.deleteMessage(token, chatId, message.messageId)
    val deleteNote =
      if (deleteRes.isSuccess) "🗑 <i>Mensaje con enlace eliminado automáticamente.</i>"
      else "⚠️ <i>No pude borrar el mensaje (verifica que el bot tenga permiso de eliminar mensajes).</i>"

    val key = "${bot.id}:$chatId:${sender.id}"
    val count = (warnsMap[key] ?: 0) + 1
    warnsMap[key] = count

    val noticeText =
      if (count >= warnThreshold) {
        val kickRes = repository.banChatMember(token, chatId, sender.id)
        if (kickRes.isSuccess) {
          repository.unbanChatMember(token, chatId, sender.id)
        }
        warnsMap.remove(key)
        val kickLine =
          if (kickRes.isSuccess) "🚪 <b>$userLabel</b> fue <b>expulsado/a</b> de <b>$groupTitle</b> por enviar enlaces reiteradamente."
          else "⚠️ Alcanzó $warnThreshold/$warnThreshold advertencias, pero no pude expulsarlo/a: ${escapeHtml(kickRes.exceptionOrNull()?.message ?: "sin permisos")}."
        "🚫 <b>Enlace Bloqueado · $warnThreshold/$warnThreshold</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>$kickLine</blockquote>"
      } else {
        "🚫 <b>Enlace No Permitido</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n" +
          "<blockquote><b>Usuario:</b> $userLabel\n" +
          "<b>Advertencias:</b> <code>$count/$warnThreshold</code>\n" +
          "<b>Motivo:</b> Envío de enlace</blockquote>\n" +
          "<i>⚠️ Al llegar a $warnThreshold/$warnThreshold serás expulsado/a del grupo.</i>"
      }

    sendText(
      botId = bot.id,
      token = token,
      chatId = chatId,
      text = noticeText,
      chatLabel = chatLabel,
      logTitle = if (count >= warnThreshold) "Anti-link: Expulsión ($warnThreshold/$warnThreshold)" else "Anti-link: Warn ($count/$warnThreshold)",
      includeCloseButton = true,
    )
    return true
  }

  suspend fun tryExecute(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
  ): Boolean {
    val rawText = message.text?.trim().orEmpty()
    if (!rawText.startsWith("/")) return false

    val firstSpace = rawText.indexOfFirst { it.isWhitespace() }
    val rawCmdToken = if (firstSpace == -1) rawText.substring(1) else rawText.substring(1, firstSpace)
    val args = if (firstSpace == -1) "" else rawText.substring(firstSpace + 1).trim()
    val atIdx = rawCmdToken.indexOf('@')
    val cmd = (if (atIdx == -1) rawCmdToken else rawCmdToken.substring(0, atIdx)).lowercase(Locale.ROOT)
    val targetBot = if (atIdx == -1) "" else rawCmdToken.substring(atIdx + 1)

    if (targetBot.isNotEmpty() && bot.username.isNotBlank() &&
      !targetBot.equals(bot.username.removePrefix("@"), ignoreCase = true)
    ) {
      return false
    }

    if (cmd !in moderationCommands) return false

    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val chatId = message.chat.id
    val senderId = message.from?.id ?: return false
    val groupTitle = message.chat.title ?: "este grupo"

    // Informational group commands (available to all members)
    when (cmd) {
      "miembros" -> {
        val countRes = repository.getChatMemberCount(token, chatId)
        val text =
          countRes.fold(
            onSuccess = { n -> "👥 <b>$groupTitle</b> tiene actualmente <b>$n</b> miembros." },
            onFailure = { err -> "⚠️ No pude consultar los miembros: ${err.message}" },
          )
        sendText(bot.id, token, chatId, text, chatLabel, "Comando /miembros", message.messageId)
        return true
      }
      "admins" -> {
        val adminsRes = repository.getChatAdministrators(token, chatId)
        val text =
          adminsRes.fold(
            onSuccess = { admins ->
              val lines =
                admins.filter { !it.user.isBot }.joinToString("\n") { member ->
                  val crown = if (member.status == "creator") "👑" else "🛡"
                  val label =
                    member.user.username?.let { "@$it" }
                      ?: member.user.firstName.ifBlank { "Admin" }
                  "$crown $label"
                }
              "<b>Administradores de $groupTitle</b>\n\n" +
                lines.ifBlank { "No hay administradores visibles." }
            },
            onFailure = { err -> "⚠️ No pude obtener los admins: ${err.message}" },
          )
        sendText(bot.id, token, chatId, text, chatLabel, "Comando /admins", message.messageId)
        return true
      }
    }

    // Verify caller is a group admin/creator before executing moderation actions
    val isAdmin = repository.isChatAdmin(token, chatId, senderId)
    if (!isAdmin) {
      sendText(
        bot.id,
        token,
        chatId,
        "🔒 Solo los administradores del grupo pueden usar <code>/$cmd</code>.",
        chatLabel,
        "Permiso denegado /$cmd",
        message.messageId,
      )
      return true
    }

    val replied = message.replyToMessage
    val targetUser = replied?.from
    val targetName =
      targetUser?.let { it.username?.let { u -> "@$u" } ?: it.firstName }
        ?: args.substringBefore(' ').ifBlank { "usuario" }

    when (cmd) {
      "ban" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario o usa <code>/ban ID</code>.", chatLabel, "Ayuda /ban", message.messageId)
          return true
        }
        val reason = args.ifBlank { "Incumplimiento de normas" }
        val res = repository.banChatMember(token, chatId, userId)
        val reply =
          res.fold(
            onSuccess = { "🔨 <b>$targetName</b> ha sido bloqueado de <b>$groupTitle</b>.\nMotivo: $reason" },
            onFailure = { "⚠️ No se pudo bloquear: ${it.message}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /ban", message.messageId)
        return true
      }
      "unban" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Usa <code>/unban ID_DEL_USUARIO</code> o responde a su mensaje.", chatLabel, "Ayuda /unban", message.messageId)
          return true
        }
        val res = repository.unbanChatMember(token, chatId, userId)
        val reply =
          res.fold(
            onSuccess = { "✅ Usuario <code>$userId</code> desbloqueado en <b>$groupTitle</b>." },
            onFailure = { "⚠️ No se pudo desbloquear: ${it.message}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /unban", message.messageId)
        return true
      }
      "kick" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario o usa <code>/kick ID</code>.", chatLabel, "Ayuda /kick", message.messageId)
          return true
        }
        val banRes = repository.banChatMember(token, chatId, userId)
        val reply =
          if (banRes.isSuccess) {
            repository.unbanChatMember(token, chatId, userId)
            "🚪 <b>$targetName</b> fue expulsado de <b>$groupTitle</b> (puede volver a unirse)."
          } else {
            "⚠️ No se pudo expulsar: ${banRes.exceptionOrNull()?.message}"
          }
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /kick", message.messageId)
        return true
      }
      "mute" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para silenciarlo (ej. <code>/mute 60</code> minutos).", chatLabel, "Ayuda /mute", message.messageId)
          return true
        }
        val minutes = args.substringBefore(' ').toLongOrNull()?.coerceIn(1L, 525_600L)
        val until = minutes?.let { (System.currentTimeMillis() / 1000L) + it * 60L }
        val res = repository.setChatMemberMuted(token, chatId, userId, muted = true, untilEpochSeconds = until)
        val durationLabel = if (minutes != null) "$minutes min" else "indefinido"
        val reply =
          res.fold(
            onSuccess = { "🔇 <b>$targetName</b> fue silenciado ($durationLabel)." },
            onFailure = { "⚠️ No se pudo silenciar: ${it.message}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /mute", message.messageId)
        return true
      }
      "unmute" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para quitarle el silencio.", chatLabel, "Ayuda /unmute", message.messageId)
          return true
        }
        val res = repository.setChatMemberMuted(token, chatId, userId, muted = false, untilEpochSeconds = null)
        val reply =
          res.fold(
            onSuccess = { "🔊 <b>$targetName</b> ya puede volver a escribir." },
            onFailure = { "⚠️ No se pudo quitar el silencio: ${it.message}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /unmute", message.messageId)
        return true
      }
      "warn" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para advertirlo.", chatLabel, "Ayuda /warn", message.messageId)
          return true
        }
        val key = "${bot.id}:$chatId:$userId"
        val count = (warnsMap[key] ?: 0) + 1
        warnsMap[key] = count
        val reason = args.ifBlank { "Incumplimiento de normas" }
        val reply =
          if (count >= warnThreshold) {
            val kickRes = repository.banChatMember(token, chatId, userId)
            if (kickRes.isSuccess) {
              repository.unbanChatMember(token, chatId, userId)
            }
            warnsMap.remove(key)
            val kickStatus =
              if (kickRes.isSuccess) "🚪 Expulsado/a automáticamente del grupo."
              else "⚠️ No pude expulsar: ${escapeHtml(kickRes.exceptionOrNull()?.message ?: "revisa permisos")}."
            "⚠️ <b>${escapeHtml(targetName)}</b> alcanzó <b>$warnThreshold/$warnThreshold</b> advertencias.\nMotivo: ${escapeHtml(reason)}\n$kickStatus"
          } else {
            "⚠️ <b>Advertencia $count/$warnThreshold</b> para <b>${escapeHtml(targetName)}</b>.\nMotivo: ${escapeHtml(reason)}\n<i>Al llegar a $warnThreshold/$warnThreshold será expulsado/a.</i>"
          }
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /warn", message.messageId, includeCloseButton = true)
        return true
      }
      "warns" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para consultar sus advertencias.", chatLabel, "Ayuda /warns", message.messageId)
          return true
        }
        val count = warnsMap["${bot.id}:$chatId:$userId"] ?: 0
        sendText(bot.id, token, chatId, "📋 <b>$targetName</b> tiene <b>$count/$warnThreshold</b> advertencias.", chatLabel, "Consulta /warns", message.messageId)
        return true
      }
      "resetwarns" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para limpiar sus advertencias.", chatLabel, "Ayuda /resetwarns", message.messageId)
          return true
        }
        warnsMap.remove("${bot.id}:$chatId:$userId")
        sendText(bot.id, token, chatId, "🧹 Advertencias de <b>$targetName</b> reiniciadas a 0.", chatLabel, "Acción /resetwarns", message.messageId)
        return true
      }
      "pin" -> {
        if (replied == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje que deseas fijar con <code>/pin</code>.", chatLabel, "Ayuda /pin", message.messageId)
          return true
        }
        val res = repository.pinChatMessage(token, chatId, replied.messageId)
        val reply =
          res.fold(
            onSuccess = { "📌 Mensaje fijado correctamente." },
            onFailure = { "⚠️ No se pudo fijar el mensaje: ${it.message}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /pin", message.messageId)
        return true
      }
      "unpin" -> {
        val res = repository.unpinChatMessage(token, chatId, replied?.messageId)
        val reply =
          res.fold(
            onSuccess = { "📍 Mensaje desfijado." },
            onFailure = { "⚠️ No se pudo desfijar: ${it.message}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /unpin", message.messageId)
        return true
      }
      "del" -> {
        if (replied == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje que deseas eliminar con <code>/del</code>.", chatLabel, "Ayuda /del", message.messageId)
          return true
        }
        val delTarget = repository.deleteMessage(token, chatId, replied.messageId)
        if (delTarget.isSuccess) {
          repository.deleteMessage(token, chatId, message.messageId)
          repository.log(bot.id, LogDirection.OUTGOING, "Acción /del", "Mensaje #${replied.messageId} eliminado.", chatLabel)
        } else {
          sendText(bot.id, token, chatId, "⚠️ No se pudo borrar: ${delTarget.exceptionOrNull()?.message}", chatLabel, "Error /del", message.messageId)
        }
        return true
      }
    }
    return false
  }

  private suspend fun sendText(
    botId: Long,
    token: String,
    chatId: Long,
    text: String,
    chatLabel: String,
    logTitle: String,
    replyToId: Long? = null,
    includeCloseButton: Boolean = false,
  ) {
    val match =
      ReplyMatch(
        text = text,
        parseMode = ParseMode.HTML,
        buttons = if (includeCloseButton) listOf(GroupAdminPack.CLOSE_BUTTON) else emptyList(),
        source = MatchSource.Fallback,
        sourceLabel = logTitle,
      )
    repository.sendReply(token, chatId, match, replyToId).fold(
      onSuccess = { repository.log(botId, LogDirection.OUTGOING, logTitle, text, chatLabel) },
      onFailure = { err ->
        repository.log(botId, LogDirection.ERROR, "Error $logTitle", err.message ?: "No se pudo enviar.", chatLabel)
      },
    )
  }

  private fun escapeHtml(raw: String): String =
    raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
