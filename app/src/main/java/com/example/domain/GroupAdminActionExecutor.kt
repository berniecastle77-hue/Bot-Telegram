package com.example.domain

import com.example.data.local.BotEntity
import com.example.data.local.GroupAdminPack
import com.example.data.local.InlineButton
import com.example.data.local.LogDirection
import com.example.data.local.ParseMode
import com.example.data.local.WarnAction
import com.example.data.remote.TgMessage
import com.example.data.repository.BotRepository
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles real Telegram group-administration commands and automatic moderation guards:
 * - Anti-link detection with domain whitelist
 * - Anti-flood sliding window detection
 * - Persistent Room-backed warns with configurable limit and punishment (kick / mute / ban)
 * - New-member captcha verification prompt
 */
class GroupAdminActionExecutor(private val repository: BotRepository) {
  private val floodWindows = ConcurrentHashMap<String, ArrayDeque<Long>>()

  private val moderationCommands =
    setOf(
      "ban", "unban", "kick", "mute", "unmute", "warn", "warns", "resetwarns",
      "pin", "unpin", "del", "lock", "unlock", "raid", "save", "delnote", "notes", "miembros", "admins",
    )

  /**
   * Automatically detects disallowed links in group/supergroup messages (text or media captions),
   * skips group admins/bots, deletes the offending message, increments persistent warn count,
   * and applies the configured threshold action (kick / mute / ban).
   */
  suspend fun tryHandleAntiLink(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
  ): Boolean {
    if (!bot.antiLinkEnabled) return false
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val sender = message.from ?: return false
    if (sender.isBot) return false

    if (!LinkDetector.containsDisallowedLink(message, bot.allowedDomains)) return false

    val chatId = message.chat.id
    if (repository.isChatAdmin(token, chatId, sender.id)) return false

    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val userLabel = escapeHtml(formatUserLabel(sender.username, sender.firstName))
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    val deleteRes = repository.deleteMessage(token, chatId, message.messageId)
    val deleteNote =
      if (deleteRes.isSuccess) "🗑 <i>Mensaje con enlace eliminado automáticamente.</i>"
      else "⚠️ <i>No pude borrar el mensaje (verifica que el bot tenga permiso de eliminar mensajes).</i>"

    val rawLabel = formatUserLabel(sender.username, sender.firstName)
    val count = repository.incrementWarn(bot.id, chatId, sender.id, "Envío de enlace", rawLabel)
    val noticeText =
      if (count >= warnLimit) {
        val actionResult = applyThresholdAction(bot.id, token, chatId, sender.id, action)
        "🚫 <b>Enlace Bloqueado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult)}</blockquote>"
      } else {
        "🚫 <b>Enlace No Permitido</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n" +
          "<blockquote><b>Usuario:</b> $userLabel\n" +
          "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
          "<b>Motivo:</b> Envío de enlace</blockquote>\n" +
          "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
      }

    val sentId =
      sendText(
        botId = bot.id,
        token = token,
        chatId = chatId,
        text = noticeText,
        chatLabel = chatLabel,
        logTitle =
          if (count >= warnLimit) "Anti-link: ${action.label} ($warnLimit/$warnLimit)"
          else "Anti-link: Warn ($count/$warnLimit)",
        includeCloseButton = true,
      )
    if (sentId != null && bot.autoDeleteWarningSec > 0) {
      onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
    }
    repository.sendModLog(
      bot,
      token,
      if (count >= warnLimit) "Anti-link · ${action.label}" else "Anti-link · Warn $count/$warnLimit",
      "<b>Grupo:</b> $groupTitle\n<b>Usuario:</b> $userLabel\n<b>Estado:</b> $count/$warnLimit",
    )
    return true
  }

