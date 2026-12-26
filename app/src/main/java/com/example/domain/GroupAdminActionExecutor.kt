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

    val blockedLinks = LinkDetector.findDisallowedLinks(message, bot.allowedDomains)
    if (blockedLinks.isEmpty()) return false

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
    val actionResult =
      if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, sender.id, action) else null
    val noticeText =
      if (count >= warnLimit) {
        "🚫 <b>Enlace Bloqueado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult!!)}</blockquote>"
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
    val actionDesc = buildGuardLogAction(deleteRes, action, actionResult, count >= warnLimit)
    val resultDesc = buildGuardLogResult(deleteRes, actionResult)
    repository.sendModLog(
      bot = bot,
      token = token,
      icon = "🚫",
      title = if (count >= warnLimit) "ANTI-LINK · ${action.label.uppercase(Locale.ROOT)}" else "ANTI-LINK · WARN $count/$warnLimit",
      detailHtml =
        ModLogFormatter.buildDetail(
          chatLabelHtml = ModLogFormatter.formatChat(message.chat),
          targetUserHtml = ModLogFormatter.formatUser(sender),
          moderatorHtml = "Sistema automático",
          reason = "Enlace no permitido",
          warnProgress = "$count/$warnLimit",
          action = actionDesc,
          result = resultDesc,
          contentType = ModLogFormatter.describeMedia(message),
          detectedLinks = blockedLinks,
          messageId = message.messageId,
          messageLink = if (deleteRes.isFailure) ModLogFormatter.formatMessageLink(message.chat, message.messageId) else null,
          messageSnippet = ModLogFormatter.extractSnippet(message),
          botUsername = bot.username,
          hashtags = if (count >= warnLimit) listOf("antilink", "sancion", action.name) else listOf("antilink", "warn"),
        ),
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
    val actionResult =
      if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, sender.id, action) else null
    val noticeText =
      if (count >= warnLimit) {
        "🛡 <b>Contenido Bloqueado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult!!)}</blockquote>"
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
      bot = bot,
      token = token,
      icon = "🛡",
      title = if (count >= warnLimit) "FILTRO · ${action.label.uppercase(Locale.ROOT)}" else "FILTRO · WARN $count/$warnLimit",
      detailHtml =
        ModLogFormatter.buildDetail(
          chatLabelHtml = ModLogFormatter.formatChat(message.chat),
          targetUserHtml = ModLogFormatter.formatUser(sender),
          moderatorHtml = "Sistema automático",
          reason = reason,
          warnProgress = "$count/$warnLimit",
          action = buildGuardLogAction(deleteRes, action, actionResult, count >= warnLimit),
          result = buildGuardLogResult(deleteRes, actionResult),
          contentType = ModLogFormatter.describeMedia(message),
          messageId = message.messageId,
          messageLink = if (deleteRes.isFailure) ModLogFormatter.formatMessageLink(message.chat, message.messageId) else null,
          messageSnippet = ModLogFormatter.extractSnippet(message),
          botUsername = bot.username,
          hashtags = if (count >= warnLimit) listOf("filtro", "sancion", action.name) else listOf("filtro", "warn"),
        ),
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
    val actionResult =
      if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, sender.id, action) else null
    val noticeText =
      if (count >= warnLimit) {
        "🌊 <b>Anti-Flood Activado · $warnLimit/$warnLimit</b>\n━━━━━━━━━━━━━━━━━━\n" +
          "$deleteNote\n<blockquote>${buildActionSummary(userLabel, groupTitle, warnLimit, action, actionResult!!)}</blockquote>"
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
      bot = bot,
      token = token,
      icon = "🌊",
      title = if (count >= warnLimit) "ANTI-FLOOD · ${action.label.uppercase(Locale.ROOT)}" else "ANTI-FLOOD · WARN $count/$warnLimit",
      detailHtml =
        ModLogFormatter.buildDetail(
          chatLabelHtml = ModLogFormatter.formatChat(message.chat),
          targetUserHtml = ModLogFormatter.formatUser(sender),
          moderatorHtml = "Sistema automático",
          reason = "Flood / spam rápido (> $limit msgs en 5 s)",
          warnProgress = "$count/$warnLimit",
          action = buildGuardLogAction(deleteRes, action, actionResult, count >= warnLimit),
          result = buildGuardLogResult(deleteRes, actionResult),
          contentType = ModLogFormatter.describeMedia(message),
          messageId = message.messageId,
          messageLink = if (deleteRes.isFailure) ModLogFormatter.formatMessageLink(message.chat, message.messageId) else null,
          messageSnippet = ModLogFormatter.extractSnippet(message),
          botUsername = bot.username,
          hashtags = if (count >= warnLimit) listOf("antiflood", "sancion", action.name) else listOf("antiflood", "warn"),
        ),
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

    val moderatorHtml = message.from?.let { ModLogFormatter.formatUser(it) } ?: "Administrador"
    val targetUserHtml =
      targetUser?.let { ModLogFormatter.formatUser(it) }
        ?: args.substringBefore(' ').toLongOrNull()?.let { ModLogFormatter.formatUserById(it) }

    when (cmd) {
      "ban" -> {
        val userId = targetUser?.id ?: args.substringBefore(' ').toLongOrNull()
        if (userId == null) {
          sendText(bot.id, token, chatId, "Responde al mensaje del usuario o usa <code>/ban ID</code>.", chatLabel, "Ayuda /ban", message.messageId)
          return true
        }
        val rawReason = args.ifBlank { "Incumplimiento de normas" }
        val reason = escapeHtml(rawReason)
        val res = repository.banChatMember(token, chatId, userId)
        val reply =
          res.fold(
            onSuccess = { "🔨 <b>$targetName</b> ha sido bloqueado de <b>$groupTitle</b>.\nMotivo: $reason" },
            onFailure = { "⚠️ No se pudo bloquear: ${escapeHtml(it.message ?: "")}" },
          )
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /ban", message.messageId)
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🔨",
          title = "BAN MANUAL (/ban)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              reason = rawReason,
              action = "Bloqueo permanente (/ban)",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              messageId = replied?.messageId ?: message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
              messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
              contentType = replied?.let { ModLogFormatter.describeMedia(it) },
              botUsername = bot.username,
              hashtags = listOf("ban", "sancion", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "✅",
          title = "DESBLOQUEO (/unban)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              action = "Usuario desbloqueado (/unban)",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              messageId = message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, message.messageId),
              botUsername = bot.username,
              hashtags = listOf("unban", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🚪",
          title = "EXPULSIÓN (/kick)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              reason = args.takeIf { it.isNotBlank() && it.toLongOrNull() == null },
              action = "Expulsión temporal (puede reingresar)",
              result = banRes.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              messageId = replied?.messageId ?: message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
              messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
              contentType = replied?.let { ModLogFormatter.describeMedia(it) },
              botUsername = bot.username,
              hashtags = listOf("kick", "sancion", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🔇",
          title = "SILENCIO (/mute)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              action = "Usuario silenciado ($durationLabel)",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              extras = listOf("Duración" to durationLabel),
              messageId = replied?.messageId ?: message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
              messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
              contentType = replied?.let { ModLogFormatter.describeMedia(it) },
              botUsername = bot.username,
              hashtags = listOf("mute", "sancion", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🔊",
          title = "SILENCIO RETIRADO (/unmute)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              action = "Permisos de escritura restaurados",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              messageId = replied?.messageId ?: message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
              botUsername = bot.username,
              hashtags = listOf("unmute", "moderacion"),
            ),
        )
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
        val actionResult = if (count >= warnLimit) applyThresholdAction(bot.id, token, chatId, userId, action) else null
        val reply =
          if (count >= warnLimit) {
            "⚠️ <b>$targetName</b> alcanzó <b>$warnLimit/$warnLimit</b> advertencias.\nMotivo: $safeReason\n${buildActionSummary(targetName, groupTitle, warnLimit, action, actionResult!!)}"
          } else {
            "⚠️ <b>Advertencia $count/$warnLimit</b> para <b>$targetName</b>.\nMotivo: $safeReason\n<i>Al llegar a $warnLimit/$warnLimit: ${action.label}.</i>"
          }
        val sentId =
          sendText(bot.id, token, chatId, reply, chatLabel, "Acción /warn", message.messageId, includeCloseButton = true)
        if (sentId != null && bot.autoDeleteWarningSec > 0) {
          onScheduleDelete(chatId, sentId, bot.autoDeleteWarningSec)
        }
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "⚠️",
          title = if (count >= warnLimit) "WARN · ${action.label.uppercase(Locale.ROOT)}" else "ADVERTENCIA ($count/$warnLimit)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId, rawTargetLabel),
              moderatorHtml = moderatorHtml,
              reason = reason,
              warnProgress = "$count/$warnLimit",
              action =
                if (count >= warnLimit) "Límite alcanzado · ${action.label}"
                else "Advertencia manual registrada",
              result = actionResult?.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }) ?: "OK",
              messageId = replied?.messageId ?: message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, replied?.messageId ?: message.messageId),
              messageSnippet = replied?.let { ModLogFormatter.extractSnippet(it) },
              contentType = replied?.let { ModLogFormatter.describeMedia(it) },
              botUsername = bot.username,
              hashtags = if (count >= warnLimit) listOf("warn", "sancion", action.name) else listOf("warn", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🧹",
          title = "ADVERTENCIAS REINICIADAS",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = targetUserHtml ?: ModLogFormatter.formatUserById(userId),
              moderatorHtml = moderatorHtml,
              warnProgress = "0/$warnLimit",
              action = "Contador reiniciado (/resetwarns)",
              result = "OK",
              messageId = message.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, message.messageId),
              botUsername = bot.username,
              hashtags = listOf("resetwarns", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "📌",
          title = "MENSAJE FIJADO (/pin)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = replied.from?.let { ModLogFormatter.formatUser(it) },
              moderatorHtml = moderatorHtml,
              action = "Mensaje fijado en el grupo",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              contentType = ModLogFormatter.describeMedia(replied),
              messageId = replied.messageId,
              messageLink = ModLogFormatter.formatMessageLink(message.chat, replied.messageId),
              messageSnippet = ModLogFormatter.extractSnippet(replied),
              botUsername = bot.username,
              hashtags = listOf("pin", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "📍",
          title = "MENSAJE DESFIJADO (/unpin)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              moderatorHtml = moderatorHtml,
              action = if (replied != null) "Mensaje #${replied.messageId} desfijado" else "Último mensaje fijado retirado",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              messageId = replied?.messageId,
              messageLink = replied?.let { ModLogFormatter.formatMessageLink(message.chat, it.messageId) },
              botUsername = bot.username,
              hashtags = listOf("unpin", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🗑",
          title = "MENSAJE ELIMINADO (/del)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              targetUserHtml = replied.from?.let { ModLogFormatter.formatUser(it) },
              moderatorHtml = moderatorHtml,
              action = "Eliminación manual de mensaje",
              result = delTarget.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              contentType = ModLogFormatter.describeMedia(replied),
              messageId = replied.messageId,
              messageSnippet = ModLogFormatter.extractSnippet(replied),
              botUsername = bot.username,
              hashtags = listOf("del", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🔒",
          title = "CHAT BLOQUEADO (/lock)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              moderatorHtml = moderatorHtml,
              action = "Solo administradores pueden escribir",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              botUsername = bot.username,
              hashtags = listOf("lock", "moderacion"),
            ),
        )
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
        repository.sendModLog(
          bot = bot,
          token = token,
          icon = "🔓",
          title = "CHAT DESBLOQUEADO (/unlock)",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              moderatorHtml = moderatorHtml,
              action = "Todos los miembros pueden escribir",
              result = res.fold(onSuccess = { "OK" }, onFailure = { "Error: ${it.message ?: "sin permisos"}" }),
              botUsername = bot.username,
              hashtags = listOf("unlock", "moderacion"),
            ),
        )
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
          bot = bot,
          token = token,
          icon = if (nextEnabled) "🚨" else "✅",
          title = if (nextEnabled) "ANTI-RAID ACTIVADO" else "ANTI-RAID DESACTIVADO",
          detailHtml =
            ModLogFormatter.buildDetail(
              chatLabelHtml = ModLogFormatter.formatChat(message.chat),
              moderatorHtml = moderatorHtml,
              action =
                if (nextEnabled) "Expulsión automática de nuevos miembros habilitada"
                else "Ingreso normal restaurado",
              result = "OK",
              botUsername = bot.username,
              hashtags = if (nextEnabled) listOf("antiraid", "alerta") else listOf("antiraid"),
            ),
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
        res.onSuccess { key ->
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "📝",
            title = "NOTA GUARDADA (#$key)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                moderatorHtml = moderatorHtml,
                action = "Nota #$key creada/actualizada",
                result = "OK",
                messageSnippet = content,
                botUsername = bot.username,
                hashtags = listOf("notas", "save"),
              ),
          )
        }
        return true
      }
      "delnote" -> {
        val noteName = args.substringBefore(' ').trim()
        if (noteName.isBlank()) {
          sendText(bot.id, token, chatId, "Usa <code>/delnote nombre</code>.", chatLabel, "Ayuda /delnote", message.messageId)
          return true
        }
        val deleted = repository.deleteNoteByKey(bot.id, noteName)
        val cleanKey = noteName.removePrefix("#")
        val reply =
          if (deleted) "🗑 Nota <code>#${escapeHtml(cleanKey)}</code> eliminada."
          else "No existe ninguna nota llamada <code>#${escapeHtml(cleanKey)}</code>."
        sendText(bot.id, token, chatId, reply, chatLabel, "Acción /delnote", message.messageId)
        if (deleted) {
          repository.sendModLog(
            bot = bot,
            token = token,
            icon = "🗑",
            title = "NOTA ELIMINADA (#$cleanKey)",
            detailHtml =
              ModLogFormatter.buildDetail(
                chatLabelHtml = ModLogFormatter.formatChat(message.chat),
                moderatorHtml = moderatorHtml,
                action = "Nota #$cleanKey eliminada",
                result = "OK",
                botUsername = bot.username,
                hashtags = listOf("notas", "delnote"),
              ),
          )
        }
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

  private fun buildGuardLogAction(
    deleteRes: Result<Unit>,
    action: WarnAction,
    actionResult: Result<Unit>?,
    reachedLimit: Boolean,
  ): String {
    val deletePart = if (deleteRes.isSuccess) "Mensaje eliminado" else "No se pudo borrar el mensaje"
    val warnPart =
      if (reachedLimit) {
        if (actionResult?.isSuccess == true) "Límite alcanzado · ${action.label}"
        else "Límite alcanzado · falló ${action.label}"
      } else {
        "Advertencia aplicada"
      }
    return "$deletePart · $warnPart"
  }

  private fun buildGuardLogResult(
    deleteRes: Result<Unit>,
    actionResult: Result<Unit>?,
  ): String {
    val issues = mutableListOf<String>()
    if (deleteRes.isFailure) {
      issues.add("borrado: ${deleteRes.exceptionOrNull()?.message ?: "sin permisos"}")
    }
    if (actionResult != null && actionResult.isFailure) {
      issues.add("sanción: ${actionResult.exceptionOrNull()?.message ?: "sin permisos"}")
    }
    return if (issues.isEmpty()) "OK" else "Parcial (${issues.joinToString("; ")})"
  }

  private fun formatUserLabel(username: String?, firstName: String): String =
    username?.let { "@$it" } ?: firstName.ifBlank { "Usuario" }

  private fun escapeHtml(raw: String): String = ModLogFormatter.escapeHtml(raw)

  companion object {
    const val CAPTCHA_VERIFY_PREFIX = "tf_verify:"
    private const val FLOOD_WINDOW_MS = 5_000L
  }
}