  /**
   * Blocks forwarded messages, stickers, GIFs, voice/audio, and banned words when enabled on [bot].
   * Deletes the offending message, increments persistent warn, and applies the threshold action.
   */
  suspend fun tryHandleContentFilter(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
  ): Boolean {
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val sender = message.from ?: return false
    if (sender.isBot) return false

    val reason = ContentFilter.detectBlockedContent(message, bot) ?: return false
    val chatId = message.chat.id
    if (repository.isChatAdmin(token, chatId, sender.id)) return false

    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val rawLabel = formatUserLabel(sender.username, sender.firstName)
    val userLabel = escapeHtml(rawLabel)
    val safeReason = escapeHtml(reason)
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    val deleteRes = repository.deleteMessage(token, chatId, message.messageId)
    val deleteNote =
      if (deleteRes.isSuccess) "🗑 <i>Mensaje eliminado automáticamente.</i>"
      else "⚠️ <i>No pude borrar el mensaje (revisa permisos de eliminar mensajes).</i>"

    val count = repository.incrementWarn(bot.id, chatId, sender.id, reason, rawLabel)
    val noticeText =
      if (count >= warnLimit) {
        val actionResult = applyThresholdAction(bot.id, token, chatId, sender.id, action)
        "🛡 <b>Contenido Bloqueado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult)}</blockquote>"
      } else {
        "🛡 <b>Contenido No Permitido</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n" +
          "<blockquote><b>Usuario:</b> $userLabel\n" +
          "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
          "<b>Motivo:</b> $safeReason</blockquote>\n" +
          "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
      }

    val sentId =
      sendText(
        botId = bot.id,
        token = token,
        chatId = chatId,
        text = noticeText,
        chatLabel = chatLabel,
        logTitle =
          if (count >= warnLimit) "Filtro contenido: ${action.label} ($warnLimit/$warnLimit)"
          else "Filtro contenido: Warn ($count/$warnLimit)",
        includeCloseButton = true,
      )
    if (sentId != null && bot.autoDeleteWarningSec > 0) {
      onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
    }
    repository.sendModLog(
      bot,
      token,
      if (count >= warnLimit) "Filtro · ${action.label}" else "Filtro · Warn $count/$warnLimit",
      "<b>Grupo:</b> $groupTitle\n<b>Usuario:</b> $userLabel\n<b>Motivo:</b> $safeReason",
    )
    return true
  }

  /**
   * Resolves #nota shortcuts saved via /save.
   */
  suspend fun tryHandleQuickNote(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
  ): Boolean {
    val raw = message.text?.trim().orEmpty()
    if (!raw.startsWith("#") || raw.length < 2) return false
    val key = raw.substring(1).substringBefore(' ')
    val note = repository.getNoteByKey(bot.id, key) ?: return false
    sendText(
      botId = bot.id,
      token = token,
      chatId = message.chat.id,
      text = note.content,
      chatLabel = chatLabel,
      logTitle = "Nota #${note.noteKey}",
      replyToId = message.messageId,
      includeCloseButton = true,
    )
    return true
  }

  /**
   * Detects rapid message flooding in a 5-second sliding window per user/chat.
   * When exceeded, clears window, deletes the offending message, increments persistent warn,
   * and applies the bot's configured punishment action on threshold.
   */
  suspend fun tryHandleAntiFlood(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
  ): Boolean {
    if (!bot.antiFloodEnabled) return false
    val isGroup = message.chat.type == "group" || message.chat.type == "supergroup"
    if (!isGroup) return false

    val sender = message.from ?: return false
    if (sender.isBot) return false

    val chatId = message.chat.id
    val key = "${bot.id}:$chatId:${sender.id}"
    val now = System.currentTimeMillis()
    val limit = bot.antiFloodLimit.coerceIn(3, 15)

    val queue = floodWindows.getOrPut(key) { ArrayDeque() }
    val exceeded =
      synchronized(queue) {
        while (queue.isNotEmpty() && now - queue.first() > FLOOD_WINDOW_MS) {
          queue.removeFirst()
        }
        queue.addLast(now)
        if (queue.size > limit) {
          queue.clear()
          true
        } else {
          false
        }
      }

    if (!exceeded) return false
    if (repository.isChatAdmin(token, chatId, sender.id)) return false

    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val userLabel = escapeHtml(formatUserLabel(sender.username, sender.firstName))
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    val deleteRes = repository.deleteMessage(token, chatId, message.messageId)
    val deleteNote =
      if (deleteRes.isSuccess) "🗑 <i>Mensaje por flood eliminado.</i>"
      else "⚠️ <i>No pude borrar el mensaje (revisa permisos de administrador).</i>"

    val rawLabel = formatUserLabel(sender.username, sender.firstName)
    val count = repository.incrementWarn(bot.id, chatId, sender.id, "Flood / spam rápido", rawLabel)
    val noticeText =
      if (count >= warnLimit) {
        val actionResult = applyThresholdAction(bot.id, token, chatId, sender.id, action)
        "🌊 <b>Anti-Flood Activado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult)}</blockquote>"
      } else {
        "🌊 <b>Demasiados Mensajes Seguidos</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n" +
          "<blockquote><b>Usuario:</b> $userLabel\n" +
          "<b>Advertencias:</b> <code>$count/$warnLimit</code>\n" +
          "<b>Motivo:</b> Más de $limit msgs en 5 segundos</blockquote>\n" +
          "<i>⚠️ Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
      }

    val sentId =
      sendText(
        botId = bot.id,
        token = token,
        chatId = chatId,
        text = noticeText,
        chatLabel = chatLabel,
        logTitle =
          if (count >= warnLimit) "Anti-flood: ${action.label} ($warnLimit/$warnLimit)"
          else "Anti-flood: Warn ($count/$warnLimit)",
        includeCloseButton = true,
      )
    if (sentId != null && bot.autoDeleteWarningSec > 0) {
      onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
    }
    repository.sendModLog(
      bot,
      token,
      if (count >= warnLimit) "Anti-flood · ${action.label}" else "Anti-flood · Warn $count/$warnLimit",
      "<b>Grupo:</b> $groupTitle\n<b>Usuario:</b> $userLabel",
    )
    return true
  }

  /**
   * Mutes a newly joined member and posts an inline verification button restricted to that user ID.
   */
  suspend fun sendCaptchaPrompt(
    bot: BotEntity,
    token: String,
    chatId: Long,
    userId: Long,
    memberName: String,
    groupTitle: String,
    chatLabel: String,
  ): Long? {
    repository.setChatMemberMuted(token, chatId, userId, muted = true, untilEpochSeconds = null)
    val safeName = escapeHtml(memberName.ifBlank { "nuevo miembro" })
    val safeGroup = escapeHtml(groupTitle.ifBlank { "este grupo" })
    val text =
      "🛡 <b>Verificación de Seguridad</b>\n━━━━━━━━━━━━━━━━━━\n" +
        "¡Hola <b>$safeName</b>! Bienvenido/a a <b>$safeGroup</b>.\n\n" +
        "<blockquote>Para confirmar que eres humano y poder escribir, pulsa el botón de abajo.</blockquote>"
    val match =
      ReplyMatch(
        text = text,
        parseMode = ParseMode.HTML,
        buttons =
          listOf(
            InlineButton(
              text = "✅ Verificarme",
              callbackData = "$CAPTCHA_VERIFY_PREFIX$userId",
            )
          ),
        source = MatchSource.Fallback,
        sourceLabel = "Captcha enviado",
      )
    return repository.sendReply(token, chatId, match).fold(
      onSuccess = { msgId ->
        repository.log(bot.id, LogDirection.OUTGOING, "Captcha enviado", "Esperando verificación de $memberName.", chatLabel)
        msgId
      },
      onFailure = { err ->
        repository.log(bot.id, LogDirection.ERROR, "Error captcha", err.message ?: "No se pudo enviar captcha.", chatLabel)
        null
      },
    )
  }

  suspend fun tryExecute(
    bot: BotEntity,
    token: String,
    message: TgMessage,
    chatLabel: String,
    onScheduleDelete: (chatId: Long, messageId: Long, delaySec: Int) -> Unit = { _, _, _ -> },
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
    val groupTitle = escapeHtml(message.chat.title ?: "este grupo")
    val warnLimit = bot.antiLinkWarnLimit.coerceIn(2, 5)
    val action = WarnAction.fromKey(bot.antiLinkAction)

    // Informational group commands (available to all members)
    when (cmd) {
      "miembros" -> {
        val countRes = repository.getChatMemberCount(token, chatId)
        val text =
          countRes.fold(
            onSuccess = { n -> "👥 <b>$groupTitle</b> tiene actualmente <b>$n</b> miembros." },
            onFailure = { err -> "⚠️ No pude consultar los miembros: ${escapeHtml(err.message ?: "")}" },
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
                  val label = escapeHtml(formatUserLabel(member.user.username, member.user.firstName.ifBlank { "Admin" }))
                  "$crown $label"
                }
              "<b>Administradores de $groupTitle</b>\n\n" +
                lines.ifBlank { "No hay administradores visibles." }
            },
            onFailure = { err -> "⚠️ No pude obtener los admins: ${escapeHtml(err.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, text, chatLabel, "Comando /admins", message.messageId)
        return true
      }
      "notes" -> {
        val notes = repository.getNotesForBot(bot.id)
        val text =
          if (notes.isEmpty()) {
            "📝 No hay notas guardadas todavía.\n<i>Los admins pueden guardar una respondiendo a un mensaje con <code>/save nombre</code>.</i>"
          } else {
            val list = notes.joinToString("\n") { "• <code>#${escapeHtml(it.noteKey)}</code>" }
            "📝 <b>Notas guardadas (${notes.size})</b>\n━━━━━━━━━━━━━━━━━━\n$list\n\n<i>Escribe <code>#nombre</code> para verla.</i>"
          }
        sendText(bot.id, token, chatId, text, chatLabel, "Comando /notes", message.messageId, includeCloseButton = true)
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
      escapeHtml(
        targetUser?.let { formatUserLabel(it.username, it.firstName) }
          ?: args.substringBefore(' ').ifBlank { "usuario" }
      )

    when (cmd) {
      "ban" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario o usa <code>/ban ID</code>.", chatLabel, "Ayuda /ban", message.messageId)
          return true
        }
        val reason = escapeHtml(args.ifBlank { "Incumplimiento de normas" })
        val res = repository.banChatMember(token, chatId, userId)
        val reply =
          res.fold(
            onSuccess = { "🔨 <b>$targetName</b> ha sido bloqueado de <b>$groupTitle</b>.\nMotivo: $reason" },
            onFailure = { "⚠️ No se pudo bloquear: ${escapeHtml(it.message ?: "")}" },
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
            onFailure = { "⚠️ No se pudo desbloquear: ${escapeHtml(it.message ?: "")}" },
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
            "⚠️ No se pudo expulsar: ${escapeHtml(banRes.exceptionOrNull()?.message ?: "")}"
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
            onFailure = { "⚠️ No se pudo silenciar: ${escapeHtml(it.message ?: "")}" },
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
            onFailure = { "⚠️ No se pudo quitar el silencio: ${escapeHtml(it.message ?: "")}" },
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
        val reason = args.ifBlank { "Incumplimiento de normas" }
        val safeReason = escapeHtml(reason)
        val rawTargetLabel =
          targetUser?.let { formatUserLabel(it.username, it.firstName) } ?: args.substringBefore(' ').ifBlank { "usuario" }
        val count = repository.incrementWarn(bot.id, chatId, userId, reason, rawTargetLabel)
        val reply =
          if (count >= warnLimit) {
            val actionResult = applyThresholdAction(bot.id, token, chatId, userId, action)
            "⚠️ <b>$targetName</b> alcanzó <b>$warnLimit/$warnLimit</b> advertencias.\nMotivo: $safeReason\n${buildActionSummary(targetName, groupTitle, warnLimit, action, actionResult)}"
          } else {
            "⚠️ <b>Advertencia $count/$warnLimit</b> para <b>$targetName</b>.\nMotivo: $safeReason\n<i>Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
          }
        val sentId =
          sendText(bot.id, token, chatId, reply, chatLabel, "Acción /warn", message.messageId, includeCloseButton = true)
        if (sentId != null && bot.autoDeleteWarningSec > 0) {
          onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
        }
        return true
      }
      "warns" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para consultar sus advertencias.", chatLabel, "Ayuda /warns", message.messageId)
          return true
        }
        val count = repository.getWarnCount(bot.id, chatId, userId)
        sendText(bot.id, token, chatId, "📋 <b>$targetName</b> tiene <b>$count/$warnLimit</b> advertencias.", chatLabel, "Consulta /warns", message.messageId)
        return true
      }
      "resetwarns" -> {
        val userId = targetUser?.id
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario para limpiar sus advertencias.", chatLabel, "Ayuda /resetwarns", message.messageId)
          return true
        }
        repository.resetWarn(bot.id, chatId, userId)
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
            onFailure = { "⚠️ No se pudo fijar el mensaje: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /pin", message.messageId)
        return true
      }
      "unpin" -> {
        val res = repository.unpinChatMessage(token, chatId, replied?.messageId)
        val reply =
          res.fold(
            onSuccess = { "📍 Mensaje desfijado." },
            onFailure = { "⚠️ No se pudo desfijar: ${escapeHtml(it.message ?: "")}" },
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
          sendText(bot.id, token, chatId, "⚠️ No se pudo borrar: ${escapeHtml(delTarget.exceptionOrNull()?.message ?: "")}", chatLabel, "Error /del", message.messageId)
        }
        return true
      }
      "lock" -> {
        val res = repository.setChatLocked(token, chatId, locked = true)
        val reply =
          res.fold(
            onSuccess = {
              repository.updateNightModeLastState(bot.id, "LOCKED")
              "🔒 <b>Chat bloqueado</b>\nSolo los administradores pueden escribir ahora. Usa <code>/unlock</code> para abrirlo."
            },
            onFailure = { "⚠️ No se pudo bloquear el chat: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /lock", message.messageId)
        return true
      }
      "unlock" -> {
        val res = repository.setChatLocked(token, chatId, locked = false)
        val reply =
          res.fold(
            onSuccess = {
              repository.updateNightModeLastState(bot.id, "UNLOCKED")
              "🔓 <b>Chat desbloqueado</b>\nTodos los miembros pueden volver a escribir."
            },
            onFailure = { "⚠️ No se pudo desbloquear el chat: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /unlock", message.messageId)
        return true
      }
      "raid" -> {
        val mode = args.lowercase(Locale.ROOT)
        val nextEnabled =
          when (mode) {
            "on", "activar", "1" -> true
            "off", "desactivar", "0" -> false
            else -> {
              val stateText = if (bot.raidModeEnabled) "ACTIVO 🔴" else "apagado"
              sendText(
                bot.id,
                token,
                chatId,
                "🛡 Modo anti-raid: <b>$stateText</b>\nUsa <code>/raid on</code> o <code>/raid off</code>.",
                chatLabel,
                "Consulta /raid",
                message.messageId,
              )
              return true
            }
          }
        repository.setRaidModeEnabled(bot.id, nextEnabled)
        val reply =
          if (nextEnabled) "🚨 <b>Modo anti-raid ACTIVADO</b>\nTodo nuevo miembro será expulsado automáticamente hasta usar <code>/raid off</code>."
          else "✅ <b>Modo anti-raid desactivado</b>\nEl ingreso al grupo vuelve a la normalidad."
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /raid $mode", message.messageId)
        repository.sendModLog(
          bot,
          token,
          if (nextEnabled) "Anti-raid ACTIVADO" else "Anti-raid desactivado",
          "<b>Grupo:</b> $groupTitle",
        )
        return true
      }
      "save" -> {
        val noteName = args.substringBefore(' ').trim()
        val inlineBody = args.substringAfter(' ', missingDelimiterValue = "").trim()
        val content = inlineBody.ifBlank { replied?.text ?: replied?.caption ?: "" }
        if (noteName.isBlank() || content.isBlank()) {
          sendText(
            bot.id,
            token,
            chatId,
            "Usa <code>/save nombre texto</code> o responde a un mensaje con <code>/save nombre</code>.",
            chatLabel,
            "Ayuda /save",
            message.messageId,
          )
          return true
        }
        val res = repository.saveNote(bot.id, noteName, content)
        val reply =
          res.fold(
            onSuccess = { key -> "✅ Nota <code>#$key</code> guardada. Escribe <code>#$key</code> para mostrarla." },
            onFailure = { "⚠️ ${escapeHtml(it.message ?: "No se pudo guardar.")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /save", message.messageId)
        return true
      }
      "delnote" -> {
        val noteName = args.substringBefore(' ').trim()
        if (noteName.isBlank()) {
          sendText(bot.id, token, chatId, "Usa <code>/delnote nombre</code>.", chatLabel, "Ayuda /delnote", message.messageId)
          return true
        }
        val deleted = repository.deleteNoteByKey(bot.id, noteName)
        val reply =
          if (deleted) "🗑 Nota <code>#${escapeHtml(noteName.removePrefix("#"))}</code> eliminada."
          else "No existe ninguna nota llamada <code>#${escapeHtml(noteName.removePrefix("#"))}</code>."
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /delnote", message.messageId)
        return true
      }
    }
    return false
  }

  private suspend fun applyThresholdAction(
    botId: Long,
    token: String,
    chatId: Long,
    userId: Long,
    action: WarnAction,
  ): Result<Unit> {
    val result =
      when (action) {
        WarnAction.KICK -> {
          val banRes = repository.banChatMember(token, chatId, userId)
          if (banRes.isSuccess) {
            repository.unbanChatMember(token, chatId, userId)
          }
          banRes
        }
        WarnAction.MUTE -> {
          val until = (System.currentTimeMillis() / 1000L) + 3600L
          repository.setChatMemberMuted(token, chatId, userId, muted = true, untilEpochSeconds = until)
        }
        WarnAction.BAN -> repository.banChatMember(token, chatId, userId)
      }
    if (result.isSuccess) {
      repository.resetWarn(botId, chatId, userId)
    }
    return result
  }

  private fun buildActionSummary(
    userLabel: String,
    groupTitle: String,
    warnLimit: Int,
    action: WarnAction,
    result: Result<Unit>,
  ): String {
    if (result.isFailure) {
      val reason = escapeHtml(result.exceptionOrNull()?.message ?: "sin permisos")
      return "⚠️ Alcanzó $warnLimit/$warnLimit advertencias, pero no pude aplicar <b>${action.label}</b>: $reason."
    }
    return when (action) {
      WarnAction.KICK -> "🚪 <b>$userLabel</b> fue <b>expulsado/a</b> de <b>$groupTitle</b>."
      WarnAction.MUTE -> "🔇 <b>$userLabel</b> fue <b>silenciado/a 1 hora</b> en <b>$groupTitle</b>."
      WarnAction.BAN -> "🔨 <b>$userLabel</b> fue <b>baneado/a</b> de <b>$groupTitle</b>."
    }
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
  ): Long? {
    val match =
      ReplyMatch(
        text = text,
        parseMode = ParseMode.HTML,
        buttons = if (includeCloseButton) listOf(GroupAdminPack.CLOSE_BUTTON) else emptyList(),
        source = MatchSource.Fallback,
        sourceLabel = logTitle,
      )
    return repository.sendReply(token, chatId, match, replyToId).fold(
      onSuccess = { msgId ->
        repository.log(botId, LogDirection.OUTGOING, logTitle, text, chatLabel)
        msgId
      },
      onFailure = { err ->
        repository.log(botId, LogDirection.ERROR, "Error $logTitle", err.message ?: "No se pudo enviar.", chatLabel)
        null
      },
    )
  }

  private fun formatUserLabel(username: String?, firstName: String): String =
    username?.let { "@$it" } ?: firstName.ifBlank { "Usuario" }

  private fun escapeHtml(raw: String): String =
    raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

  companion object {
    const val CAPTCHA_VERIFY_PREFIX = "tf_verify:"
    private const val FLOOD_WINDOW_MS = 5_000L
  }
}
